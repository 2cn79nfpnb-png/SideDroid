package com.sidedroid.core;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The built-in store: an AltStore-shaped source.json shipped in assets/store/.
 *
 * Bundling it means the app has a browsable catalogue with zero network calls — the
 * download URL inside each entry is still GitHub, so "install" only needs the CDN.
 */
public final class IpaSource {

    public static final class App {
        public int number;
        public String name = "";
        public String bundleId = "";
        public String developer = "";
        public String subtitle = "";
        public String iconPath = "";
        public String version = "";
        public String minOs = "";
        public String downloadUrl = "";
        public String fileName = "";
        public long size = 0L;

        public String sizeLabel() {
            if (size <= 0) return "—";
            if (size < 1024L * 1024L) return String.format("%.0f KB", size / 1024.0);
            if (size < 1024L * 1024L * 1024L) return String.format("%.1f MB", size / 1048576.0);
            return String.format("%.2f GB", size / 1073741824.0);
        }
    }

    private static List<App> cache;

    private IpaSource() {}

    public static synchronized List<App> all() {
        if (cache != null) return cache;
        List<App> list = new ArrayList<>();
        try (InputStream in = Core.context().getAssets().open("store/source.json")) {
            byte[] buf = new byte[in.available()];
            //noinspection ResultOfMethodCallIgnored
            in.read(buf);
            JSONObject root = new JSONObject(new String(buf, "UTF-8"));
            JSONArray apps = root.optJSONArray("apps");
            if (apps != null) {
                for (int i = 0; i < apps.length(); i++) {
                    JSONObject o = apps.optJSONObject(i);
                    if (o == null) continue;
                    App a = new App();
                    a.number = o.optInt("number", i + 1);
                    a.name = o.optString("name", "");
                    a.bundleId = o.optString("bundleIdentifier", "");
                    a.developer = o.optString("developerName", "");
                    a.subtitle = o.optString("subtitle", "");
                    a.iconPath = o.optString("icon", "");
                    JSONArray versions = o.optJSONArray("versions");
                    if (versions != null && versions.length() > 0) {
                        JSONObject v = versions.optJSONObject(0);
                        if (v != null) {
                            a.version = v.optString("version", "");
                            a.minOs = v.optString("minOSVersion", "");
                            a.downloadUrl = v.optString("downloadURL", "");
                            a.fileName = v.optString("fileName", "");
                            a.size = v.optLong("size", 0L);
                        }
                    }
                    list.add(a);
                }
            }
        } catch (Exception e) {
            LogStore.append("[store] source.json 读取失败: " + e);
        }
        cache = Collections.unmodifiableList(list);
        return cache;
    }

    public static App byNumber(int number) {
        for (App a : all()) if (a.number == number) return a;
        return null;
    }

    /** Icons live in assets; 144px PNGs are small enough to decode straight through. */
    public static Bitmap icon(App app) {
        if (app == null || app.iconPath.isEmpty()) return null;
        try (InputStream in = Core.context().getAssets().open(app.iconPath)) {
            return BitmapFactory.decodeStream(in);
        } catch (Exception e) {
            return null;
        }
    }
}
