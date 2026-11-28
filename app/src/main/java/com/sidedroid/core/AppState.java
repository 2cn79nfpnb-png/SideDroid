package com.sidedroid.core;

/** Process-wide session handles. Rust owns the memory; we only hold opaque longs. */
public final class AppState {
    private static long signSession = 0L;
    private static long certSession = 0L;

    private AppState() {}

    public static synchronized long signSession() {
        return signSession;
    }

    public static synchronized void setSignSession(long handle) {
        if (signSession != 0L && signSession != handle) Native.signSessionFree(signSession);
        signSession = handle;
    }

    public static synchronized long certSession() {
        return certSession;
    }

    public static synchronized void setCertSession(long handle) {
        if (certSession != 0L && certSession != handle) Native.certSessionFree(certSession);
        certSession = handle;
    }

    public static synchronized void reset() {
        if (signSession != 0L) Native.signSessionFree(signSession);
        if (certSession != 0L) Native.certSessionFree(certSession);
        signSession = 0L;
        certSession = 0L;
    }
}
