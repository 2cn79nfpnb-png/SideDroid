package com.sidedroid.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.sidedroid.R;
import com.sidedroid.core.LogStore;

/** Live mirror of the Rust core's tracing output, same as SideInstaller's console. */
public class LogFragment extends Fragment {
    private TextView logText;
    private ScrollView scroller;
    private final Runnable listener = this::refresh;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF121212);

        LinearLayout bar = new LinearLayout(requireContext());
        Button clear = new Button(requireContext());
        clear.setText(R.string.clear_log);
        clear.setAllCaps(false);
        clear.setOnClickListener(v -> LogStore.clear());
        bar.addView(clear);
        root.addView(bar);

        HorizontalScrollView h = new HorizontalScrollView(requireContext());
        scroller = new ScrollView(requireContext());
        logText = new TextView(requireContext());
        logText.setTypeface(android.graphics.Typeface.MONOSPACE);
        logText.setTextSize(11f);
        logText.setTextColor(0xFFF2F2F2);
        logText.setTextIsSelectable(true);
        scroller.addView(logText);
        h.addView(scroller);
        root.addView(h, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LogStore.addListener(listener);
        refresh();
        return root;
    }

    @Override
    public void onDestroyView() {
        LogStore.removeListener(listener);
        super.onDestroyView();
    }

    private void refresh() {
        if (logText == null) return;
        logText.setText(LogStore.text());
        scroller.post(() -> scroller.fullScroll(View.FOCUS_DOWN));
    }
}
