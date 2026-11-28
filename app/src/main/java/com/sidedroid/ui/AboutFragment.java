package com.sidedroid.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.sidedroid.R;

/** About tab: the 0.0.0 meaning and the upstream licence, in one place. */
public class AboutFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_about, container, false);
        root.findViewById(R.id.licenseMore).setOnClickListener(v ->
                SectionActivity.open(requireContext(), SectionActivity.SECTION_LICENSE));
        return root;
    }
}
