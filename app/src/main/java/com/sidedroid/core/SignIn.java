package com.sidedroid.core;

import org.json.JSONObject;

/**
 * Sign-in with the anisette rotation SideInstaller's Auto mode has.
 *
 * Key rule, and the reason the first draft felt worse than the original: the anisette
 * identity is per server, and the saved developer ticket belongs to that identity. So we
 * keep a sticky "pick" and only rotate when the pick's own sign-in fails — a switch means a
 * new identity, which means a new 2FA.
 */
public final class SignIn {
    public interface Progress {
        void step(String message);
    }

    private SignIn() {}

    public static String run(String appleId, String password, String teamId, Progress progress) {
        String mode = Prefs.anisetteMode();
        boolean pinned = !"auto".equals(mode) && !mode.isEmpty();
        java.util.List<String> candidates = pinned
                ? java.util.Collections.singletonList(mode)
                : AnisetteServers.candidates(Prefs.anisettePick());

        JSONObject last = null;
        int attempts = 0;
        for (String server : candidates) {
            if (attempts++ >= 8) break;
            if (progress != null) {
                progress.step("尝试 " + AnisetteServers.labelOf(server) + " …");
            }
            LogStore.append("[signin] trying anisette " + server);
            String raw = Native.appleSignin(appleId, password, server, Prefs.machineName(),
                    Core.storageDir(), true, teamId);
            JSONObject env;
            try {
                env = new JSONObject(raw);
            } catch (Exception e) {
                continue;
            }
            last = env;
            if (env.optInt("code", 0) == 0) {
                Prefs.setAnisettePick(server);
                AnisetteServers.RecentFailures.clear(server);
                try {
                    env.put("summary", "签名会话已建立 · " + AnisetteServers.labelOf(server));
                    env.put("server", server);
                    env.put("ticket", Tickets.describe(appleId));
                } catch (org.json.JSONException ignored) {
                }
                return env.toString();
            }
            String error = env.optString("error", "");
            if (isServerFault(error)) {
                AnisetteServers.RecentFailures.record(server);
                LogStore.append("[signin] " + server + " looks down: " + error);
                // Rotating inside the same ADI library keeps the identity, so the saved
                // ticket survives; anything else would cost a second factor.
                continue;
            }
            // Apple refused, or the account itself failed: rotating won't help.
            return env.toString();
        }

        if (last == null) {
            return "{\"code\":9,\"error\":\"没有可用的签名服务器\"}";
        }
        try {
            last.put("summary", "所有服务器都失败了，最后一次：" + last.optString("error", ""));
        } catch (Exception ignored) {
        }
        return last.toString();
    }

    /** Whether the error describes the server, not the account: the only case worth rotating. */
    private static boolean isServerFault(String error) {
        if (error == null) return false;
        String e = error.toLowerCase();
        return e.contains("anisette") || e.contains("timed out") || e.contains("timeout")
                || e.contains("connection") || e.contains("unreachable") || e.contains("dns")
                || e.contains("http 5") || e.contains("-45061") || e.contains("adi_pb");
    }
}
