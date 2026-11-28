package com.sidedroid.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Port of SideInstaller's AnisetteServers.swift, trimmed to what the app needs.
 *
 * Why this matters: the anisette identity is keyed to the server that issued it, and the
 * saved developer ticket is keyed to that identity. Pick a server, keep it, and the second
 * sign-in costs no password and no 2FA. Rotate servers and every switch throws the ticket
 * away — which is exactly the bug the first draft had.
 */
public final class AnisetteServers {
    public static final String AUTO = "auto";

    public static final class Server {
        public final String name;
        public final String address;

        public Server(String name, String address) {
            this.name = name;
            this.address = address;
        }

        public String label() {
            return name + "  ·  " + address;
        }
    }

    /** lillq's pool: the default since 2.1.1, on Apple's macOS ADI library. */
    public static final Server FALLBACK =
            new Server("lillq（默认）", "https://anisette.lillq.me");

    public static final List<Server> BUNDLED = new ArrayList<>();
    public static final List<Server> EXTRAS = new ArrayList<>();

    static {
        BUNDLED.add(new Server("SideStore", "https://ani.sidestore.io"));
        BUNDLED.add(new Server("SideStore (.app)", "https://ani.sidestore.app"));
        BUNDLED.add(new Server("SideStore (.zip)", "https://ani.sidestore.zip"));
        BUNDLED.add(new Server("SideStore (.xyz)", "https://ani.846969.xyz"));
        BUNDLED.add(new Server("SideStore (New)", "https://new.ani.sidestore.io"));
        BUNDLED.add(new Server("SideStore (Windows ADI)", "https://win.ani.sidestore.io"));
        BUNDLED.add(new Server("jkcoxson", "https://mac-ani.jkcoxson.com"));
        BUNDLED.add(new Server("jkcoxson (Mac ADI)", "https://ani.jkcoxson.com"));
        BUNDLED.add(new Server("nythepegasus", "https://ani.npeg.us"));
        BUNDLED.add(new Server("Macley", "http://5.249.163.88:6969"));
        BUNDLED.add(new Server("WE. Studio", "https://anisette.wedotstud.io"));
        BUNDLED.add(new Server("SteX", "https://ani.xu30.top"));
        BUNDLED.add(new Server("owoellen", "https://ani.owoellen.rocks"));
        BUNDLED.add(new Server("iDH Server", "https://ani.idevicehacked.com"));
        BUNDLED.add(new Server("neoarz", "https://ani.neoarz.com"));
        BUNDLED.add(new Server("pythonplayer123", "https://ani3server.fly.dev"));
        BUNDLED.add(new Server("Jayden's Server", "https://ani.jaydenha.uk"));
        BUNDLED.add(new Server("crystall1nedev's server", "https://anisette.crystall1ne.dev"));
        BUNDLED.add(new Server("ethxn's omnisette server", "https://omni.ethxn.xyz"));

        EXTRAS.add(FALLBACK);
        EXTRAS.add(new Server("StikStore (Mac ADI)", "https://ani3.stikstore.app"));
        EXTRAS.add(new Server("StikStore 2 (Mac ADI)", "https://ani2.stikstore.app"));
        EXTRAS.add(new Server("iLoader (Mac ADI)", "https://ani.iloader.app"));
    }

    public static List<Server> all() {
        List<Server> out = new ArrayList<>(BUNDLED);
        for (Server s : EXTRAS) {
            boolean seen = false;
            for (Server b : BUNDLED) {
                if (normalized(b.address).equals(normalized(s.address))) {
                    seen = true;
                    break;
                }
            }
            if (!seen) out.add(s);
        }
        return out;
    }

    // ---- ADI libraries: an identity works only across servers of the same library ----

    private static final String[] MAC_ORDER = {
            "new.ani.sidestore.io", "mac-ani.jkcoxson.com", "ani.iloader.app",
            "ani3.stikstore.app", "ani.jkcoxson.com", "ani2.stikstore.app"
    };
    private static final Set<String> MAC_HOSTS = new HashSet<>();
    private static final Set<String> WINDOWS_HOSTS = new HashSet<>();
    private static final Set<String> POOL_HOSTS = new HashSet<>();

    static {
        for (String h : MAC_ORDER) MAC_HOSTS.add(h);
        WINDOWS_HOSTS.add("win.ani.sidestore.io");
        POOL_HOSTS.add("anisette.lillq.me");
    }

    public enum Library { MAC, WINDOWS, POOL, ANDROID }

    private static String hostOf(String address) {
        String a = normalized(address);
        int scheme = a.indexOf("://");
        String rest = scheme >= 0 ? a.substring(scheme + 3) : a;
        int slash = rest.indexOf('/');
        if (slash >= 0) rest = rest.substring(0, slash);
        int colon = rest.indexOf(':');
        return colon >= 0 ? rest.substring(0, colon) : rest;
    }

    public static Library libraryOf(String address) {
        String host = hostOf(address);
        if (POOL_HOSTS.contains(host)) return Library.POOL;
        if (MAC_HOSTS.contains(host)) return Library.MAC;
        if (WINDOWS_HOSTS.contains(host)) return Library.WINDOWS;
        return Library.ANDROID;
    }

    public static boolean isMac(String address) {
        return libraryOf(address) == Library.MAC;
    }

    public static String normalized(String address) {
        if (address == null) return "";
        String a = address.trim().toLowerCase();
        while (a.endsWith("/")) a = a.substring(0, a.length() - 1);
        return a;
    }

    public static Server byAddress(String address) {
        String key = normalized(address);
        for (Server s : all()) {
            if (normalized(s.address).equals(key)) return s;
        }
        return null;
    }

    public static String labelOf(String address) {
        Server s = byAddress(address);
        return s == null ? address : s.name;
    }

    /**
     * Sign-in order for Auto: the saved pick first, then the rest of its library, then
     * lillq's pool, then the macOS servers, then Windows. Android-library servers are left
     * out unless they are the pick — Apple refuses new sign-ins through them (-80046), but
     * an existing ticket still renews.
     */
    public static List<String> candidates(String pick) {
        Set<String> failing = RecentFailures.addresses();
        List<String> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();

        List<String> mac = new ArrayList<>();
        List<String> windows = new ArrayList<>();
        List<String> pool = new ArrayList<>();
        List<String> android = new ArrayList<>();
        List<String> allAddresses = new ArrayList<>();
        Map<String, Server> lookup = new java.util.HashMap<>();
        for (Server s : all()) {
            allAddresses.add(s.address);
            lookup.put(normalized(s.address), s);
        }
        for (String a : allAddresses) {
            switch (libraryOf(a)) {
                case MAC: mac.add(a); break;
                case WINDOWS: windows.add(a); break;
                case POOL: pool.add(a); break;
                default: android.add(a); break;
            }
        }
        // MAC_ORDER first, then the rest in list order.
        List<String> orderedMac = new ArrayList<>();
        for (String host : MAC_ORDER) {
            for (String a : mac) {
                if (hostOf(a).equals(host)) orderedMac.add(a);
            }
        }
        for (String a : mac) {
            if (!orderedMac.contains(a)) orderedMac.add(a);
        }

        if (pick != null && !pick.isEmpty()) {
            out.add(pick);
            seen.add(normalized(pick));
            switch (libraryOf(pick)) {
                case MAC: addGroup(out, seen, failing, orderedMac); break;
                case WINDOWS: addGroup(out, seen, failing, windows); break;
                default: break;  // pool / android picks stand alone
            }
        }
        addGroup(out, seen, failing, new ArrayList<>(pool));
        addGroup(out, seen, failing, orderedMac);
        addGroup(out, seen, failing, windows);
        return out;
    }

    private static void addGroup(List<String> out, Set<String> seen, Set<String> failing,
                                 List<String> group) {
        List<String> failed = new ArrayList<>();
        for (String a : group) {
            if (!seen.add(normalized(a))) continue;
            if (failing.contains(normalized(a))) failed.add(a);
            else out.add(a);
        }
        for (String a : failed) {
            if (!out.contains(a)) out.add(a);
        }
    }

    /** Servers whose own sign-in failed lately; kept 12 h, like the upstream window. */
    public static final class RecentFailures {
        private static final long WINDOW_MS = 12L * 60 * 60 * 1000;

        private RecentFailures() {}

        private static java.util.Map<String, Long> read() {
            java.util.Map<String, Long> out = new java.util.HashMap<>();
            String raw = Prefs.rawFailures();
            if (raw.isEmpty()) return out;
            long now = System.currentTimeMillis();
            for (String entry : raw.split(";")) {
                int bar = entry.lastIndexOf('|');
                if (bar <= 0) continue;
                try {
                    long at = Long.parseLong(entry.substring(bar + 1));
                    if (now - at < WINDOW_MS) {
                        out.put(entry.substring(0, bar), at);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            return out;
        }

        public static Set<String> addresses() {
            return new HashSet<>(read().keySet());
        }

        public static void record(String address) {
            java.util.Map<String, Long> failures = read();
            failures.put(normalized(address), System.currentTimeMillis());
            write(failures);
        }

        public static void clear(String address) {
            java.util.Map<String, Long> failures = read();
            if (failures.remove(normalized(address)) != null) write(failures);
        }

        private static void write(java.util.Map<String, Long> failures) {
            StringBuilder sb = new StringBuilder();
            for (java.util.Map.Entry<String, Long> e : failures.entrySet()) {
                if (sb.length() > 0) sb.append(';');
                sb.append(e.getKey()).append('|').append(e.getValue());
            }
            Prefs.setRawFailures(sb.toString());
        }
    }
}
