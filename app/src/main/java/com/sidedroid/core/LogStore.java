package com.sidedroid.core;

import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

/** Ring buffer of Rust/C log lines, mirroring SideInstaller's LogStore. */
public final class LogStore {
    private static final int MAX_LINES = 3000;
    private static final List<String> LINES = new ArrayList<>();
    private static final List<Runnable> LISTENERS = new ArrayList<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private LogStore() {}

    public static void append(String line) {
        synchronized (LINES) {
            LINES.add(line);
            if (LINES.size() > MAX_LINES) {
                LINES.subList(0, LINES.size() - MAX_LINES).clear();
            }
        }
        MAIN.post(() -> {
            for (Runnable r : snapshotListeners()) r.run();
        });
    }

    private static List<Runnable> snapshotListeners() {
        synchronized (LISTENERS) {
            return new ArrayList<>(LISTENERS);
        }
    }

    public static void addListener(Runnable r) {
        synchronized (LISTENERS) {
            LISTENERS.add(r);
        }
    }

    public static void removeListener(Runnable r) {
        synchronized (LISTENERS) {
            LISTENERS.remove(r);
        }
    }

    public static String text() {
        StringBuilder sb = new StringBuilder();
        synchronized (LINES) {
            for (String l : LINES) sb.append(l).append('\n');
        }
        return sb.toString();
    }

    public static void clear() {
        synchronized (LINES) {
            LINES.clear();
        }
        MAIN.post(() -> {
            for (Runnable r : snapshotListeners()) r.run();
        });
    }
}
