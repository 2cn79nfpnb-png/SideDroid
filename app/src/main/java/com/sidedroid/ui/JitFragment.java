package com.sidedroid.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.sidedroid.R;
import com.sidedroid.core.Core;
import com.sidedroid.core.DeviceDiscovery;
import com.sidedroid.core.Native;
import com.sidedroid.core.Prefs;

/**
 * JIT: attach the device's remote debug proxy to a pid.
 *
 * The debug session has to stay connected — detaching takes CS_DEBUGGED away
 * and the app loses JIT again.
 */
public class JitFragment extends Fragment {

    private EditText ipField;
    private EditText portField;
    private EditText pidField;
    private TextView status;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_jit, container, false);
        ipField = root.findViewById(R.id.jitIp);
        portField = root.findViewById(R.id.jitPort);
        pidField = root.findViewById(R.id.jitPid);
        status = root.findViewById(R.id.jitStatus);

        ipField.setText(Prefs.deviceIp());
        portField.setText(String.valueOf(Prefs.pairingPort()));
        status.setText(pairingHint());

        root.findViewById(R.id.jitDiscoverButton).setOnClickListener(v -> search());
        root.findViewById(R.id.jitAttachButton).setOnClickListener(v -> attach());
        root.findViewById(R.id.jitDetachButton).setOnClickListener(v -> {
            Native.jitDetach();
            status.setText("已断开；要再开一次 JIT 就重新附加。");
        });
        return root;
    }

    private String pairingHint() {
        String path = Prefs.pairingFile();
        if (path.isEmpty()) return "还没有配对文件（工具 → 配对 里导入 RPPairing 文件）";
        return "配对文件：" + path;
    }

    private void search() {
        final List<DeviceDiscovery.Device> found = new ArrayList<>();
        status.setText("在 Wi-Fi 中搜索中（最多 6 秒）…");
        DeviceDiscovery.start(requireContext(), new DeviceDiscovery.Callback() {
            @Override
            public void onDevice(DeviceDiscovery.Device device) {
                found.add(device);
            }

            @Override
            public void onNote(String note) {
                if (found.isEmpty()) {
                    status.setText("没搜到：" + note + "（iPhone 需解锁、开发者模式、同一 Wi-Fi）");
                    return;
                }
                List<String> labels = new ArrayList<>();
                for (DeviceDiscovery.Device d : found) labels.add(d.label());
                new AlertDialog.Builder(requireContext())
                        .setTitle("找到 " + found.size() + " 个设备")
                        .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                            DeviceDiscovery.Device d = found.get(which);
                            ipField.setText(d.ip);
                            if (d.port != 0) portField.setText(String.valueOf(d.port));
                            Prefs.setDeviceIp(d.ip);
                            if (d.port != 0) Prefs.setPairingPort(d.port);
                            status.setText("选中 " + d.name + " · " + d.ip + ":" + d.port
                                    + " · " + d.type + "，填 PID 再附加");
                        })
                        .show();
            }
        });
    }

    @Override
    public void onDestroyView() {
        DeviceDiscovery.stop();
        super.onDestroyView();
    }

    private void attach() {
        String ip = ipField.getText().toString().trim();
        int port = parseInt(portField.getText().toString());
        int pid = parseInt(pidField.getText().toString());
        if (ip.isEmpty() || pid == 0) {
            status.setText("IP 和 PID 都得填。");
            return;
        }
        Prefs.setDeviceIp(ip);
        Prefs.setPairingPort(port);
        status.setText("连接隧道并发送 vAttach…");
        Core.run("jit", () -> Native.jitAttach(ip, port, Prefs.pairingFile(), pid), (ok, obj) ->
                status.setText(ok ? "JIT 已开启（保持这个页面/应用存活）"
                        : "失败：" + obj.optString("error", "code " + obj.optInt("code", -1))));
    }

    private static int parseInt(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (Exception e) {
            return 0;
        }
    }
}
