package com.sidedroid;

import android.app.Application;
import android.os.Process;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;

import com.sidedroid.core.Core;
import com.sidedroid.core.LogStore;
import com.sidedroid.core.Native;
import com.sidedroid.core.Prefs;

public class SideDroidApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Core.init(this);
        Native.logVerbose(Prefs.verbose());
        LogStore.append("[app] SideDroid started, native lib loaded");
        installCrashHandler();
    }

    /**
     * No adb on the user's phone, so a crash has to leave a note we can read on the
     * next launch: MainActivity pops it up and offers to copy.
     */
    private void installCrashHandler() {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                StringWriter sw = new StringWriter();
                throwable.printStackTrace(new PrintWriter(sw));
                File out = new File(getFilesDir(), "crash.log");
                try (FileOutputStream fos = new FileOutputStream(out, false)) {
                    fos.write(("thread " + thread.getName() + "\n" + sw).getBytes());
                }
            } catch (Throwable ignored) {
                // Never mask the original crash.
            }
            if (previous != null) previous.uncaughtException(thread, throwable);
            else Process.killProcess(Process.myPid());
        });
    }
}
