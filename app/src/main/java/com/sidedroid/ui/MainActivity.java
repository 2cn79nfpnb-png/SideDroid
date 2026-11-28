package com.sidedroid.ui;

import android.os.Bundle;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.widget.EditText;

import java.io.File;
import java.io.FileInputStream;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.sidedroid.R;
import com.sidedroid.core.Core;
import com.sidedroid.core.TeamPicker;
import com.sidedroid.core.TwoFactor;

import org.json.JSONArray;
import org.json.JSONObject;

/** Three tabs, like the iOS app: Install / Tools / About. */
public class MainActivity extends AppCompatActivity implements TwoFactor.Ui, TeamPicker.Ui {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        Core.init(this);

        BottomNavigationView nav = findViewById(R.id.nav);
        nav.setOnNavigationItemSelectedListener(item -> {
            show(item.getItemId());
            return true;
        });
        nav.setSelectedItemId(R.id.nav_install);
        showCrashIfAny();
        showCrashReportIfAny();
    }

    /** A crash on a phone with no adb is otherwise invisible; surface the last one. */
    private void showCrashReportIfAny() {
        java.io.File file = new java.io.File(getFilesDir(), "crash.log");
        if (!file.exists()) return;
        String text;
        try {
            text = new String(java.nio.file.Files.readAllBytes(file.toPath()));
        } catch (Exception e) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("上次崩了")
                .setMessage(text.length() > 4000 ? text.substring(0, 4000) : text)
                .setPositiveButton("复制", (d, w) -> {
                    android.content.ClipboardManager cm =
                            (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", text));
                })
                .setNegativeButton("删掉", (d, w) -> file.delete())
                .show();
    }

    /** A crash on the last run leaves files/crash.log; surface it instead of hiding it. */
    private void showCrashIfAny() {
        java.io.File f = new java.io.File(getFilesDir(), "crash.log");
        if (!f.exists()) return;
        String text;
        try {
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            r.close();
            text = sb.toString();
        } catch (Exception e) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("上次崩溃了")
                .setMessage(text.length() > 4000 ? text.substring(0, 4000) : text)
                .setPositiveButton("复制", (d, w) -> {
                    android.content.ClipboardManager cm =
                            (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", text));
                    f.delete();
                })
                .setNegativeButton("删除", (d, w) -> f.delete())
                .show();
    }

    private void show(int itemId) {
        Fragment f;
        if (itemId == R.id.nav_store) f = new StoreFragment();
        else if (itemId == R.id.nav_tools) f = new ToolsFragment();
        else if (itemId == R.id.nav_about) f = new AboutFragment();
        else f = new InstallFragment();
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.container, f)
                .commitNow();
    }

    @Override
    protected void onResume() {
        super.onResume();
        TwoFactor.attach(this);
        TeamPicker.attach(this);
    }

    @Override
    protected void onPause() {
        TwoFactor.detach(this);
        TeamPicker.detach(this);
        super.onPause();
    }

    @Override
    public void show(String requestJson, TwoFactor.Answer answer) {
        String method = "choose";
        try {
            method = new JSONObject(requestJson).optString("method", "choose");
        } catch (Exception ignored) {
        }
        final EditText input = new EditText(this);
        new AlertDialog.Builder(this)
                .setTitle("Apple 需要验证")
                .setMessage("验证码发送到了：" + method + "。输入验证码继续。")
                .setView(input)
                .setCancelable(false)
                .setPositiveButton("确定", (d, w) -> answer.code(input.getText().toString().trim()))
                .setNeutralButton("改用短信", (d, w) -> answer.sms(0))
                .setNegativeButton("取消登录", (d, w) -> answer.cancel())
                .show();
    }

    @Override
    public void show(String teamsJson, TeamPicker.Answer answer) {
        String[] ids;
        String[] labels;
        try {
            JSONArray arr = new JSONArray(teamsJson);
            ids = new String[arr.length()];
            labels = new String[arr.length()];
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                ids[i] = o.optString("teamId", "");
                labels[i] = o.optString("name", "") + " (" + ids[i] + ") · "
                        + o.optString("kind", "");
            }
        } catch (Exception e) {
            answer.cancel();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("选择签名团队")
                .setCancelable(false)
                .setItems(labels, (d, which) -> answer.pick(ids[which]))
                .setNegativeButton("取消", (d, w) -> answer.cancel())
                .show();
    }
}
