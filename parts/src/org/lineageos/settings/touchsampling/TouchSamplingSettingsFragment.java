/*
 * Copyright (C) 2018-2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touchsampling;

import android.os.Bundle;
import android.view.MenuItem;

import androidx.preference.Preference;
import androidx.preference.Preference.OnPreferenceChangeListener;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.widget.SettingsBasePreferenceFragment;

import org.lineageos.settings.R;
import org.lineageos.settings.touch.TouchControlCoordinator;
import org.lineageos.settings.touch.TouchPrefs;
import org.lineageos.settings.touch.TouchSamplingUtils;

public class TouchSamplingSettingsFragment extends SettingsBasePreferenceFragment implements
        OnPreferenceChangeListener {

    private static final String HTSR_ENABLE_KEY = "htsr_enable";
    public static final String SHAREDHTSR = "SHAREDHTSR";

    private SwitchPreferenceCompat mHTSRPreference;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.htsr_settings);
        if (getActivity() != null && getActivity().getActionBar() != null) {
            getActivity().getActionBar().setDisplayHomeAsUpEnabled(true);
        }
        mHTSRPreference = findPreference(HTSR_ENABLE_KEY);
        if (mHTSRPreference == null) return;

        if (TouchSamplingUtils.isSupported()) {
            mHTSRPreference.setEnabled(true);
            mHTSRPreference.setChecked(TouchPrefs.isHtsrGlobalEnabled(requireContext()));
            mHTSRPreference.setOnPreferenceChangeListener(this);
        } else {
            mHTSRPreference.setChecked(false);
            mHTSRPreference.setSummary(R.string.htsr_enable_summary_not_supported);
            mHTSRPreference.setEnabled(false);
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (HTSR_ENABLE_KEY.equals(preference.getKey())) {
            final boolean enable = (Boolean) newValue;
            TouchPrefs.setHtsrGlobalEnabled(requireContext(), enable);
            TouchControlCoordinator.syncService(requireContext());
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home && getActivity() != null) {
            getActivity().onBackPressed();
            return true;
        }
        return false;
    }
}
