package com.sidedroid.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.sidedroid.R;
import com.sidedroid.core.Core;
import com.sidedroid.core.Downloader;
import com.sidedroid.core.IpaSource;
import com.sidedroid.core.Installer;
import com.sidedroid.core.LogStore;
import com.sidedroid.core.Prefs;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Built-in store: a bundled catalogue of 61 open-source IPAs, one tap to sign + install. */
public class StoreFragment extends Fragment {

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<IpaSource.App> shown = new ArrayList<>();
    private final java.util.HashMap<Integer, Bitmap> iconCache = new java.util.HashMap<>();

    private EditText search;
    private TextView status;
    private TextView hint;
    private StoreAdapter adapter;
    private String query = "";
    private boolean busy = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_store, container, false);
        search = root.findViewById(R.id.storeSearch);
        status = root.findViewById(R.id.storeStatus);
        hint = root.findViewById(R.id.storeHint);

        RecyclerView list = root.findViewById(R.id.storeList);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new StoreAdapter();
        list.setAdapter(adapter);

        hint.setText("清单已打包在应用里（" + IpaSource.all().size()
                + " 个开源 IPA），点一个就下载、签名、装上 iPhone。");

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                query = s.toString().trim().toLowerCase(Locale.ROOT);
                refill();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        refill();
        return root;
    }

    private void refill() {
        shown.clear();
        for (IpaSource.App a : IpaSource.all()) {
            if (query.isEmpty()) {
                shown.add(a);
                continue;
            }
            String hay = (a.name + " " + a.developer + " " + a.bundleId + " " + a.subtitle)
                    .toLowerCase(Locale.ROOT);
            if (hay.contains(query)) shown.add(a);
        }
        adapter.notifyDataSetChanged();
        if (shown.isEmpty() && !query.isEmpty()) status.setText("没有匹配「" + query + "」的应用");
    }

    private void setStatus(String text) {
        main.post(() -> {
            if (isAdded() && status != null) status.setText(text);
        });
    }

    // ---------------- actions ----------------

    private void showDetail(IpaSource.App app) {
        String msg = app.subtitle + "\n\n"
                + "开发者：" + app.developer + "\n"
                + "Bundle ID：" + app.bundleId + "\n"
                + "版本：" + app.version + (app.minOs.isEmpty() ? "" : " · 最低 iOS " + app.minOs) + "\n"
                + "体积：" + app.sizeLabel() + "\n"
                + "来源：" + app.downloadUrl;

        new AlertDialog.Builder(requireContext())
                .setTitle(app.name)
                .setMessage(msg)
                .setPositiveButton("下载并安装", (d, w) -> install(app))
                .setNeutralButton("复制链接", (d, w) -> copy(app.downloadUrl))
                .setNegativeButton("关闭", null)
                .show();
    }

    private void copy(String text) {
        ClipboardManager cm = (ClipboardManager) requireContext()
                .getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("side", text));
        setStatus("已复制");
    }

    private void install(IpaSource.App app) {
        if (busy) {
            setStatus("上一个还没装完，等它跑完");
            return;
        }
        if (Prefs.appleId().isEmpty()) {
            setStatus("先到「安装」页登录 Apple ID");
            return;
        }
        busy = true;
        final File target = Downloader.target(app.fileName, app.number);
        setStatus(app.name + " · 准备下载 " + app.sizeLabel());

        Core.run("store", () -> {
            File ipa = Downloader.download(app.downloadUrl, target, (percent, done, total) -> {
                if (percent < 0) {
                    setStatus(app.name + " · 已下载 " + (done / 1048576) + " MB");
                } else if (percent < 100) {
                    setStatus(app.name + " · 下载 " + percent + "%");
                } else {
                    setStatus(app.name + " · 下载完成，开始签名");
                }
            }, app.size);
            LogStore.append("[store] downloaded " + ipa.getAbsolutePath());
            return Installer.run(ipa, app.bundleId, app.name, app.number, msg -> setStatus(app.name + " · " + msg));
        }, (ok, obj) -> {
            busy = false;
            String result = obj == null ? "没有返回" : Installer.describe(obj.toString());
            setStatus(app.name + " · " + result);
        });
    }

    // ---------------- adapter ----------------

    private class StoreAdapter extends RecyclerView.Adapter<StoreHolder> {
        @NonNull
        @Override
        public StoreHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new StoreHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_store, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull StoreHolder h, int position) {
            IpaSource.App app = shown.get(position);
            h.name.setText(app.name);
            h.meta.setText(app.developer + " · " + app.bundleId);
            h.version.setText(app.version.isEmpty() ? "" : "v" + app.version);
            h.size.setText(app.sizeLabel());

            Bitmap bmp = iconCache.get(app.number);
            if (bmp == null) {
                bmp = IpaSource.icon(app);
                if (bmp == null) bmp = letterIcon(app.name);
                iconCache.put(app.number, bmp);
            }
            h.icon.setImageBitmap(bmp);

            h.itemView.setOnClickListener(v -> showDetail(app));
            h.itemView.setOnLongClickListener(v -> {
                copy(app.downloadUrl);
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return shown.size();
        }
    }

    private static class StoreHolder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView name;
        final TextView meta;
        final TextView version;
        final TextView size;

        StoreHolder(View v) {
            super(v);
            icon = v.findViewById(R.id.appIcon);
            name = v.findViewById(R.id.appName);
            meta = v.findViewById(R.id.appMeta);
            version = v.findViewById(R.id.appVersion);
            size = v.findViewById(R.id.appSize);
        }
    }

    /** Five IPAs ship without a decodable icon; a coloured initial beats an empty square. */
    private Bitmap letterIcon(String name) {
        int size = 144;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(0xFF26262E);
        canvas.drawRoundRect(0, 0, size, size, 32, 32, bg);
        Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
        fg.setColor(0xFF57A9FF);
        fg.setTextSize(76);
        fg.setTextAlign(Paint.Align.CENTER);
        String letter = name == null || name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
        Rect bounds = new Rect();
        fg.getTextBounds(letter, 0, letter.length(), bounds);
        canvas.drawText(letter, size / 2f, size / 2f + bounds.height() / 2f, fg);
        return bmp;
    }
}
