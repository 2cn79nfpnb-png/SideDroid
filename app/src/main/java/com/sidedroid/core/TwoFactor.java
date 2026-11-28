package com.sidedroid.core;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * The Rust core's SITwoFactorCb, surfaced as a blocking Java call.
 *
 * Rust calls this on its own worker thread; we hand the request to the UI and wait for
 * the user's answer (code / sms / voice / devices / resend). An empty return aborts.
 */
public final class TwoFactor {
    public interface Ui {
        void show(String requestJson, Answer answer);
    }

    public static final class Answer {
        private final ArrayBlockingQueue<String> queue = new ArrayBlockingQueue<>(1);

        public void code(String code) {
            queue.offer("{\"action\":\"code\",\"code\":\"" + code.replace("\"", "") + "\"}");
        }

        public void sms(int numberId) {
            queue.offer("{\"action\":\"sms\",\"id\":" + numberId + "}");
        }

        public void voice(int numberId) {
            queue.offer("{\"action\":\"voice\",\"id\":" + numberId + "}");
        }

        public void devices() {
            queue.offer("{\"action\":\"devices\"}");
        }

        public void resend() {
            queue.offer("{\"action\":\"resend\"}");
        }

        public void cancel() {
            queue.offer("");
        }

        private String await() throws InterruptedException {
            String s = queue.poll(300, TimeUnit.SECONDS);
            return s == null ? "" : s;
        }
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Ui ui;

    private TwoFactor() {}

    public static void attach(Ui u) {
        ui = u;
    }

    public static void detach(Ui u) {
        if (ui == u) ui = null;
    }

    static String prompt(String requestJson) {
        Ui target = ui;
        Answer answer = new Answer();
        if (target == null) {
            LogStore.append("[2FA] no UI attached, cancelling sign-in");
            return "";
        }
        MAIN.post(() -> target.show(requestJson, answer));
        try {
            LogStore.append("[2FA] waiting for answer");
            return answer.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        }
    }
}
