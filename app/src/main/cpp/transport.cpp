// Transport + install + JIT, over idevice-ffi's C ABI.
//
// The iOS app could play the pairing *host* on loopback (LocalDevVPN) and dial
// itself. Android is a second machine, so the connection has to be rebuilt:
//
//   Wi-Fi  : TCP to the device's RPPairing listener -> RSD tunnel -> AFC + installd
//   USB    : TCP to a local usbmuxd (127.0.0.1:27015) -> CoreDeviceProxy tunnel
//   JIT    : same tunnel -> com.apple.internal.dt.remote.debugproxy -> vAttach

#include <arpa/inet.h>
#include <dirent.h>
#include <fcntl.h>
#include <sys/stat.h>
#include <unistd.h>

#include <cstdio>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

extern "C" {
#include "idevice.h"
}

namespace {

void (*gLog)(const char *) = nullptr;

void say(const std::string &line) {
    if (gLog != nullptr) gLog(line.c_str());
}

std::string ffiText(IdeviceFfiError *e, const std::string &what) {
    std::string out = what;
    if (e != nullptr) {
        if (e->message != nullptr) {
            out += ": ";
            out += e->message;
        }
        out += " (code " + std::to_string(e->code);
        if (e->sub_code != 0) out += "/" + std::to_string(e->sub_code);
        out += ")";
        idevice_error_free(e);
    }
    return out;
}

bool fillAddr(const std::string &ip, int port, sockaddr_in &addr, std::string &err) {
    memset(&addr, 0, sizeof(addr));
    addr.sin_family = AF_INET;
    addr.sin_port = htons(static_cast<uint16_t>(port));
    if (inet_pton(AF_INET, ip.c_str(), &addr.sin_addr) != 1) {
        err = "invalid IPv4 address: " + ip;
        return false;
    }
    return true;
}

}  // namespace

// ---------------------------------------------------------------- tunnels

extern "C" {

void sd_set_log(void (*fn)(const char *)) { gLog = fn; }

// Wi-Fi: RPPairing over TCP. `pairingFile` is the RPPairing record, either
// produced by SideInstaller's host flow or exported from iLoader.
int sd_tunnel_wifi(const char *pairingFile, const char *ip, int port, AdapterHandle **outAdapter,
                   RsdHandshakeHandle **outHandshake, char **outError) {
    *outAdapter = nullptr;
    *outHandshake = nullptr;
    sockaddr_in addr{};
    std::string err;
    if (!fillAddr(ip, port, addr, err)) {
        *outError = strdup(err.c_str());
        return 1;
    }
    RpPairingFileHandle *pf = nullptr;
    IdeviceFfiError *e = rp_pairing_file_read(pairingFile, &pf);
    if (e != nullptr || pf == nullptr) {
        *outError = strdup(ffiText(e, "rp_pairing_file_read").c_str());
        return 2;
    }

    std::vector<const char *> extra;
    extra.push_back(ip);  // the host the listener most likely answers on
    TunnelFailureKind kind = TunnelFailureNone;
    AdapterHandle *adapter = nullptr;
    RsdHandshakeHandle *handshake = nullptr;
    e = tunnel_create_rppairing_multihost(
            reinterpret_cast<const idevice_sockaddr *>(&addr),
            static_cast<idevice_socklen_t>(sizeof(addr)), "SideDroid", pf, nullptr, nullptr,
            extra.data(), extra.size(), &kind, &adapter, &handshake);
    rp_pairing_file_free(pf);
    if (e != nullptr || adapter == nullptr || handshake == nullptr) {
        std::string msg = ffiText(e, "tunnel_create_rppairing");
        msg += " [failure kind " + std::to_string(static_cast<int>(kind)) + "]";
        *outError = strdup(msg.c_str());
        if (adapter != nullptr) adapter_free(adapter);
        if (handshake != nullptr) rsd_handshake_free(handshake);
        return 3;
    }
    size_t version = 0;
    if (rsd_get_protocol_version(handshake, &version) == nullptr) {
        say("RSD up, protocol " + std::to_string(version));
    }
    *outAdapter = adapter;
    *outHandshake = handshake;
    return 0;
}

// USB: a user-space usbmuxd must be reachable. Android has no such daemon in
// the box (and no libusb in this build), so this talks to 127.0.0.1:27015 —
// i.e. usbmuxd running in Termux / a rooted helper.
int sd_usb_devices(char **outJson, char **outError) {
    *outJson = nullptr;
    sockaddr_in addr{};
    std::string err;
    if (!fillAddr("127.0.0.1", 27015, addr, err)) {
        *outError = strdup(err.c_str());
        return 1;
    }
    UsbmuxdConnectionHandle *conn = nullptr;
    IdeviceFfiError *e = idevice_usbmuxd_new_tcp_connection(
            reinterpret_cast<const idevice_sockaddr *>(&addr),
            static_cast<idevice_socklen_t>(sizeof(addr)), 1, &conn);
    if (e != nullptr || conn == nullptr) {
        *outError = strdup(ffiText(e, "usbmuxd 127.0.0.1:27015").c_str());
        return 2;
    }
    UsbmuxdDeviceHandle **devices = nullptr;
    int count = 0;
    e = idevice_usbmuxd_get_devices(conn, &devices, &count);
    if (e != nullptr) {
        idevice_usbmuxd_connection_free(conn);
        *outError = strdup(ffiText(e, "usbmuxd list devices").c_str());
        return 3;
    }
    std::string json = "{\"devices\":[";
    for (int i = 0; i < count; i++) {
        char *udid = idevice_usbmuxd_device_get_udid(devices[i]);
        uint32_t devId = idevice_usbmuxd_device_get_device_id(devices[i]);
        if (i != 0) json += ",";
        json += "{\"udid\":\"" + std::string(udid == nullptr ? "" : udid) + "\",\"id\":" +
                std::to_string(devId) + "}";
        if (udid != nullptr) idevice_string_free(udid);
    }
    json += "]}";
    idevice_usbmuxd_device_list_free(devices, count);
    idevice_usbmuxd_connection_free(conn);
    *outJson = strdup(json.c_str());
    return 0;
}

int sd_tunnel_usb(const char *udid, uint32_t deviceId, AdapterHandle **outAdapter,
                  RsdHandshakeHandle **outHandshake, char **outError) {
    *outAdapter = nullptr;
    *outHandshake = nullptr;
    sockaddr_in addr{};
    std::string err;
    if (!fillAddr("127.0.0.1", 27015, addr, err)) {
        *outError = strdup(err.c_str());
        return 1;
    }
    UsbmuxdAddrHandle *muxAddr = nullptr;
    IdeviceFfiError *e = idevice_usbmuxd_tcp_addr_new(
            reinterpret_cast<const idevice_sockaddr *>(&addr),
            static_cast<idevice_socklen_t>(sizeof(addr)), &muxAddr);
    if (e != nullptr || muxAddr == nullptr) {
        *outError = strdup(ffiText(e, "usbmuxd addr").c_str());
        return 2;
    }
    IdeviceProviderHandle *provider = nullptr;
    e = usbmuxd_provider_new(muxAddr, 1, udid, deviceId, "SideDroid", &provider);
    idevice_usbmuxd_addr_free(muxAddr);
    if (e != nullptr || provider == nullptr) {
        *outError = strdup(ffiText(e, "usbmuxd provider").c_str());
        return 3;
    }
    AdapterHandle *adapter = nullptr;
    RsdHandshakeHandle *handshake = nullptr;
    e = tunnel_create_usb(provider, &adapter, &handshake);
    idevice_provider_free(provider);
    if (e != nullptr || adapter == nullptr || handshake == nullptr) {
        *outError = strdup(ffiText(e, "tunnel_create_usb (is CoreDeviceProxy allowed?)").c_str());
        if (adapter != nullptr) adapter_free(adapter);
        if (handshake != nullptr) rsd_handshake_free(handshake);
        return 4;
    }
    *outAdapter = adapter;
    *outHandshake = handshake;
    return 0;
}

// ---------------------------------------------------------------- AFC upload

namespace {

void progressCb(uint64_t progress, void *) {
    say("installd " + std::to_string(progress) + "%");
}

bool ensureDir(AfcClientHandle *afc, const std::string &path, std::string &err) {
    IdeviceFfiError *e = afc_make_directory(afc, path.c_str());
    if (e != nullptr) {
        // EEXIST comes back as an error too; only report real failures.
        std::string text = ffiText(e, "afc_make_directory " + path);
        if (text.find("17") == std::string::npos && text.find("exist") == std::string::npos) {
            err = text;
            return false;
        }
    }
    return true;
}

bool uploadFile(AfcClientHandle *afc, const std::string &local, const std::string &remote,
                std::string &err) {
    int fd = open(local.c_str(), O_RDONLY);
    if (fd < 0) {
        err = "cannot open " + local;
        return false;
    }
    AfcFileHandle *out = nullptr;
    IdeviceFfiError *e = afc_file_open(afc, remote.c_str(), AfcWrOnly, &out);
    if (e != nullptr || out == nullptr) {
        close(fd);
        err = ffiText(e, "afc_file_open " + remote);
        return false;
    }
    char buf[1 << 20];
    ssize_t n;
    while ((n = read(fd, buf, sizeof(buf))) > 0) {
        e = afc_file_write(out, reinterpret_cast<const uint8_t *>(buf), static_cast<size_t>(n));
        if (e != nullptr) {
            err = ffiText(e, "afc_file_write " + remote);
            afc_file_close(out);
            close(fd);
            return false;
        }
    }
    afc_file_close(out);
    close(fd);
    return true;
}

bool uploadTree(AfcClientHandle *afc, const std::string &localRoot, const std::string &remoteRoot,
                std::string &err) {
    if (!ensureDir(afc, remoteRoot, err)) return false;
    DIR *dir = opendir(localRoot.c_str());
    if (dir == nullptr) {
        err = "cannot list " + localRoot;
        return false;
    }
    struct dirent *entry;
    while ((entry = readdir(dir)) != nullptr) {
        std::string name = entry->d_name;
        if (name == "." || name == "..") continue;
        std::string local = localRoot + "/" + name;
        std::string remote = remoteRoot + "/" + name;
        struct stat st {};
        if (stat(local.c_str(), &st) != 0) continue;
        if (S_ISDIR(st.st_mode)) {
            if (!uploadTree(afc, local, remote, err)) {
                closedir(dir);
                return false;
            }
        } else if (S_ISREG(st.st_mode)) {
            if (!uploadFile(afc, local, remote, err)) {
                closedir(dir);
                return false;
            }
        }
    }
    closedir(dir);
    return true;
}

int installOnTunnel(AdapterHandle *adapter, RsdHandshakeHandle *handshake,
                    const std::string &appDir, const std::string &bundleId, std::string &err) {
    // 1) stage the .app into /PublicStaging
    AfcClientHandle *afc = nullptr;
    IdeviceFfiError *e = afc_client_connect_rsd(adapter, handshake, &afc);
    if (e != nullptr || afc == nullptr) {
        err = ffiText(e, "afc_client_connect_rsd");
        return 10;
    }
    std::string remoteRoot = "/PublicStaging/" + bundleId + ".app";
    say("uploading " + appDir + " -> " + remoteRoot);
    bool ok = uploadTree(afc, appDir, remoteRoot, err);
    afc_client_free(afc);
    if (!ok) return 11;

    // 2) installd installs that bundle
    InstallationProxyClientHandle *ip = nullptr;
    e = installation_proxy_connect_rsd(adapter, handshake, &ip);
    if (e != nullptr || ip == nullptr) {
        err = ffiText(e, "installation_proxy_connect_rsd");
        return 12;
    }
    plist_t options = plist_new_dict();
    plist_dict_set_item(options, "PackageType", plist_new_string("Developer"));
    say("installd install " + remoteRoot);
    e = installation_proxy_install_with_callback(ip, remoteRoot.c_str(), options, progressCb,
                                                 nullptr);
    plist_free(options);
    installation_proxy_client_free(ip);
    if (e != nullptr) {
        err = ffiText(e, "installation_proxy_install");
        return 13;
    }
    return 0;
}

}  // namespace

// ---------------------------------------------------------------- install

int sd_install_wifi(const char *pairingFile, const char *ip, int port, const char *appDir,
                    const char *bundleId, char **outError) {
    AdapterHandle *adapter = nullptr;
    RsdHandshakeHandle *handshake = nullptr;
    char *err = nullptr;
    int rc = sd_tunnel_wifi(pairingFile, ip, port, &adapter, &handshake, &err);
    if (rc != 0) {
        *outError = err != nullptr ? err : strdup("tunnel failed");
        return rc;
    }
    std::string text;
    rc = installOnTunnel(adapter, handshake, appDir, bundleId, text);
    adapter_free(adapter);
    rsd_handshake_free(handshake);
    if (rc != 0) {
        *outError = strdup(text.c_str());
        return 20 + rc;
    }
    return 0;
}

int sd_install_usb(const char *udid, uint32_t deviceId, const char *appDir, const char *bundleId,
                   char **outError) {
    AdapterHandle *adapter = nullptr;
    RsdHandshakeHandle *handshake = nullptr;
    char *err = nullptr;
    int rc = sd_tunnel_usb(udid, deviceId, &adapter, &handshake, &err);
    if (rc != 0) {
        *outError = err != nullptr ? err : strdup("tunnel failed");
        return rc;
    }
    std::string text;
    rc = installOnTunnel(adapter, handshake, appDir, bundleId, text);
    adapter_free(adapter);
    rsd_handshake_free(handshake);
    if (rc != 0) {
        *outError = strdup(text.c_str());
        return 20 + rc;
    }
    return 0;
}

// ---------------------------------------------------------------- JIT

namespace {
std::mutex gJitMu;
DebugProxyHandle *gJitProxy = nullptr;
AdapterHandle *gJitAdapter = nullptr;
RsdHandshakeHandle *gJitHandshake = nullptr;
}  // namespace

int sd_jit_attach(const char *pairingFile, const char *ip, int port, int pid, char **outError) {
    std::lock_guard<std::mutex> guard(gJitMu);
    if (gJitProxy != nullptr) {
        *outError = strdup("already attached; detach first");
        return 1;
    }
    AdapterHandle *adapter = nullptr;
    RsdHandshakeHandle *handshake = nullptr;
    char *err = nullptr;
    int rc = sd_tunnel_wifi(pairingFile, ip, port, &adapter, &handshake, &err);
    if (rc != 0) {
        *outError = err != nullptr ? err : strdup("tunnel failed");
        return 2;
    }
    DebugProxyHandle *proxy = nullptr;
    IdeviceFfiError *e = debug_proxy_connect_rsd(adapter, handshake, &proxy);
    if (e != nullptr || proxy == nullptr) {
        *outError = strdup(ffiText(e, "debug_proxy_connect_rsd").c_str());
        adapter_free(adapter);
        rsd_handshake_free(handshake);
        return 3;
    }
    debug_proxy_set_ack_mode(proxy, 0);
    std::string pidText = std::to_string(pid);
    const char *argv[1] = {pidText.c_str()};
    DebugserverCommandHandle *cmd = debugserver_command_new("vAttach", argv, 1);
    char *response = nullptr;
    e = debug_proxy_send_command(proxy, cmd, &response);
    debugserver_command_free(cmd);
    std::string reply = response != nullptr ? response : "";
    if (response != nullptr) idevice_string_free(response);
    if (e != nullptr) {
        *outError = strdup(ffiText(e, "vAttach").c_str());
        debug_proxy_free(proxy);
        adapter_free(adapter);
        rsd_handshake_free(handshake);
        return 4;
    }
    // Resume the process; the debug proxy has to stay connected for CS_DEBUGGED.
    // `c` never answers until the process stops again, so send it raw and don't read.
    const uint8_t cont = 'c';
    IdeviceFfiError *sent = debug_proxy_send_raw(proxy, &cont, 1);
    if (sent != nullptr) {
        idevice_error_free(sent);
    }

    gJitProxy = proxy;
    gJitAdapter = adapter;
    gJitHandshake = handshake;
    say("JIT attached to pid " + pidText + " — " + reply);
    return 0;
}

void sd_jit_detach() {
    std::lock_guard<std::mutex> guard(gJitMu);
    if (gJitProxy != nullptr) {
        debug_proxy_free(gJitProxy);
        gJitProxy = nullptr;
    }
    if (gJitAdapter != nullptr) {
        adapter_free(gJitAdapter);
        gJitAdapter = nullptr;
    }
    if (gJitHandshake != nullptr) {
        rsd_handshake_free(gJitHandshake);
        gJitHandshake = nullptr;
    }
}

}  // extern "C"
