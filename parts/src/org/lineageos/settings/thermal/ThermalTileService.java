/*
 * SPDX-FileCopyrightText: 2025-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.thermal;

import android.content.ComponentName;
import android.content.Context;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import org.lineageos.settings.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Quick Settings tile for cycling the global Xiaomi thermal profile.
 * Subtitle shows the active profile (and marks per-app overrides when active).
 */
public class ThermalTileService extends TileService {

    private ThermalUtils mThermalUtils;

    public static void requestUpdate(Context context) {
        try {
            requestListeningState(context, new ComponentName(context, ThermalTileService.class));
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        mThermalUtils = new ThermalUtils(this);
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (mThermalUtils == null) {
            mThermalUtils = new ThermalUtils(this);
        }
        List<Integer> cycle = buildQuickCycle();
        int current = mThermalUtils.getGlobalProfile();
        int idx = cycle.indexOf(current);
        int next = cycle.get((idx + 1) % cycle.size());
        mThermalUtils.setGlobalProfile(next);
        updateTile();
    }

    private List<Integer> buildQuickCycle() {
        int[] candidates = {
                ThermalUtils.STATE_DEFAULT,
                ThermalUtils.STATE_PERFORMANCE,
                ThermalUtils.STATE_GAMING,
                ThermalUtils.STATE_HEAVY_GAMING,
                ThermalUtils.STATE_BENCHMARK,
                ThermalUtils.STATE_COOL,
        };
        List<Integer> result = new ArrayList<>();
        for (int state : candidates) {
            if (ThermalUtils.isProfileAvailable(state)) {
                result.add(state);
            }
        }
        if (result.isEmpty()) {
            result.add(ThermalUtils.STATE_DEFAULT);
        }
        return result;
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        if (mThermalUtils == null) {
            mThermalUtils = new ThermalUtils(this);
        }
        int active = ThermalUtils.getActiveState();
        String name = getString(ThermalUtils.getProfileNameRes(active));
        tile.setLabel(getString(R.string.thermal_tile_title));
        tile.setSubtitle(ThermalUtils.isActivePerApp()
                ? getString(R.string.thermal_tile_per_app, name)
                : name);
        tile.setState(active == ThermalUtils.STATE_DEFAULT
                ? Tile.STATE_INACTIVE
                : Tile.STATE_ACTIVE);
        tile.updateTile();
    }
}
