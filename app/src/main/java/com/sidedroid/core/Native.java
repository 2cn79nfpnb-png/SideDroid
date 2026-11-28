package com.sidedroid.core;

/**
 * 1:1 JNI bridge over the original C ABI in rust-core/include/sideinstaller.h.
 *
 * Every fallible entry point returns a JSON envelope instead of juggling out-params:
 *   {"code":0,"summary":"...","error":"...","handle":123}
 * so the Kotlin/Java layer never sees a raw pointer. Handles are opaque longs the
 * Rust core owns; free them with signSessionFree()/certSessionFree().
 */
public final class Native {
    static {
        System.loadLibrary("sidedroid");
    }

    private Native() {}

    // ---- logging spine (si_log_init / si_log_set_verbose / si_ping) ----
    public static native void logInit();
    public static native void logVerbose(boolean verbose);
    public static native String ping();

    // ---- account + signing ----
    public static native String appleSignin(String appleId, String password, String anisetteUrl,
                                            String machineName, String storageDir,
                                            boolean rememberSession, String teamId);
    public static native String signIpa(long session, String ipaPath, String udid,
                                        String deviceName, String pairingFile,
                                        int memoryLimit, boolean appGroup);
    public static native String signingAccount(long session);
    public static native String accountConfig(long session);
    public static native String appIdQuota(long session, String bundleId);
    public static native void signSessionFree(long session);
    public static native int forgetAppleSession(String storageDir, String appleId);

    // ---- certificates (si_cert_*) ----
    public static native String certSignin(String appleId, String password, String anisetteUrl,
                                           String machineName, String storageDir, String teamId);
    public static native String certList(long session);
    public static native String certRevoke(long session, String serialNumber);
    public static native String certImport(long session, byte[] p12, String password);
    public static native String certExport(long session, String serialNumber, String password,
                                          String outPath);
    public static native void certSessionFree(long session);

    // ---- entitlements on App IDs ----
    public static native String appIdList(long session);
    public static native String appIdEnable(long session, String appIdId, String capabilitiesCsv);

    // ---- pairing-port probes (the Android replacement for the loopback VPN) ----
    public static native String findPairingPort(String deviceIp, int[] triedPorts);
    public static native String probePairingPort(String deviceIp, int port);

    // ---- milestone 2: RSD tunnel + installation_proxy ----
    public static native String installIpa(long session, String deviceIp, int port,
                                           String pairingFile, String signedAppPath,
                                           String bundleId);

    // ---- USB (needs a local usbmuxd on 127.0.0.1:27015) ----
    public static native String installUsb(String udid, int deviceId, String signedAppPath,
                                           String bundleId);
    public static native String usbDevices();

    // ---- JIT (debug proxy vAttach; keep the connection alive) ----
    public static native String jitAttach(String deviceIp, int port, String pairingFile, int pid);
    public static native void jitDetach();

    /** Called from Rust (arbitrary thread) for every log line. */
    static void onLog(String line) {
        LogStore.append(line);
    }

    /** Blocks the Rust caller until the UI answers the 2FA prompt. Return a JSON answer. */
    static String onTwoFactor(String requestJson) {
        return TwoFactor.prompt(requestJson);
    }

    /** Blocks the Rust caller until the UI picks a developer team; return the team id. */
    static String onTeamPick(String teamsJson) {
        return TeamPicker.pick(teamsJson);
    }
}
