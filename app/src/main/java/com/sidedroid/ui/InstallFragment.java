package com.sidedroid.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.sidedroid.R;
import com.sidedroid.core.AnisetteServers;
import com.sidedroid.core.AppState;
import com.sidedroid.core.Core;
import com.sidedroid.core.DeviceDiscovery;
import com.sidedroid.core.InstalledApps;
import com.sidedroid.core.LogStore;
import com.sidedroid.core.Native;
import com.sidedroid.core.Prefs;
import com.sidedroid.core.SignIn;
import com.sidedroid.core.Tickets;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** The Install tab: account, anisette server, IPA, and the run's output. */
public class InstallFragment extends Fragment {
    private static final int PICK_IPA = 1001;
    private static final String KEY_IPA_PATH = "ipa_path";

    private TextView accountStatus;
    private TextView ticketStatus;
    private TextView serverStatus;
    private Spinner serverSpinner;
    private TextView ipaStatus;
    private TextView installResult;
    private TextView logPreview;
    private EditText udidField;
    private EditText memoryField;
    private Spinner transportSpinner;
    private EditText ipField;
    private EditText portField;
    private TextView pairingStatus;
    private TextView transportStatus;

    private String usbUdid = "";
    private int usbDeviceId = -1;

    private File ipaFile;
    private String ipaPathForRecord;
    private String bundleForRecord;
    private final Runnable logListener = this::refreshLog;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_install, container, false);

        accountStatus = root.findViewById(R.id.accountStatus);
        ticketStatus = root.findViewById(R.id.ticketStatus);
        serverStatus = root.findViewById(R.id.serverStatus);
        serverSpinner = root.findViewById(R.id.serverSpinner);
        ipaStatus = root.findViewById(R.id.ipaStatus);
        installResult = root.findViewById(R.id.installResult);
        logPreview = root.findViewById(R.id.logPreview);
        udidField = root.findViewById(R.id.udidField);
        memoryField = root.findViewById(R.id.memoryField);
        transportSpinner = root.findViewById(R.id.transportSpinner);
        ipField = root.findViewById(R.id.ipField);
        portField = root.findViewById(R.id.portField);
        pairingStatus = root.findViewById(R.id.pairingStatus);
        transportStatus = root.findViewById(R.id.transportStatus);

        root.findViewById(R.id.signInButton).setOnClickListener(v -> promptSignIn());
        root.findViewById(R.id.forgetTicketButton).setOnClickListener(v -> {
            Tickets.forget(Prefs.appleId());
            AppState.reset();
            refresh();
            installResult.setText("本地票据已清除");
        });
        root.findViewById(R.id.pickIpaButton).setOnClickListener(v -> pickIpa());
        root.findViewById(R.id.signButton).setOnClickListener(v -> signThenInstall());
        root.findViewById(R.id.signOnlyButton).setOnClickListener(v -> signOnly());
        root.findViewById(R.id.openLogButton).setOnClickListener(v ->
                SectionActivity.open(requireContext(), SectionActivity.SECTION_LOG));

        setupServerSpinner();
        setupTransport(root);
        refresh();
        LogStore.addListener(logListener);
        refreshLog();

        if (savedInstanceState != null) {
            String path = savedInstanceState.getString(KEY_IPA_PATH);
            if (path != null) {
                File f = new File(path);
                if (f.exists()) {
                    ipaFile = f;
                    ipaStatus.setText(f.getName() + " · " + (f.length() / 1024 / 1024) + " MB");
                }
            }
        }

        return root;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (ipaFile != null) {
            outState.putString(KEY_IPA_PATH, ipaFile.getAbsolutePath());
        }
    }

    @Override
    public void onDestroyView() {
        DeviceDiscovery.stop();
        LogStore.removeListener(logListener);
        super.onDestroyView();
    }

    // ---------------- status ----------------

    private void refresh() {
        String id = Prefs.appleId();
        if (id.isEmpty()) {
            accountStatus.setText("未登录");
        } else {
            String team = Prefs.teamId();
            accountStatus.setText("已登录 · " + id + (team.isEmpty() ? "" : "\n团队 " + team));
        }
        ticketStatus.setText(Tickets.describe(id));
        String mode = Prefs.anisetteMode();
        serverStatus.setText(("auto".equals(mode) || mode.isEmpty())
                ? "自动 · 当前使用 " + AnisetteServers.labelOf(Prefs.anisetteUrl())
                : "手动固定 · " + AnisetteServers.labelOf(mode));
    }

    private void setupTransport(View root) {
        List<String> modes = new ArrayList<>();
        modes.add("Wi-Fi 直连（RSD 隧道）");
        modes.add("USB（本机 usbmuxd :27015）");
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, modes);
        transportSpinner.setAdapter(adapter);
        transportSpinner.setSelection("usb".equals(Prefs.transportMode()) ? 1 : 0, false);
        transportSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Prefs.setTransportMode(position == 0 ? "wifi" : "usb");
                refreshTransport();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        ipField.setText(Prefs.deviceIp());
        portField.setText(String.valueOf(Prefs.pairingPort()));
        root.findViewById(R.id.probeButton).setOnClickListener(v -> probe());
        root.findViewById(R.id.discoverButton).setOnClickListener(v -> searchWifi(root));
        refreshTransport();
    }

    private void searchWifi(View root) {
        final List<DeviceDiscovery.Device> found = new ArrayList<>();
        transportStatus.setText("在 Wi-Fi 中搜索中（最多 6 秒）…");
        DeviceDiscovery.start(requireContext(), new DeviceDiscovery.Callback() {
            @Override
            public void onDevice(DeviceDiscovery.Device device) {
                found.add(device);
            }

            @Override
            public void onNote(String note) {
                if (found.isEmpty()) {
                    transportStatus.setText("没搜到设备：" + note + "（iPhone 要和这台机器同一个 Wi-Fi，且开着开发者模式）");
                    return;
                }
                List<String> labels = new ArrayList<>();
                for (DeviceDiscovery.Device d : found) labels.add(d.label());
                new AlertDialog.Builder(requireContext())
                        .setTitle("找到 " + found.size() + " 个设备")
                        .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                            DeviceDiscovery.Device d = found.get(which);
                            Prefs.setDeviceIp(d.ip);
                            if (d.port != 0) Prefs.setPairingPort(d.port);
                            ipField.setText(d.ip);
                            portField.setText(String.valueOf(d.port));
                            transportStatus.setText("选中 " + d.name + " · " + d.ip + ":" + d.port
                                    + " · " + d.type);
                        })
                        .show();
            }
        });
    }

    private void probe() {
        String ip = ipField.getText().toString().trim();
        if (ip.isEmpty()) {
            transportStatus.setText("先填 iPhone 的 IP");
            return;
        }
        Prefs.setDeviceIp(ip);
        if ("usb".equals(Prefs.transportMode())) {
            transportStatus.setText("查找 usbmuxd…");
            Core.run("usb", () -> Native.usbDevices(), (ok, obj) -> {
                org.json.JSONArray devices = obj.optJSONArray("devices");
                if (!ok || devices == null || devices.length() == 0) {
                    transportStatus.setText("没有设备：" + obj.optString("error", "usbmuxd 没在跑？"));
                    return;
                }
                List<String> labels = new ArrayList<>();
                for (int i = 0; i < devices.length(); i++) {
                    org.json.JSONObject d = devices.optJSONObject(i);
                    labels.add(d.optString("udid") + "  (#" + d.optInt("id") + ")");
                }
                new AlertDialog.Builder(requireContext())
                        .setTitle("USB 设备")
                        .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                            org.json.JSONObject d = devices.optJSONObject(which);
                            usbUdid = d.optString("udid");
                            usbDeviceId = d.optInt("id");
                            transportStatus.setText("USB 选中 " + usbUdid);
                        })
                        .show();
            });
            return;
        }
        transportStatus.setText("扫描 RPPairing 端口…");
        Core.run("probe", () -> {
            JSONObject r = new JSONObject(Native.findPairingPort(ip, new int[0]));
            if (r.optInt("code", 1) == 0 && r.optInt("port", 0) != 0) {
                Prefs.setPairingPort(r.optInt("port"));
            }
            return r.toString();
        }, (ok, obj) -> {
            int found = obj.optInt("port", 0);
            transportStatus.setText(found == 0
                    ? "没找到监听端口：" + obj.optString("summary", "")
                    : "端口 " + found + " 可用");
            if (found != 0) portField.setText(String.valueOf(found));
        });
    }

    private static int parseInt(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private void refreshTransport() {
        String path = Prefs.pairingFile();
        if (path.isEmpty() || !new File(path).exists()) {
            pairingStatus.setText("还没有 RPPairing 文件（工具 → 配对 里导入）");
        } else {
            pairingStatus.setText("配对文件：" + new File(path).getName());
        }
        if ("usb".equals(Prefs.transportMode())) {
            transportStatus.setText(usbUdid.isEmpty() ? "USB：先点下面的按钮列出设备"
                    : "USB：" + usbUdid);
        } else {
            transportStatus.setText("Wi-Fi：" + Prefs.deviceIp() + " · 端口 " + Prefs.pairingPort());
        }
    }

    private void setupServerSpinner() {
        List<String> labels = new ArrayList<>();
        labels.add("自动（记住上次成功的服务器，推荐）");
        final List<String> addresses = new ArrayList<>();
        addresses.add("");
        for (AnisetteServers.Server s : AnisetteServers.all()) {
            labels.add(s.name + "  ·  " + s.address);
            addresses.add(s.address);
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, labels);
        serverSpinner.setAdapter(adapter);
        serverSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Prefs.setAnisetteMode(position == 0 ? "auto" : addresses.get(position));
                refresh();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        String mode = Prefs.anisetteMode();
        int selected = 0;
        if (!"auto".equals(mode) && !mode.isEmpty()) {
            for (int i = 0; i < addresses.size(); i++) {
                if (AnisetteServers.normalized(addresses.get(i))
                        .equals(AnisetteServers.normalized(mode))) {
                    selected = i;
                }
            }
        }
        serverSpinner.setSelection(selected, false);
    }

    private void refreshLog() {
        if (logPreview == null) return;
        String text = LogStore.text();
        String[] lines = text.split("\n");
        StringBuilder sb = new StringBuilder();
        int start = Math.max(0, lines.length - 6);
        for (int i = start; i < lines.length; i++) sb.append(lines[i]).append('\n');
        logPreview.setText(sb.toString().trim());
    }

    // ---------------- sign in ----------------

    private void promptSignIn() {
        EditText email = new EditText(requireContext());
        email.setHint("Apple ID");
        email.setText(Prefs.appleId());
        EditText password = new EditText(requireContext());
        password.setHint(Tickets.has(Prefs.appleId()) ? "已有票据，可留空" : "密码");
        password.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);

        android.widget.LinearLayout box = new android.widget.LinearLayout(requireContext());
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding(48, 16, 48, 0);
        box.addView(email);
        box.addView(password);

        new AlertDialog.Builder(requireContext())
                .setTitle("登录 Apple ID")
                .setView(box)
                .setPositiveButton("登录", (d, w) -> signIn(
                        email.getText().toString().trim(), password.getText().toString()))
                .setNegativeButton("取消", null)
                .show();
    }

    private void signIn(String email, String password) {
        Prefs.setAppleId(email);
        accountStatus.setText("登录中…");
        installResult.setText("");
        Core.run("signin", () -> {
            String raw = SignIn.run(email, password, Prefs.teamId(),
                    msg -> LogStore.append("[signin] " + msg));
            JSONObject env = new JSONObject(raw);
            if (env.optInt("code", 0) == 0) {
                long handle = env.optLong("handle", 0L);
                if (handle != 0L) AppState.setSignSession(handle);
                if (env.has("server")) Prefs.setAnisettePick(env.optString("server"));
            }
            return raw;
        }, (ok, obj) -> {
            if (obj == null) {
                installResult.setText("登录失败");
            } else if (ok) {
                installResult.setText(obj.optString("ticket", Tickets.describe(email)));
            } else {
                installResult.setText("失败：" + obj.optString("error", "code " + obj.optInt("code", -1)));
            }
            refresh();
        });
    }

    /** Auto sign-in when a ticket is saved, so a re-sign never asks for a password. */
    private boolean ensureSession() {
        if (AppState.signSession() != 0L) return true;
        String id = Prefs.appleId();
        if (id.isEmpty()) {
            installResult.setText("先在账号卡片里登录一次");
            return false;
        }
        String raw = SignIn.run(id, "", Prefs.teamId(), null);
        try {
            JSONObject env = new JSONObject(raw);
            long handle = env.optLong("handle", 0L);
            if (handle != 0L) {
                AppState.setSignSession(handle);
                return true;
            }
            installResult.setText("需要重新登录：" + env.optString("error", ""));
        } catch (Exception e) {
            installResult.setText("登录返回异常");
        }
        return false;
    }

    // ---------------- IPA ----------------

    private void pickIpa() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, PICK_IPA);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_IPA || resultCode != Activity.RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null) return;
        try {
            File target = new File(Core.storeDir("ipa"), "picked.ipa");
            try (InputStream in = requireContext().getContentResolver().openInputStream(uri);
                 FileOutputStream out = new FileOutputStream(target)) {
                if (in == null) throw new IOException("无法读取");
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            ipaFile = target;
            ipaStatus.setText(target.getName() + " · " + (target.length() / 1024 / 1024) + " MB");
        } catch (Exception e) {
            ipaStatus.setText("读取失败：" + e.getMessage());
        }
    }

    private int memoryLimit() {
        try {
            return Integer.parseInt(memoryField.getText().toString().trim());
        } catch (Exception e) {
            return 2;
        }
    }

    private void signOnly() {
        if (ipaFile == null) {
            installResult.setText("先选一个 IPA");
            return;
        }
        installResult.setText("签名中…");
        Core.run("sign", () -> {
            if (!ensureSession()) return "{\"code\":7,\"error\":\"没有签名会话\"}";
            return Native.signIpa(AppState.signSession(), ipaFile.getAbsolutePath(),
                    udidField.getText().toString().trim(), "SideDroid", Prefs.pairingFile(),
                    memoryLimit(), true);
        }, (ok, obj) -> installResult.setText(ok ? "签名完成：" + obj.optString("summary", "")
                : "失败：" + obj.optString("error", "code " + obj.optInt("code", -1))));
    }

    private void signThenInstall() {
        if (ipaFile == null) {
            installResult.setText("先选一个 IPA");
            return;
        }
        installResult.setText("签名中…");
        Core.run("sign+install", () -> {
            if (!ensureSession()) return "{\"code\":7,\"error\":\"没有签名会话\"}";
            String signed = Native.signIpa(AppState.signSession(), ipaFile.getAbsolutePath(),
                    udidField.getText().toString().trim(), "SideDroid", Prefs.pairingFile(),
                    memoryLimit(), true);
            JSONObject env;
            try {
                env = new JSONObject(signed);
            } catch (Exception e) {
                return signed;
            }
            if (env.optInt("code", 0) != 0) return signed;
            String appPath = env.optString("summary", "").replace("signed:", "").trim();
            if (appPath.isEmpty()) return signed;
            Prefs.setDeviceIp(ipField.getText().toString().trim());
            Prefs.setPairingPort(parseInt(portField.getText().toString()));
            String bundle = new File(appPath).getName().replace(".app", "");
            ipaPathForRecord = ipaFile.getAbsolutePath();
            bundleForRecord = bundle;
            if ("usb".equals(Prefs.transportMode())) {
                if (usbUdid.isEmpty()) {
                    return "{\"code\":7,\"error\":\"USB 模式还没选设备\"}";
                }
                return Native.installUsb(usbUdid, usbDeviceId, appPath, bundle);
            }
            return Native.installIpa(AppState.signSession(), Prefs.deviceIp(),
                    Prefs.pairingPort(), Prefs.pairingFile(), appPath, bundle);
        }, (ok, obj) -> {
            if (ok && bundleForRecord != null && ipaPathForRecord != null) {
                InstalledApps.record(bundleForRecord, bundleForRecord, ipaPathForRecord, 0);
            }
            installResult.setText(ok
                    ? "已安装 " + obj.optString("summary", "")
                    : "装不上：" + obj.optString("error", ""));
        });
    }

}
