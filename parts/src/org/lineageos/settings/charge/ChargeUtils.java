/*
 * Copyright (C) 2025-2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.charge;

import android.content.Context;

/**
 * Compatibility wrapper delegating to the unified Kotlin [ChargeController].
 */
public class ChargeUtils {

    public static final String BYPASS_CHARGE_NODE = ChargeController.NODE_INPUT_SUSPEND;
    public static final int BYPASS_DISABLED = 0;
    public static final int BYPASS_ENABLED = 1;

    private final Context context;

    public ChargeUtils(Context context) {
        this.context = context.getApplicationContext();
    }

    public boolean isBypassChargeEnabled() {
        return ChargeController.isNodeBypassEnabled();
    }

    public void enableBypassCharge(boolean enable) {
        ChargeController.setBypassEnabled(context, enable);
    }

    public boolean isBypassChargeSupported() {
        return ChargeController.isBypassSupported();
    }

    public SafetyCheckResult performSafetyChecks() {
        ChargeController.SafetyStatus status = ChargeController.checkBypassSafety(context);
        return new SafetyCheckResult(status.getSafe(), status.getReason());
    }

    public static class SafetyCheckResult {
        private final boolean safe;
        private final String reason;

        public SafetyCheckResult(boolean safe, String reason) {
            this.safe = safe;
            this.reason = reason;
        }

        public boolean isSafe() {
            return safe;
        }

        public String getReason() {
            return reason;
        }
    }
}
