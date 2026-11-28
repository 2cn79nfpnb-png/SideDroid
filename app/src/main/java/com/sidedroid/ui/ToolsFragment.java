package com.sidedroid.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.sidedroid.R;

/** Tools tab: the same grid of big tiles the iOS app uses. */
public class ToolsFragment extends Fragment {

    private static final String[][] TILES = {
            {"PAIR", "配对", "端口扫描与配对文件"},
            {"CERT", "证书", "列出 / 吊销 / 导入 / 导出"},
            {"CAP", "权限", "App ID 能力开关"},
            {"RESIGN", "续签", "一键重签，数据不丢"},
            {"JIT", "JIT 调试", "附加 debug proxy 开 JIT"},
            {"LOG", "日志", "Rust core 的实时输出"},
            {"SET", "设置", "Anisette、机器名、存储"},
            {"INFO", "说明", "里程碑与许可"},
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_tools, container, false);
        RecyclerView grid = root.findViewById(R.id.toolsGrid);
        grid.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        grid.setAdapter(new TileAdapter());
        return root;
    }

    private class TileAdapter extends RecyclerView.Adapter<TileHolder> {
        @NonNull
        @Override
        public TileHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_tool, parent, false);
            return new TileHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull TileHolder holder, int position) {
            String[] tile = TILES[position];
            holder.kicker.setText(tile[0]);
            holder.title.setText(tile[1]);
            holder.subtitle.setText(tile[2]);
            holder.card.setOnClickListener(v -> {
                switch (tile[0]) {
                    case "PAIR": SectionActivity.open(requireContext(), SectionActivity.SECTION_PAIR); break;
                    case "CERT": SectionActivity.open(requireContext(), SectionActivity.SECTION_CERTS); break;
                    case "CAP": SectionActivity.open(requireContext(), SectionActivity.SECTION_ENTITLEMENTS); break;
                    case "RESIGN": SectionActivity.open(requireContext(), SectionActivity.SECTION_RESIGN); break;
                    case "JIT": SectionActivity.open(requireContext(), SectionActivity.SECTION_JIT); break;
                    case "LOG": SectionActivity.open(requireContext(), SectionActivity.SECTION_LOG); break;
                    case "SET": SectionActivity.open(requireContext(), SectionActivity.SECTION_SETTINGS); break;
                    default: SectionActivity.open(requireContext(), SectionActivity.SECTION_ABOUT); break;
                }
            });
        }

        @Override
        public int getItemCount() {
            return TILES.length;
        }
    }

    private static class TileHolder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final TextView kicker;
        final TextView title;
        final TextView subtitle;

        TileHolder(View v) {
            super(v);
            card = (MaterialCardView) v;
            kicker = v.findViewById(R.id.tileKicker);
            title = v.findViewById(R.id.tileTitle);
            subtitle = v.findViewById(R.id.tileSubtitle);
        }
    }
}
