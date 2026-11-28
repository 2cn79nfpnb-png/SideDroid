package com.sidedroid.core;

import android.content.SharedPreferences;
import android.content.Context;

/** Settings the iOS app keeps in UserDefaults, kept in SharedPreferences here. */
public final class Prefs {
    private static final String FILE = "sidedroid";

    private Prefs() {}

    private static SharedPreferences sp() {
        return Core.context().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /**
     * What the user picked: {@code "auto"}, or one server address pinned by hand.
     * Auto still needs a sticky "pick" — see {@link #anisettePick()}.
     */
    public static String anisetteMode() {
        return sp().getString("anisette_mode", "auto");
    }

    public static void setAnisetteMode(String mode) {
        sp().edit().putString("anisette_mode", mode).apply();
    }

    /** The server that last signed in; its identity owns the saved ticket. */
    public static String anisettePick() {
        // First run: lillq's pool, the upstream default since 2.1.1.
        return sp().getString("anisette_pick", AnisetteServers.FALLBACK.address);
    }

    public static void setAnisettePick(String address) {
        sp().edit().putString("anisette_pick", address).apply();
    }

    /** The address to use right now: the pin, else the sticky pick. */
    public static String anisetteUrl() {
        String mode = anisetteMode();
        if (!"auto".equals(mode) && !mode.isEmpty()) return mode;
        return anisettePick();
    }

    public static String rawFailures() {
        return sp().getString("anisette_failures", "");
    }

    public static void setRawFailures(String raw) {
        sp().edit().putString("anisette_failures", raw).apply();
    }

    public static String machineName() {
        return sp().getString("machine_name", "SideDroid");
    }

    public static void setMachineName(String name) {
        sp().edit().putString("machine_name", name).apply();
    }

    public static String appleId() {
        return sp().getString("apple_id", "");
    }

    public static void setAppleId(String id) {
        sp().edit().putString("apple_id", id).apply();
    }

    public static String teamId() {
        return sp().getString("team_id", "");
    }

    public static void setTeamId(String id) {
        sp().edit().putString("team_id", id).apply();
    }

    public static String deviceIp() {
        return sp().getString("device_ip", "");
    }

    public static void setDeviceIp(String ip) {
        sp().edit().putString("device_ip", ip).apply();
    }

    public static int pairingPort() {
        return sp().getInt("pairing_port", 0);
    }

    public static void setPairingPort(int port) {
        sp().edit().putInt("pairing_port", port).apply();
    }

    public static String transportMode() {
        return sp().getString("transport_mode", "wifi");
    }

    public static void setTransportMode(String mode) {
        sp().edit().putString("transport_mode", mode).apply();
    }

    public static String pairingFile() {
        return sp().getString("pairing_file", "");
    }

    public static void setPairingFile(String path) {
        sp().edit().putString("pairing_file", path).apply();
    }

    public static boolean verbose() {
        return sp().getBoolean("verbose", false);
    }

    public static void setVerbose(boolean v) {
        sp().edit().putBoolean("verbose", v).apply();
    }
}
