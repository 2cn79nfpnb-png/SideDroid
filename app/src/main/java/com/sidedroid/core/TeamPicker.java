package com.sidedroid.core;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** SITeamCb: when an Apple ID sits on several developer teams, ask which one signs. */
public final class TeamPicker {
    public interface Ui {
        void show(String teamsJson, Answer answer);
    }

    public static final class Answer {
        private final ArrayBlockingQueue<String> queue = new ArrayBlockingQueue<>(1);

        public void pick(String teamId) {
            queue.offer(teamId == null ? "" : teamId);
        }

        public void cancel() {
            queue.offer("");
        }

        private String await() throws InterruptedException {
            String s = queue.poll(120, TimeUnit.SECONDS);
            return s == null ? "" : s;
        }
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Ui ui;

    private TeamPicker() {}

    public static void attach(Ui u) {
        ui = u;
    }

    public static void detach(Ui u) {
        if (ui == u) ui = null;
    }

    static String pick(String teamsJson) {
        Ui target = ui;
        Answer answer = new Answer();
        if (target == null) return "";
        MAIN.post(() -> target.show(teamsJson, answer));
        try {
            return answer.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        }
    }
}
