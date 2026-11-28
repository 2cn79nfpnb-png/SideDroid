package com.sidedroid.ui;

import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.sidedroid.R;
import com.sidedroid.core.Core;
import com.sidedroid.core.LogStore;

import org.json.JSONObject;

/**
 * Shared scaffolding for the section screens. Keeps every screen to plain, readable
 * code: title, hint, field, button, one line of result — the same "test harness + real
 * pipeline" shape SideInstaller's UI has.
 */
public abstract class BaseFragment extends Fragment {
    protected LinearLayout content;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_section, container, false);
        content = root.findViewById(R.id.content);
        build();
        return root;
    }

    protected abstract void build();

    protected TextView title(String text) {
        TextView tv = new TextView(requireContext());
        tv.setText(text);
        tv.setTextSize(22f);
        tv.setTextColor(0xFFF2F2F2);
        content.addView(tv);
        return tv;
    }

    protected TextView section(String text) {
        TextView tv = new TextView(requireContext());
        tv.setText(text);
        tv.setTextAppearance(requireContext(), R.style.SectionTitle);
        content.addView(tv);
        return tv;
    }

    protected TextView hint(String text) {
        TextView tv = new TextView(requireContext());
        tv.setText(text);
        tv.setTextAppearance(requireContext(), R.style.Hint);
        content.addView(tv);
        return tv;
    }

    protected TextView result() {
        TextView tv = new TextView(requireContext());
        tv.setTextColor(0xFF9E9E9E);
        tv.setTextSize(13f);
        tv.setPadding(0, dp(10), 0, dp(4));
        content.addView(tv);
        return tv;
    }

    protected EditText field(String valueHint, boolean password) {
        EditText et = new EditText(requireContext());
        et.setHint(valueHint);
        et.setTextColor(0xFFFFFFFF);
        et.setHintTextColor(0xFF7A7A7A);
        et.setInputType(password
                ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT);
        content.addView(et);
        return et;
    }

    protected TextView button(String label, Runnable action) {
        com.google.android.material.button.MaterialButton b =
                new com.google.android.material.button.MaterialButton(requireContext());
        b.setText(label);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        content.addView(b);
        return b;
    }

    protected void run(String label, Core.Task task, TextView out) {
        if (out != null) out.setText("处理中…");
        Core.run(label, task, (ok, obj) -> {
            if (out != null) out.setText(ok ? describe(obj) : "失败：" + errorOf(obj));
        });
    }

    protected static String describe(JSONObject obj) {
        if (obj == null) return "完成";
        String summary = obj.optString("summary", "");
        if (!summary.isEmpty()) return summary;
        String json = obj.optString("json", "");
        return json.isEmpty() ? "完成" : json;
    }

    protected static String errorOf(JSONObject obj) {
        if (obj == null) return "未知错误";
        String err = obj.optString("error", "");
        return err.isEmpty() ? "code " + obj.optInt("code", -1) : err;
    }

    protected int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    protected void clearLogs() {
        LogStore.clear();
    }
}
