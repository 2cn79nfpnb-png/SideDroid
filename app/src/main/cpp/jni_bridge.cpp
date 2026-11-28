// JNI bridge: Kotlin/Java <-> the unchanged C ABI in rust-core/include/sideinstaller.h.
//
// Nothing Swift-specific lives here. The iOS app talked to the same 27 si_* symbols,
// so every call below is a straight translation, and the JSON envelope replaces the
// out-params Swift used to pass by pointer.

#include <jni.h>

#include <fstream>
#include <mutex>
#include <string>
#include <vector>

#include "sideinstaller.h"

// Transport / JIT helpers live in transport.cpp and speak idevice-ffi directly.
extern "C" {
void sd_set_log(void (*fn)(const char *));
int sd_install_wifi(const char *pairing_file, const char *ip, int port, const char *app_dir,
                    const char *bundle_id, char **out_error);
int sd_install_usb(const char *udid, uint32_t device_id, const char *app_dir,
                   const char *bundle_id, char **out_error);
int sd_usb_devices(char **out_json, char **out_error);
int sd_jit_attach(const char *pairing_file, const char *ip, int port, int pid, char **out_error);
void sd_jit_detach(void);
}

namespace {

JavaVM *gVm = nullptr;
jclass gNativeClass = nullptr;
jmethodID gOnLog = nullptr;
jmethodID gOnTwoFactor = nullptr;
jmethodID gOnTeamPick = nullptr;

std::string jstr(JNIEnv *env, jstring s) {
    if (s == nullptr) return {};
    const char *chars = env->GetStringUTFChars(s, nullptr);
    if (chars == nullptr) return {};
    std::string out(chars);
    env->ReleaseStringUTFChars(s, chars);
    return out;
}

std::string escape(const std::string &in) {
    std::string out;
    out.reserve(in.size() + 16);
    for (char c : in) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (static_cast<unsigned char>(c) < 0x20) {
                    // Drop other control characters rather than emit bad JSON.
                } else {
                    out += c;
                }
        }
    }
    return out;
}

jstring envelope(JNIEnv *env, int code, const std::string &summary, const std::string &error,
                 jlong handle = 0) {
    std::string json = "{\"code\":" + std::to_string(code);
    json += ",\"summary\":\"" + escape(summary) + "\"";
    json += ",\"error\":\"" + escape(error) + "\"";
    json += ",\"handle\":" + std::to_string(static_cast<long long>(handle));
    json += "}";
    return env->NewStringUTF(json.c_str());
}

JNIEnv *attach(JNIEnv *env, bool *didAttach) {
    *didAttach = false;
    if (env != nullptr) return env;
    JNIEnv *out = nullptr;
    if (gVm != nullptr &&
        gVm->GetEnv(reinterpret_cast<void **>(&out), JNI_VERSION_1_6) == JNI_OK) {
        return out;
    }
    if (gVm != nullptr && gVm->AttachCurrentThread(&out, nullptr) == JNI_OK) {
        *didAttach = true;
        return out;
    }
    return nullptr;
}

void detach(JNIEnv *env, bool didAttach) {
    if (didAttach && env != nullptr && gVm != nullptr) gVm->DetachCurrentThread();
}

// ---- Rust -> Java callbacks ----

void logCallback(void * /*ctx*/, const char *msg) {
    JNIEnv *env = nullptr;
    bool didAttach = false;
    env = attach(env, &didAttach);
    if (env == nullptr) return;
    jstring line = env->NewStringUTF(msg == nullptr ? "" : msg);
    env->CallStaticVoidMethod(gNativeClass, gOnLog, line);
    env->DeleteLocalRef(line);
    if (env->ExceptionCheck()) env->ExceptionClear();
    detach(env, didAttach);
}

int32_t twoFactorCallback(void * /*ctx*/, const char *requestJson, char *outBuf, size_t bufLen) {
    JNIEnv *env = nullptr;
    bool didAttach = false;
    env = attach(env, &didAttach);
    if (env == nullptr) return 0;
    jstring request = env->NewStringUTF(requestJson == nullptr ? "{}" : requestJson);
    jstring answer = static_cast<jstring>(
            env->CallStaticObjectMethod(gNativeClass, gOnTwoFactor, request));
    env->DeleteLocalRef(request);
    int32_t result = 0;
    if (answer != nullptr) {
        std::string text = jstr(env, answer);
        env->DeleteLocalRef(answer);
        if (!text.empty() && text.size() < bufLen) {
            for (size_t i = 0; i < text.size(); i++) outBuf[i] = text[i];
            outBuf[text.size()] = '\0';
            result = 1;
        }
    }
    if (env->ExceptionCheck()) env->ExceptionClear();
    detach(env, didAttach);
    return result;
}

int32_t teamCallback(void * /*ctx*/, const char *teamsJson, char *outBuf, size_t bufLen) {
    JNIEnv *env = nullptr;
    bool didAttach = false;
    env = attach(env, &didAttach);
    if (env == nullptr) return 0;
    jstring teams = env->NewStringUTF(teamsJson == nullptr ? "[]" : teamsJson);
    jstring picked = static_cast<jstring>(
            env->CallStaticObjectMethod(gNativeClass, gOnTeamPick, teams));
    env->DeleteLocalRef(teams);
    int32_t result = 0;
    if (picked != nullptr) {
        std::string text = jstr(env, picked);
        env->DeleteLocalRef(picked);
        if (!text.empty() && text.size() < bufLen) {
            for (size_t i = 0; i < text.size(); i++) outBuf[i] = text[i];
            outBuf[text.size()] = '\0';
            result = 1;
        }
    }
    if (env->ExceptionCheck()) env->ExceptionClear();
    detach(env, didAttach);
    return result;
}

std::string take(char *p) {
    std::string out = p == nullptr ? "" : p;
    if (p != nullptr) si_string_free(p);
    return out;
}

}  // namespace

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *) {
    gVm = vm;
    JNIEnv *env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK) return -1;

    jclass local = env->FindClass("com/sidedroid/core/Native");
    if (local == nullptr) return -1;
    gNativeClass = static_cast<jclass>(env->NewGlobalRef(local));
    env->DeleteLocalRef(local);

    gOnLog = env->GetStaticMethodID(gNativeClass, "onLog", "(Ljava/lang/String;)V");
    sd_set_log([](const char *m) { logCallback(nullptr, m); });
    gOnTwoFactor = env->GetStaticMethodID(gNativeClass, "onTwoFactor",
                                          "(Ljava/lang/String;)Ljava/lang/String;");
    gOnTeamPick = env->GetStaticMethodID(gNativeClass, "onTeamPick",
                                         "(Ljava/lang/String;)Ljava/lang/String;");
    if (gOnLog == nullptr || gOnTwoFactor == nullptr || gOnTeamPick == nullptr) return -1;
    return JNI_VERSION_1_6;
}

extern "C" {

// ---------------- logging ----------------
JNIEXPORT void JNICALL Java_com_sidedroid_core_Native_logInit(JNIEnv *, jclass) {
    si_log_init(logCallback, nullptr);
}

JNIEXPORT void JNICALL Java_com_sidedroid_core_Native_logVerbose(JNIEnv *, jclass, jboolean v) {
    si_log_set_verbose(v ? 1 : 0);
}

JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_ping(JNIEnv *env, jclass) {
    std::string text = take(si_ping());
    return env->NewStringUTF(text.c_str());
}

// ---------------- account + signing ----------------
JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_appleSignin(
        JNIEnv *env, jclass, jstring appleId, jstring password, jstring anisetteUrl,
        jstring machineName, jstring storageDir, jboolean remember, jstring teamId) {
    std::string id = jstr(env, appleId);
    std::string pwd = jstr(env, password);
    std::string ani = jstr(env, anisetteUrl);
    std::string machine = jstr(env, machineName);
    std::string storage = jstr(env, storageDir);
    std::string team = jstr(env, teamId);

    SignSession *session = nullptr;
    char *summary = nullptr;
    char *error = nullptr;
    int32_t code = si_apple_signin(id.c_str(), pwd.c_str(), ani.empty() ? nullptr : ani.c_str(),
                                   machine.c_str(), storage.c_str(), remember ? 1 : 0,
                                   team.empty() ? nullptr : team.c_str(), twoFactorCallback,
                                   teamCallback, nullptr, &session, &summary, &error);
    jstring out = envelope(env, code, take(summary), take(error),
                           reinterpret_cast<jlong>(session));
    // A failed call may still hand back a session pointer; free it so nothing leaks.
    if (code != 0 && session != nullptr) si_sign_session_free(session);
    return out;
}

JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_signIpa(
        JNIEnv *env, jclass, jlong handle, jstring ipaPath, jstring udid, jstring deviceName,
        jstring pairingFile, jint memoryLimit, jboolean appGroup) {
    std::string ipa = jstr(env, ipaPath);
    std::string udidStr = jstr(env, udid);
    std::string name = jstr(env, deviceName);
    std::string pairing = jstr(env, pairingFile);

    char *signedPath = nullptr;
    char *error = nullptr;
    int32_t code = si_sign_ipa(reinterpret_cast<SignSession *>(handle), ipa.c_str(),
                               udidStr.empty() ? nullptr : udidStr.c_str(), name.c_str(),
                               pairing.empty() ? nullptr : pairing.c_str(), memoryLimit,
                               appGroup ? 1 : 0, &signedPath, &error);
    std::string summary = "signed: ";
    summary += signedPath == nullptr ? "" : signedPath;
    return envelope(env, code, code == 0 ? summary : "", take(error));
}

JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_signingAccount(JNIEnv *env, jclass,
                                                                        jlong handle) {
    char *json = nullptr;
    char *error = nullptr;
    int32_t code = si_signing_account(reinterpret_cast<SignSession *>(handle), &json, &error);
    return envelope(env, code, take(json), take(error));
}

JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_accountConfig(JNIEnv *env, jclass,
                                                                       jlong handle) {
    char *json = nullptr;
    char *error = nullptr;
    int32_t code = si_account_config(reinterpret_cast<SignSession *>(handle), &json, &error);
    return envelope(env, code, take(json), take(error));
}

JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_appIdQuota(JNIEnv *env, jclass,
                                                                     jlong handle,
                                                                     jstring bundleId) {
    std::string bundle = jstr(env, bundleId);
    char *json = nullptr;
    char *error = nullptr;
    int32_t code = si_appid_quota(reinterpret_cast<SignSession *>(handle), bundle.c_str(), &json,
                                  &error);
    return envelope(env, code, take(json), take(error));
}

JNIEXPORT void JNICALL Java_com_sidedroid_core_Native_signSessionFree(JNIEnv *, jclass,
                                                                      jlong handle) {
    si_sign_session_free(reinterpret_cast<SignSession *>(handle));
}

JNIEXPORT jint JNICALL Java_com_sidedroid_core_Native_forgetAppleSession(JNIEnv *env, jclass,
                                                                         jstring storage,
                                                                         jstring appleId) {
    return si_forget_apple_session(jstr(env, storage).c_str(), jstr(env, appleId).c_str());
}

// ---------------- certificates ----------------
JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_certSignin(
        JNIEnv *env, jclass, jstring appleId, jstring password, jstring anisetteUrl,
        jstring machineName, jstring storageDir, jstring teamId) {
    std::string id = jstr(env, appleId);
    std::string pwd = jstr(env, password);
    std::string ani = jstr(env, anisetteUrl);
    std::string machine = jstr(env, machineName);
    std::string storage = jstr(env, storageDir);
    std::string team = jstr(env, teamId);

    CertSession *session = nullptr;
    char *summary = nullptr;
    char *error = nullptr;
    int32_t code = si_cert_signin(id.c_str(), pwd.c_str(), ani.c_str(), machine.c_str(),
                                  storage.c_str(), team.empty() ? nullptr : team.c_str(),
                                  twoFactorCallback, teamCallback, nullptr, &session, &summary,
                                  &error);
    jstring out = envelope(env, code, take(summary), take(error),
                           reinterpret_cast<jlong>(session));
    if (code != 0 && session != nullptr) si_cert_session_free(session);
    return out;
}

JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_certList(JNIEnv *env, jclass,
                                                                  jlong handle) {
    char *json = nullptr;
    char *error = nullptr;
    int32_t code = si_cert_list(reinterpret_cast<CertSession *>(handle), &json, &error);
    return envelope(env, code, take(json), take(error));
}

JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_certRevoke(JNIEnv *env, jclass,
                                                                    jlong handle,
                                                                    jstring serial) {
    char *error = nullptr;
    int32_t code = si_cert_revoke(reinterpret_cast<CertSession *>(handle),
                                  jstr(env, serial).c_str(), &error);
    return envelope(env, code, code == 0 ? "revoked" : "", take(error));
}

JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_certImport(JNIEnv *env, jclass,
                                                                    jlong handle,
                                                                    jbyteArray p12,
                                                                    jstring password) {
    jsize len = p12 == nullptr ? 0 : env->GetArrayLength(p12);
    std::vector<uint8_t> bytes(static_cast<size_t>(len));
    if (len > 0) env->GetByteArrayRegion(p12, 0, len, reinterpret_cast<jbyte *>(bytes.data()));
    char *json = nullptr;
    char *error = nullptr;
    int32_t code = si_cert_import(reinterpret_cast<CertSession *>(handle), bytes.data(),
                                  bytes.size(), jstr(env, password).c_str(), &json, &error);
    return envelope(env, code, take(json), take(error));
}

JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_certExport(JNIEnv *env, jclass,
                                                                    jlong handle,
                                                                    jstring serial,
                                                                    jstring password,
                                                                    jstring outPath) {
    char *error = nullptr;
    int32_t code = si_cert_export(reinterpret_cast<CertSession *>(handle),
                                  jstr(env, serial).c_str(), jstr(env, password).c_str(),
                                  jstr(env, outPath).c_str(), &error);
    return envelope(env, code, code == 0 ? jstr(env, outPath) : "", take(error));
}

JNIEXPORT void JNICALL Java_com_sidedroid_core_Native_certSessionFree(JNIEnv *, jclass,
                                                                      jlong handle) {
    si_cert_session_free(reinterpret_cast<CertSession *>(handle));
}

// ---------------- entitlements ----------------
JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_appIdList(JNIEnv *env, jclass,
                                                                   jlong handle) {
    char *json = nullptr;
    char *error = nullptr;
    int32_t code = si_appid_list(reinterpret_cast<CertSession *>(handle), &json, &error);
    return envelope(env, code, take(json), take(error));
}

JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_appIdEnable(JNIEnv *env, jclass,
                                                                     jlong handle,
                                                                     jstring appIdId,
                                                                     jstring capabilities) {
    char *json = nullptr;
    char *error = nullptr;
    int32_t code = si_appid_enable(reinterpret_cast<CertSession *>(handle),
                                   jstr(env, appIdId).c_str(), jstr(env, capabilities).c_str(),
                                   &json, &error);
    return envelope(env, code, take(json), take(error));
}

// ---------------- pairing port ----------------
JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_findPairingPort(JNIEnv *env, jclass,
                                                                         jstring deviceIp,
                                                                         jintArray tried) {
    std::vector<uint16_t> triedPorts;
    if (tried != nullptr) {
        jsize n = env->GetArrayLength(tried);
        std::vector<jint> tmp(static_cast<size_t>(n));
        env->GetIntArrayRegion(tried, 0, n, tmp.data());
        for (jint p : tmp) triedPorts.push_back(static_cast<uint16_t>(p));
    }
    uint16_t port = 0;
    char *summary = nullptr;
    int32_t code = si_find_pairing_port(jstr(env, deviceIp).c_str(), triedPorts.data(),
                                        triedPorts.size(), &port, &summary);
    std::string text = "{\"code\":" + std::to_string(code) + ",\"port\":" +
                       std::to_string(port) + ",\"summary\":\"" + escape(take(summary)) +
                       "\",\"error\":\"\"}";
    return env->NewStringUTF(text.c_str());
}

JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_probePairingPort(JNIEnv *env, jclass,
                                                                          jstring deviceIp,
                                                                          jint port) {
    char *summary = nullptr;
    int32_t code = si_probe_pairing_port(jstr(env, deviceIp).c_str(),
                                         static_cast<uint16_t>(port), &summary);
    std::string text = "{\"code\":" + std::to_string(code) + ",\"port\":" +
                       std::to_string(port) + ",\"summary\":\"" + escape(take(summary)) +
                       "\",\"error\":\"\"}";
    return env->NewStringUTF(text.c_str());
}

// ---------------- transport: install + JIT ----------------

JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_installIpa(
        JNIEnv *env, jclass, jlong, jstring deviceIp, jint port, jstring pairingFile,
        jstring signedAppPath, jstring bundleId) {
    std::string ip = jstr(env, deviceIp);
    std::string pairing = jstr(env, pairingFile);
    std::string app = jstr(env, signedAppPath);
    std::string bundle = jstr(env, bundleId);
    if (app.empty()) return envelope(env, 7, "", "signed .app path is empty");
    if (pairing.empty() || !std::ifstream(pairing).good()) {
        return envelope(env, 7, "", "pairing file missing: " + pairing);
    }
    char *error = nullptr;
    int rc = sd_install_wifi(pairing.c_str(), ip.c_str(), port, app.c_str(), bundle.c_str(),
                             &error);
    std::string text = take(error);
    return envelope(env, rc, rc == 0 ? "installed " + bundle : "", rc == 0 ? "" : text);
}

JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_installUsb(
        JNIEnv *env, jclass, jstring udid, jint deviceId, jstring signedAppPath,
        jstring bundleId) {
    std::string app = jstr(env, signedAppPath);
    std::string bundle = jstr(env, bundleId);
    if (app.empty()) return envelope(env, 7, "", "signed .app path is empty");
    char *error = nullptr;
    int rc = sd_install_usb(jstr(env, udid).c_str(), static_cast<uint32_t>(deviceId),
                            app.c_str(), bundle.c_str(), &error);
    std::string text = take(error);
    return envelope(env, rc, rc == 0 ? "installed " + bundle : "", rc == 0 ? "" : text);
}

JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_usbDevices(JNIEnv *env, jclass) {
    char *json = nullptr;
    char *error = nullptr;
    int rc = sd_usb_devices(&json, &error);
    std::string text = "{\"code\":" + std::to_string(rc) + ",\"devices\":" +
                       (json == nullptr ? std::string("[]") : std::string(json)) +
                       ",\"error\":\"" + escape(take(error)) + "\"}";
    free(json);
    return env->NewStringUTF(text.c_str());
}

JNIEXPORT jstring JNICALL Java_com_sidedroid_core_Native_jitAttach(
        JNIEnv *env, jclass, jstring deviceIp, jint port, jstring pairingFile, jint pid) {
    char *error = nullptr;
    int rc = sd_jit_attach(jstr(env, pairingFile).c_str(), jstr(env, deviceIp).c_str(), port,
                           pid, &error);
    return envelope(env, rc, rc == 0 ? "JIT 已附加，保持连接" : "", take(error));
}

JNIEXPORT void JNICALL Java_com_sidedroid_core_Native_jitDetach(JNIEnv *, jclass) {
    sd_jit_detach();
}

}  // extern "C"
