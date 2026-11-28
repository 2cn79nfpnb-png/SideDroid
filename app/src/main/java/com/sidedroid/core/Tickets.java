package com.sidedroid.core;

import org.json.JSONObject;

/** Saved developer ticket (account_dir/<sha256(email)>/developer_session.json). */
public final class Tickets {
    private final static char[] HEX = "0123456789abcdef".toCharArray();

    private Tickets() {}

    private static String sha256Hex(String text) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(text.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(HEX[(b >> 4) & 0xf]).append(HEX[b & 0xf]);
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    public static java.io.File fileFor(String appleId) {
        String hash = sha256Hex(appleId == null ? "" : appleId);
        return new java.io.File(new java.io.File(Core.storageDir(), hash), "developer_session.json");
    }

    public static boolean has(String appleId) {
        return fileFor(appleId).isFile();
    }

    /** Unix seconds the ticket is expected to expire, or 0 when it says nothing. */
    public static long expiryOf(String appleId) {
        java.io.File f = fileFor(appleId);
        if (!f.isFile()) return 0L;
        try {
            String text = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
            JSONObject obj = new JSONObject(text);
            long stated = obj.optLong("expiry", 0L);
            if (stated > 0) return stated;
            long duration = obj.optLong("duration", 0L);
            long savedAt = obj.optLong("saved_at", 0L);
            return duration > 0 && savedAt > 0 ? savedAt + duration : 0L;
        } catch (Exception e) {
            return 0L;
        }
    }

    public static String describe(String appleId) {
        java.io.File f = fileFor(appleId);
        if (!f.isFile()) return "没有保存的票据，这次要重新登录（可能要验证码）";
        long expiry = expiryOf(appleId);
        if (expiry <= 0) return "已保存票据（Apple 没给到期时间）";
        long left = expiry - System.currentTimeMillis() / 1000L;
        if (left <= 0) return "票据已过期，这次要重新登录";
        long hours = left / 3600;
        return "票据已保存，约 " + (hours >= 1 ? hours + " 小时" : Math.max(1, left / 60) + " 分钟") + "内免验证码";
    }

    public static boolean forget(String appleId) {
        java.io.File f = fileFor(appleId);
        return f.isFile() && f.delete();
    }
}
