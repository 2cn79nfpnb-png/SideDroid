package com.sidedroid.ui;

import android.app.AlertDialog;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;

import com.sidedroid.core.AnisetteServers;
import com.sidedroid.core.Core;
import com.sidedroid.core.Native;
import com.sidedroid.core.Prefs;

/** Anisette, machine name, verbose logging, storage paths, licence pointer. */
public class SettingsFragment extends BaseFragment {

    @Override
    protected void build() {
        title("设置");

        section("签名");
        TextView serverLine = hint("服务器：" + describeServer());
        button("选择签名服务器", () -> pickServer(serverLine));

        EditText machine = field("机器名", false);
        machine.setText(Prefs.machineName());
        TextView out = result();
        button("保存机器名", () -> {
            Prefs.setMachineName(machine.getText().toString().trim());
            out.setText("已保存");
        });

        hint("切换服务器会换掉 anisette 身份，已保存的票据随之作废，下一次登录要重新收验证码。" +
                "所以默认用「自动」：它记住上次成功的那一个。");

        section("日志");
        CheckBox verbose = new CheckBox(requireContext());
        verbose.setText("Verbose（把 idevice 的每条 plist / XPC 都打出来）");
        verbose.setTextColor(0xFFF2F2F2);
        verbose.setChecked(Prefs.verbose());
        verbose.setOnCheckedChangeListener((b, checked) -> {
            Prefs.setVerbose(checked);
            Native.logVerbose(checked);
        });
        content.addView(verbose);

        section("存储");
        hint("签名状态：" + Core.storageDir() + "\n工作目录："
                + Core.context().getCacheDir().getAbsolutePath());

        section("关于");
        hint("SideDroid 0.0.0 · 零号原型：签名链路已通，安装链路未接。" +
                "基于 FrizzleM/SideInstaller 的 rust-core 移植（非商业用途）。" +
                "上游许可证见 LICENSE.md，移植说明见 PORTING.md。");
    }

    private String describeServer() {
        String mode = Prefs.anisetteMode();
        if ("auto".equals(mode) || mode.isEmpty()) {
            return "自动 · 现在用 " + AnisetteServers.labelOf(Prefs.anisetteUrl());
        }
        return "手动 · " + AnisetteServers.labelOf(mode);
    }

    private void pickServer(TextView line) {
        java.util.List<AnisetteServers.Server> servers = AnisetteServers.all();
        String[] labels = new String[servers.size() + 1];
        labels[0] = "自动（推荐，记住上次成功的那一个）";
        for (int i = 0; i < servers.size(); i++) {
            labels[i + 1] = servers.get(i).name + "  ·  " + servers.get(i).address;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("签名服务器")
                .setItems(labels, (d, which) -> {
                    Prefs.setAnisetteMode(which == 0 ? "auto" : servers.get(which - 1).address);
                    line.setText("服务器：" + describeServer());
                })
                .show();
    }
}
