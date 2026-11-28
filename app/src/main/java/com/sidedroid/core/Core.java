package com.sidedroid.core;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** App-wide plumbing: storage dirs, one blocking worker, JSON envelopes, prefs. */
public final class Core {
    public interface Callback {
        /** Runs on the main thread. {@code obj} is null when the envelope had no payload. */
        void done(boolean ok, JSONObject obj);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "sidedroid-core");
        t.setPriority(Thread.NORM_PRIORITY);
        return t;
    });

    private static Context appContext;
    private static File storageDir;

    private Core() {}

    public static void init(Context ctx) {
        appContext = ctx.getApplicationContext();
        storageDir = new File(appContext.getFilesDir(), "signing");
        //noinspection ResultOfMethodCallIgnored
        storageDir.mkdirs();
        Native.logInit();
        LogStore.append("[core] " + Native.ping());
    }

    public static Context context() {
        return appContext;
    }

    public static String storageDir() {
        return storageDir.getAbsolutePath();
    }

    /** Persistent (not cache): re-sign needs the IPA weeks later, cache can be cleared. */
    public static File storeDir(String name) {
        File f = new File(appContext.getFilesDir(), name);
        //noinspection ResultOfMethodCallIgnored
        f.mkdirs();
        return f;
    }

    public static File workDir(String name) {
        File f = new File(appContext.getCacheDir(), name);
        //noinspection ResultOfMethodCallIgnored
        f.mkdirs();
        return f;
    }

    /** Run a blocking Rust call off the main thread; deliver its envelope to the UI. */
    public static void run(final String label, final Task task, final Callback cb) {
        LogStore.append("[" + label + "] start");
        WORKER.execute(() -> {
            JSONObject obj = null;
            boolean ok = false;
            try {
                String raw = task.call();
                obj = raw == null || raw.isEmpty() ? new JSONObject() : new JSONObject(raw);
                ok = obj.optInt("code", 0) == 0;
                String summary = obj.optString("summary", "");
                String error = obj.optString("error", "");
                if (!summary.isEmpty()) LogStore.append("[" + label + "] " + summary);
                if (!error.isEmpty()) LogStore.append("[" + label + "] error: " + error);
            } catch (Exception e) {
                LogStore.append("[" + label + "] exception: " + e);
            }
            final JSONObject result = obj;
            final boolean success = ok;
            MAIN.post(() -> {
                if (cb != null) cb.done(success, result);
            });
        });
    }

    public interface Task {
        String call() throws Exception;
    }
}
