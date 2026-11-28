package com.sidedroid.ui;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.sidedroid.R;
import com.sidedroid.core.Core;
import com.sidedroid.core.InstalledApps;
import com.sidedroid.core.Installer;
import com.sidedroid.core.Prefs;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Re-sign what we installed before, with the bundle id left untouched.
 *
 * iOS only keeps an app's container across an overwrite install when the bundle id and the
 * signing team do not change, so nothing here rewrites the id — it signs the cached IPA again
 * and installs over the existing app.
 */
public class ResignFragment extends Fragment {

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<InstalledApps.Record> rows = new ArrayList<>();

    private TextView status;
    private TextView hint;
    private Button resignAll;
    private Adapter adapter;
    private boolean busy = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_resign, container, false);
        status = root.findViewById(R.id.resignStatus);
        hint = root.findViewById(R.id.resignHint);
        resignAll = root.findViewById(R.id.resignAll);

        RecyclerView list = root.findViewById(R.id.resignList);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new Adapter();
        list.setAdapter(adapter);

        resignAll.setOnClickListener(v -> resignAll());
        refresh();
        return root;
    }

    private void refresh() {
        rows.clear();
        rows.addAll(InstalledApps.all());
        if (adapter != null) adapter.notifyDataSetChanged();
        if (rows.isEmpty()) {
            hint.setText("还没有记录。在「商店」或「安装」页装一次，这里就会出现，后面就能一键续签。");
            resignAll.setEnabled(false);
            resignAll.setAlpha(0.5f);
            return;
        }
        int soon = 0;
        for (InstalledApps.Record r : rows) if (r.daysLeft() <= 2) soon++;
        hint.setText("已记录 " + rows.size() + " 个应用"
                + (soon > 0 ? "，其中 " + soon + " 个两天内到期" : "")
                + "。续签 = 重签同一个 IPA 再覆盖安装，数据不动。");
        resignAll.setEnabled(true);
        resignAll.setAlpha(1f);
    }

    private void setStatus(String text) {
        main.post(() -> {
            if (isAdded() && status != null) status.setText(text);
        });
    }

    private void resignAll() {
        if (busy) return;
        if (Prefs.appleId().isEmpty()) {
            setStatus("先到「安装」页登录 Apple ID");
            return;
        }
        List<InstalledApps.Record> snapshot = new ArrayList<>(rows);
        new AlertDialog.Builder(requireContext())
                .setTitle("续签 " + snapshot.size() + " 个应用")
                .setMessage("会逐个重签并覆盖安装，Bundle ID 不变，应用数据保留。"
                        + "这个过程要跑一会儿，中途别退出。")
                .setPositiveButton("开始", (d, w) -> {
                    busy = true;
                    resign(0, snapshot, 0);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** Serial on purpose: Core's worker is single-threaded and each install overwrites one app. */
    private void resign(final int index, final List<InstalledApps.Record> queue, final int done) {
        if (index >= queue.size()) {
            busy = false;
            refresh();
            setStatus("续签完成：成功 " + done + " / " + queue.size());
            return;
        }
        final InstalledApps.Record record = queue.get(index);
        final File ipa = new File(record.ipaPath);
        setStatus("(" + (index + 1) + "/" + queue.size() + ") " + record.name + " · 签名中");
        Core.run("resign", () -> Installer.run(ipa, record.bundleId, record.name, record.number,
                msg -> setStatus("(" + (index + 1) + "/" + queue.size() + ") " + record.name + " · " + msg)
        ), (ok, obj) -> {
            String result = obj == null ? "没有返回" : Installer.describe(obj.toString());
            setStatus(record.name + " · " + result);
            resign(index + 1, queue, ok ? done + 1 : done);
        });
    }

    private class Adapter extends RecyclerView.Adapter<Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_resign, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            InstalledApps.Record r = rows.get(position);
            h.name.setText(r.name);
            h.meta.setText(r.bundleId);
            h.bundle.setText(shortPath(r.ipaPath));
            h.state.setText(r.daysLeft() > 0 ? "待续签" : "已过期");
            h.days.setText(r.daysLabel());
            h.itemView.setOnClickListener(v -> {
                if (busy) {
                    setStatus("正在批量续签，等它跑完");
                    return;
                }
                if (Prefs.appleId().isEmpty()) {
                    setStatus("先到「安装」页登录 Apple ID");
                    return;
                }
                busy = true;
                List<InstalledApps.Record> one = new ArrayList<>();
                one.add(r);
                resign(0, one, 0);
            });
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }
    }

    private String shortPath(String path) {
        if (path == null || path.isEmpty()) return "";
        File f = new File(path);
        long mb = Math.max(1, f.length() / 1048576);
        return f.getName() + " · " + mb + " MB";
    }

    private static class Holder extends RecyclerView.ViewHolder {
        final TextView name;
        final TextView meta;
        final TextView bundle;
        final TextView state;
        final TextView days;

        Holder(View v) {
            super(v);
            name = v.findViewById(R.id.appName);
            meta = v.findViewById(R.id.appMeta);
            bundle = v.findViewById(R.id.appBundle);
            state = v.findViewById(R.id.resignState);
            days = v.findViewById(R.id.resignDays);
        }
    }
}
