package com.sidedroid.core;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class InstalledApps {

    private static final String PREFS_FILE = "sidedroid";
    private static final String KEY_APPS = "installed_apps";
    private static final long SEVEN_DAYS_MS = 7L * 86400000L;

    private InstalledApps() {}

    public static final class Record {
        public String bundleId;
        public String name;
        public String ipaPath;
        public int number;
        public long installedAt;
        public long expiresAt;

        public int daysLeft() {
            long now = System.currentTimeMillis();
            long diff = expiresAt - now;
            if (diff <= 0) return 0;
            return (int) Math.ceil(diff / 86400000.0);
        }

        public String daysLabel() {
            int left = daysLeft();
            if (left > 0) {
                return "剩 " + left + " 天";
            }
            return "已过期";
        }
    }

    private static SharedPreferences prefs() {
        return Core.context().getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE);
    }

    private static List<Record> parseJsonArray(JSONArray array) {
        List<Record> list = new ArrayList<>();
        if (array == null) return list;
        for (int i = 0; i < array.length(); i++) {
            try {
                JSONObject obj = array.getJSONObject(i);
                Record r = new Record();
                r.bundleId = obj.optString("bundleId", "");
                r.name = obj.optString("name", "");
                r.ipaPath = obj.optString("ipaPath", "");
                r.number = obj.optInt("number", 0);
                r.installedAt = obj.optLong("installedAt", 0);
                r.expiresAt = obj.optLong("expiresAt", 0);
                if (!r.bundleId.isEmpty() && !r.ipaPath.isEmpty()) {
                    list.add(r);
                }
            } catch (JSONException e) {
                LogStore.append("[installed] parse error: " + e.getMessage());
            }
        }
        return list;
    }

    private static JSONArray toJsonArray(List<Record> list) {
        JSONArray array = new JSONArray();
        for (Record r : list) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("bundleId", r.bundleId);
                obj.put("name", r.name);
                obj.put("ipaPath", r.ipaPath);
                obj.put("number", r.number);
                obj.put("installedAt", r.installedAt);
                obj.put("expiresAt", r.expiresAt);
                array.put(obj);
            } catch (JSONException e) {
                LogStore.append("[installed] serialize error: " + e.getMessage());
            }
        }
        return array;
    }

    public static synchronized List<Record> all() {
        SharedPreferences prefs = prefs();
        String json = prefs.getString(KEY_APPS, "[]");
        List<Record> list;
        try {
            JSONArray array = new JSONArray(json);
            list = parseJsonArray(array);
        } catch (JSONException e) {
            LogStore.append("[installed] load error: " + e.getMessage());
            list = new ArrayList<>();
        }

        List<Record> pruned = new ArrayList<>();
        boolean changed = false;
        for (Record r : list) {
            if (r.ipaPath.isEmpty() || !new File(r.ipaPath).exists()) {
                changed = true;
            } else {
                pruned.add(r);
            }
        }

        if (changed) {
            try {
                prefs.edit().putString(KEY_APPS, toJsonArray(pruned).toString()).apply();
            } catch (Exception e) {
                LogStore.append("[installed] prune persist error: " + e.getMessage());
            }
        }

        Collections.sort(pruned, (a, b) -> Long.compare(a.expiresAt, b.expiresAt));
        return pruned;
    }

    public static synchronized void record(String bundleId, String name, String ipaPath, int number) {
        if (bundleId == null || bundleId.isEmpty() || ipaPath == null || ipaPath.isEmpty()) {
            return;
        }
        SharedPreferences prefs = prefs();
        String json = prefs.getString(KEY_APPS, "[]");
        List<Record> list;
        try {
            JSONArray array = new JSONArray(json);
            list = parseJsonArray(array);
        } catch (JSONException e) {
            LogStore.append("[installed] record load error: " + e.getMessage());
            list = new ArrayList<>();
        }

        long now = System.currentTimeMillis();
        boolean found = false;
        for (Record r : list) {
            if (r.bundleId.equals(bundleId)) {
                r.name = name;
                r.ipaPath = ipaPath;
                if (number != 0) r.number = number;
                r.installedAt = now;
                r.expiresAt = now + SEVEN_DAYS_MS;
                found = true;
                break;
            }
        }
        if (!found) {
            Record r = new Record();
            r.bundleId = bundleId;
            r.name = name;
            r.ipaPath = ipaPath;
            r.number = number;
            r.installedAt = now;
            r.expiresAt = now + SEVEN_DAYS_MS;
            list.add(r);
        }

        try {
            prefs.edit().putString(KEY_APPS, toJsonArray(list).toString()).apply();
        } catch (Exception e) {
            LogStore.append("[installed] record persist error: " + e.getMessage());
        }
    }

    public static synchronized void remove(String bundleId) {
        if (bundleId == null || bundleId.isEmpty()) return;
        SharedPreferences prefs = prefs();
        String json = prefs.getString(KEY_APPS, "[]");
        List<Record> list;
        try {
            JSONArray array = new JSONArray(json);
            list = parseJsonArray(array);
        } catch (JSONException e) {
            LogStore.append("[installed] remove load error: " + e.getMessage());
            return;
        }

        boolean removed = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).bundleId.equals(bundleId)) {
                list.remove(i);
                removed = true;
            }
        }
        if (removed) {
            try {
                prefs.edit().putString(KEY_APPS, toJsonArray(list).toString()).apply();
            } catch (Exception e) {
                LogStore.append("[installed] remove persist error: " + e.getMessage());
            }
        }
    }

    public static synchronized void clear() {
        SharedPreferences prefs = prefs();
        prefs.edit().remove(KEY_APPS).apply();
    }
}