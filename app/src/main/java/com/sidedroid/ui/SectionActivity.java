package com.sidedroid.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;

import com.google.android.material.appbar.MaterialToolbar;
import com.sidedroid.R;

/** Hosts one tool section, pushed from the Tools grid or the Install screen. */
public class SectionActivity extends AppCompatActivity {
    public static final String SECTION_PAIR = "pair";
    public static final String SECTION_CERTS = "certs";
    public static final String SECTION_ENTITLEMENTS = "entitlements";
    public static final String SECTION_LOG = "log";
    public static final String SECTION_JIT = "jit";
    public static final String SECTION_SETTINGS = "settings";
    public static final String SECTION_ABOUT = "about";
    public static final String SECTION_LICENSE = "license";
    public static final String SECTION_RESIGN = "resign";

    private static final String EXTRA = "section";

    public static void open(Context context, String section) {
        Intent intent = new Intent(context, SectionActivity.class);
        intent.putExtra(EXTRA, section);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_section);

        String section = getIntent().getStringExtra(EXTRA);
        if (section == null) section = SECTION_ABOUT;

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        Fragment fragment;
        String title;
        switch (section) {
            case SECTION_PAIR:
                fragment = new PairFragment();
                title = "配对";
                break;
            case SECTION_CERTS:
                fragment = new CertsFragment();
                title = "证书";
                break;
            case SECTION_ENTITLEMENTS:
                fragment = new EntitlementsFragment();
                title = "权限";
                break;
            case SECTION_LOG:
                fragment = new LogFragment();
                title = "日志";
                break;
            case SECTION_JIT:
                fragment = new JitFragment();
                title = "JIT";
                break;
            case SECTION_SETTINGS:
                fragment = new SettingsFragment();
                title = "设置";
                break;
            case SECTION_RESIGN:
                fragment = new ResignFragment();
                title = "续签";
                break;
            case SECTION_LICENSE:
                fragment = DocFragment.create("PORTING.md", "移植说明");
                title = "移植说明";
                break;
            default:
                fragment = new AboutFragment();
                title = "关于";
                break;
        }
        toolbar.setTitle(title);
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.sectionContainer, fragment)
                .commitNow();
    }

    /** Plain text doc out of assets (PORTING.md ships inside the APK). */
    public static class DocFragment extends Fragment {
        private static final String ARG_ASSET = "asset";
        private static final String ARG_TITLE = "title";

        public static DocFragment create(String asset, String title) {
            DocFragment f = new DocFragment();
            Bundle args = new Bundle();
            args.putString(ARG_ASSET, asset);
            args.putString(ARG_TITLE, title);
            f.setArguments(args);
            return f;
        }

        @Nullable
        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                                 @Nullable Bundle savedInstanceState) {
            android.widget.ScrollView scroll = new android.widget.ScrollView(requireContext());
            android.widget.TextView text = new android.widget.TextView(requireContext());
            text.setPadding(20, 20, 20, 40);
            text.setTextSize(13f);
            text.setTextColor(0xFFD6D6DA);
            text.setTextIsSelectable(true);
            String asset = getArguments() == null ? "PORTING.md" : getArguments().getString(ARG_ASSET);
            try (java.io.InputStream in = requireContext().getAssets().open(asset)) {
                byte[] bytes = new byte[in.available()];
                //noinspection ResultOfMethodCallIgnored
                in.read(bytes);
                text.setText(new String(bytes, "UTF-8"));
            } catch (Exception e) {
                text.setText("读取失败：" + e);
            }
            scroll.addView(text);
            return scroll;
        }
    }
}
