package com.sidedroid.ui;

import android.widget.EditText;
import android.widget.TextView;

import com.sidedroid.core.Core;
import com.sidedroid.core.DeviceDiscovery;
import com.sidedroid.core.PairingFileStore;
import com.sidedroid.core.Native;
import com.sidedroid.core.Prefs;

/**
 * Pairing. On iOS SideInstaller runs the RPPairing host and dials itself through
 * LocalDevVPN. On Android there is no self-dial: this screen is the host side that
 * knocks on the iPhone's advertisement (port 49152+) once it is on the same Wi-Fi.
 */
public class PairFragment extends BaseFragment {

    @Override
    protected void build() {
        title("配对");

        hint("让 iPhone 和这台安卓设备连同一个 Wi-Fi，iPhone 打开开发者模式。" +
                "安卓端会扫描 RPPairing 的动态端口（49152–65535），" +
                "避开 lockdownd 的 62078。");

        section("设备");
        EditText ip = field("iPhone 的局域网 IP", false);
        ip.setText(Prefs.deviceIp());
        TextView probeOut = result();

        button("在 Wi-Fi 中搜索 iPhone", () -> {
            final java.util.List<DeviceDiscovery.Device> found = new java.util.ArrayList<>();
            probeOut.setText("搜索中（最多 6 秒）…");
            DeviceDiscovery.start(requireContext(), new DeviceDiscovery.Callback() {
                @Override
                public void onDevice(DeviceDiscovery.Device device) {
                    found.add(device);
                }

                @Override
                public void onNote(String note) {
                    if (found.isEmpty()) {
                        probeOut.setText("没搜到：" + note
                                + "（iPhone 需解锁、开发者模式、同一 Wi-Fi）");
                        return;
                    }
                    java.util.List<String> labels = new java.util.ArrayList<>();
                    for (DeviceDiscovery.Device d : found) labels.add(d.label());
                    new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                            .setTitle("找到 " + found.size() + " 个设备")
                            .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                                DeviceDiscovery.Device d = found.get(which);
                                ip.setText(d.ip);
                                Prefs.setDeviceIp(d.ip);
                                if (d.port != 0) Prefs.setPairingPort(d.port);
                                probeOut.setText("选中 " + d.name + " · " + d.ip + ":" + d.port
                                        + " · " + d.type);
                            })
                            .show();
                }
            });
        });

        button("扫描配对端口", () -> {
            Prefs.setDeviceIp(ip.getText().toString().trim());
            run("pairing-port", () -> {
                int[] tried = new int[0];
                String env = Native.findPairingPort(ip.getText().toString().trim(), tried);
                org.json.JSONObject obj = new org.json.JSONObject(env);
                int port = obj.optInt("port", 0);
                if (port != 0) Prefs.setPairingPort(port);
                return env;
            }, probeOut);
        });

        button("探测已知端口", () -> {
            int port = Prefs.pairingPort();
            if (port == 0) {
                probeOut.setText("先扫描一次，或者手动写一个端口");
                return;
            }
            run("pairing-probe", () -> Native.probePairingPort(
                    Prefs.deviceIp(), port), probeOut);
        });

        section("配对文件");
        hint("配对文件（plist）是后续隧道和安装的凭据。可以从 iLoader / SideStore 导出，" +
                "也可以在这里粘贴 base64 内容导入。");
        EditText b64 = field("粘贴 base64 配对文件", false);
        TextView fileOut = result();
        button("导入配对文件", () -> {
            String text = b64.getText().toString().trim();
            if (text.isEmpty()) {
                fileOut.setText("内容为空");
                return;
            }
            String path = PairingFileStore.saveBase64(text);
            if (path == null) {
                fileOut.setText("不是有效的 base64 / plist");
                return;
            }
            Prefs.setPairingFile(path);
            fileOut.setText("已保存到 " + path);
        });

        hint("配对成功后，设备 UDID 会被写进签名流程，注册到开发者团队，" +
                "否则免费团队会以 8220 “团队没有设备” 失败。");
    }

    @Override
    public void onDestroyView() {
        DeviceDiscovery.stop();
        super.onDestroyView();
    }
}
