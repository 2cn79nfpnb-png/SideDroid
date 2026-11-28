package com.sidedroid.ui;

import android.widget.EditText;
import android.widget.TextView;

import com.sidedroid.core.AppState;
import com.sidedroid.core.Native;

/** Enable developer-portal capabilities on an App ID, the way SideInstaller's toggle does. */
public class EntitlementsFragment extends BaseFragment {

    @Override
    protected void build() {
        title("权限");

        hint("这里改的是 App ID 上的能力开关。改完必须重新签名并安装一次，新的描述文件才会带上它。" +
                "有些能力需要 Apple 后台授权，签名工具只能改允许改的那部分。");

        section("App ID 列表");
        TextView listOut = result();
        button("列出团队的 App ID", () -> run("appid-list",
                () -> Native.appIdList(AppState.certSession()), listOut));

        section("开启能力");
        EditText appIdId = field("App ID 的内部 id（不是 bundle id）", false);
        EditText caps = field("能力 id，逗号分隔，例如 push,healthkit", false);
        TextView enableOut = result();

        button("开启", () -> {
            String id = appIdId.getText().toString().trim();
            if (id.isEmpty()) {
                enableOut.setText("先填 App ID 的内部 id");
                return;
            }
            run("appid-enable", () -> Native.appIdEnable(
                    AppState.certSession(), id, caps.getText().toString().trim()), enableOut);
        });
    }
}
