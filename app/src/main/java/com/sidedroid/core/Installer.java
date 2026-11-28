package com.sidedroid.core;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;

/**
 * Download -> sign -> install, the same three steps the Install tab runs by hand.
 *
 * Store taps funnel through here so the two entry points cannot drift apart: the
 * session is reused when it is already open, the signing ticket stays the one from
 * files/signing/&lt;sha256(email)&gt;/, and the transport comes from Prefs.
 */
public final class Installer {

    public interface Progress {
        void step(String message);
    }

    private Installer() {}

    /** Reopens the developer session from the saved ticket; asks for 2FA only if needed. */
    public static boolean ensureSession(Progress p) {
        if (AppState.signSession() != 0L) return true;
        String id = Prefs.appleId();
        if (id.isEmpty()) {
            if (p != null) p.step("先到「安装」页登录一次 Apple ID");
            return false;
        }
        String raw = SignIn.run(id, "", Prefs.teamId(), p == null ? null : p::step);
        try {
            JSONObject env = new JSONObject(raw);
            long handle = env.optLong("handle", 0L);
            if (handle != 0L) {
                AppState.setSignSession(handle);
                return true;
            }
            if (p != null) p.step("需要重新登录：" + env.optString("error", ""));
        } catch (Exception e) {
            if (p != null) p.step("登录返回异常");
        }
        return false;
    }

    private static JSONObject envelope(int code, String error, String summary) {
        JSONObject o = new JSONObject();
        try {
            o.put("code", code);
            o.put("error", error);
            o.put("summary", summary);
        } catch (Exception ignored) {
        }
        return o;
    }

    /** Blocking; run on the Core worker. Returns a JSON envelope string. */
    public static String run(File ipa, String bundleIdHint, String displayName, int number,
                            Progress p) {
        if (ipa == null || !ipa.exists()) return envelope(2, "文件不存在", "").toString();
        if (p != null) p.step("签名中（这一步在手机里算，慢一点正常）…");
        if (!ensureSession(p)) return envelope(7, "没有签名会话", "").toString();

        String signed;
        try {
            signed = Native.signIpa(AppState.signSession(), ipa.getAbsolutePath(), "",
                    "SideDroid", Prefs.pairingFile(), 2, true);
        } catch (Throwable t) {
            return envelope(3, "签名异常：" + t, "").toString();
        }
        JSONObject env;
        try {
            env = new JSONObject(signed);
        } catch (Exception e) {
            return envelope(3, "签名返回异常", "").toString();
        }
        if (env.optInt("code", 0) != 0) {
            return envelope(env.optInt("code", -1), env.optString("error", "签名失败"), "").toString();
        }
        String appPath = env.optString("summary", "").replace("signed:", "").trim();
        if (appPath.isEmpty()) return envelope(3, "签名产物路径为空", "").toString();

        String bundle = bundleIdHint;
        if (bundle == null || bundle.isEmpty()) {
            bundle = new File(appPath).getName().replace(".app", "");
        }

        if (p != null) p.step("推送到 iPhone…");
        if ("usb".equals(Prefs.transportMode())) {
            JSONObject devices;
            try {
                devices = new JSONObject(Native.usbDevices());
            } catch (Exception e) {
                return envelope(4, "usbmuxd 查询失败（先在本机起 usbmuxd）", "").toString();
            }
            JSONArray arr = devices.optJSONArray("devices");
            if (arr == null || arr.length() == 0) {
                return envelope(4, "没看到 USB 设备：先在本机起 usbmuxd 再插线", "").toString();
            }
            JSONObject d = null;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject candidate = arr.optJSONObject(i);
                if (candidate != null) {
                    d = candidate;
                    break;
                }
            }
            if (d == null) {
                return envelope(4, "USB 设备列表全是 null", "").toString();
            }
            return recordIfOk(Native.installUsb(d.optString("udid", ""), d.optInt("id", -1),
                    appPath, bundle), bundle, displayName, ipa, number);
        }

        String ip = Prefs.deviceIp();
        int port = Prefs.pairingPort();
        if (ip.isEmpty() || port == 0) {
            return envelope(5, "先在「安装」页填 iPhone 的 IP 和配对端口（或点 Wi-Fi 搜索）", "").toString();
        }
        if (Prefs.pairingFile().isEmpty()) {
            return envelope(5, "还没有 RPPairing 文件：工具 → 配对 里导入一次", "").toString();
        }
        return recordIfOk(Native.installIpa(AppState.signSession(), ip, port, Prefs.pairingFile(),
                appPath, bundle), bundle, displayName, ipa, number);
    }

    /**
     * A successful install is what makes a re-sign possible later, so remember the source
     * IPA and the bundle id here rather than at each call site.
     */
    private static String recordIfOk(String raw, String bundle, String displayName, File ipa, int number) {
        try {
            JSONObject env = new JSONObject(raw);
            if (env.optInt("code", 0) == 0) {
                String name = displayName == null || displayName.isEmpty() ? bundle : displayName;
                InstalledApps.record(bundle, name, ipa.getAbsolutePath(), number);
                LogStore.append("[install] recorded " + bundle + " for re-sign");
            }
        } catch (Exception ignored) {
        }
        return raw;
    }

    /** Human one-liner for a finished envelope. */
    public static String describe(String raw) {
        try {
            JSONObject env = new JSONObject(raw);
            if (env.optInt("code", 0) == 0) {
                String s = env.optString("summary", "");
                return s.isEmpty() ? "装好了" : "装好了 · " + s;
            }
            String err = env.optString("error", "");
            return "失败：" + (err.isEmpty() ? "code " + env.optInt("code", -1) : err);
        } catch (Exception e) {
            return "返回异常：" + raw;
        }
    }
}
