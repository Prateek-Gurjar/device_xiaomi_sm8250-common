/*
 * SPDX-FileCopyrightText: 2018-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.display;

import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.preference.Preference;
import androidx.preference.Preference.OnPreferenceChangeListener;
import androidx.preference.PreferenceFragment;
import androidx.preference.PreferenceManager;
import androidx.preference.TwoStatePreference;

import org.lineageos.settings.R;
import org.lineageos.settings.hbm.HBMModeSwitch;
import org.lineageos.settings.utils.FileUtils;

public class DcDimmingSettingsFragment extends PreferenceFragment implements
        OnPreferenceChangeListener {

    private TwoStatePreference mDcDimmingPreference;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.dcdimming_settings, rootKey);
        mDcDimmingPreference = findPreference(DcDimmingTileService.DC_DIMMING_ENABLE_KEY);
        if (mDcDimmingPreference == null) {
            return;
        }
        if (FileUtils.fileExists(DcDimmingTileService.DC_DIMMING_NODE)) {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(getContext());
            mDcDimmingPreference.setEnabled(true);
            mDcDimmingPreference.setChecked(
                    prefs.getBoolean(DcDimmingTileService.DC_DIMMING_ENABLE_KEY, false));
            mDcDimmingPreference.setOnPreferenceChangeListener(this);
        } else {
            mDcDimmingPreference.setSummary(R.string.dc_dimming_enable_summary_not_supported);
            mDcDimmingPreference.setEnabled(false);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mDcDimmingPreference != null && getContext() != null) {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(getContext());
            mDcDimmingPreference.setChecked(
                    prefs.getBoolean(DcDimmingTileService.DC_DIMMING_ENABLE_KEY, false));
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (DcDimmingTileService.DC_DIMMING_ENABLE_KEY.equals(preference.getKey())) {
            boolean enabled = (Boolean) newValue;
            if (!FileUtils.isFileWritable(DcDimmingTileService.DC_DIMMING_NODE)) {
                return false;
            }
            if (enabled && getContext() != null) {
                HBMModeSwitch.setHbmEnabled(getContext(), false);
            }
            boolean ok = FileUtils.writeLine(
                    DcDimmingTileService.DC_DIMMING_NODE, enabled ? "1" : "0");
            if (ok && getContext() != null) {
                PreferenceManager.getDefaultSharedPreferences(getContext())
                        .edit()
                        .putBoolean(DcDimmingTileService.DC_DIMMING_ENABLE_KEY, enabled)
                        .apply();
            }
            return ok;
        }
        return false;
    }
}
