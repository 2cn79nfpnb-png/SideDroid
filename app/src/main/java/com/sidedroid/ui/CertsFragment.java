package com.sidedroid.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.widget.EditText;
import android.widget.TextView;

import com.sidedroid.core.AppState;
import com.sidedroid.core.Core;
import com.sidedroid.core.Native;
import com.sidedroid.core.Prefs;

import java.io.File;
import java.io.IOException;
import java.io.FileOutputStream;
import java.io.InputStream;

/** Certificate management: list / revoke / import a SideStore export / export as p12. */
public class CertsFragment extends BaseFragment {
    private static final int PICK_P12 = 2001;

    private TextView listOut;
    private byte[] p12;
    private EditText passwordField;

    @Override
    protected void build() {
        title("证书");

        hint("登录同一个 Apple ID 后可以查看团队里的开发证书，吊销多余的，" +
                "或者导入 SideStore 导出的 p12，让两端用同一把签名密钥。");

        section("查看");
        passwordField = field("Apple ID 密码（证书会话每次都要重新登录）", true);
        listOut = result();
        button("列出团队证书", () -> run("cert-list",
                () -> {
                    long s = ensureSession();
                    return s == 0L ? "{\"code\":9,\"error\":\"未登录\"}" : Native.certList(s);
                }, listOut));

        section("吊销");
        EditText serial = field("证书序列号", false);
        TextView revokeOut = result();
        button("吊销该证书", () -> {
            String sn = serial.getText().toString().trim();
            if (sn.isEmpty()) {
                revokeOut.setText("先填序列号");
                return;
            }
            run("cert-revoke", () -> {
                long s = ensureSession();
                return s == 0L ? "{\"code\":9,\"error\":\"未登录\"}" : Native.certRevoke(s, sn);
            }, revokeOut);
        });

        section("导入 / 导出");
        button("选择 p12（SideStore 导出）", this::pickP12);
        EditText p12Password = field("p12 密码（导出时也用它）", true);
        TextView ioOut = result();

        button("导入 p12", () -> {
            if (p12 == null) {
                ioOut.setText("先选一个 p12");
                return;
            }
            run("cert-import", () -> {
                long s = ensureSession();
                return s == 0L ? "{\"code\":9,\"error\":\"未登录\"}"
                        : Native.certImport(s, p12, p12Password.getText().toString());
            }, ioOut);
        });

        button("导出签名证书为 p12", () -> {
            String sn = serial.getText().toString().trim();
            String outPath = new File(Core.workDir("export"), "sidedroid.p12").getAbsolutePath();
            run("cert-export", () -> {
                long s = ensureSession();
                return s == 0L ? "{\"code\":9,\"error\":\"未登录\"}"
                        : Native.certExport(s, sn, p12Password.getText().toString(), outPath);
            }, ioOut);
        });
    }

    /** Cert management needs its own session (si_cert_signin), separate from signing. */
    private long ensureSession() {
        long current = AppState.certSession();
        if (current != 0L) return current;
        String pwd = passwordField == null ? "" : passwordField.getText().toString();
        String env = Native.certSignin(
                Prefs.appleId(), pwd, Prefs.anisetteUrl(), Prefs.machineName(),
                Core.storageDir(), Prefs.teamId());
        try {
            org.json.JSONObject obj = new org.json.JSONObject(env);
            if (obj.optInt("code", 0) == 0) {
                long handle = obj.optLong("handle", 0);
                AppState.setCertSession(handle);
                return handle;
            }
        } catch (Exception ignored) {
        }
        return 0L;
    }

    private void pickP12() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, PICK_P12);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_P12 || resultCode != Activity.RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null) return;
        try {
            File target = new File(Core.workDir("p12"), "cert.p12");
            try (InputStream in = requireContext().getContentResolver().openInputStream(uri);
                 FileOutputStream out = new FileOutputStream(target)) {
                if (in == null) throw new IOException("无法读取");
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            try (InputStream in = new java.io.FileInputStream(target)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            }
            p12 = bos.toByteArray();
            listOut.setText("已载入 p12：" + p12.length + " 字节");
        } catch (Exception e) {
            listOut.setText("读取失败：" + e.getMessage());
        }
    }
}
