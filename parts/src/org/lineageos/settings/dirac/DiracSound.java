/*
 * SPDX-FileCopyrightText: 2018-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.dirac;

import android.media.audiofx.AudioEffect;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Wrapper around Xiaomi's MiSound/Dirac native AudioEffect (libmisoundfx.so).
 * Incorporates protocol fixes from PocoF3Releases/device_xiaomi_sm8250-common (a2e70f5):
 * - NUL-terminated ASCII C strings for strtof EQ gains
 * - Proper param 25 enable/disable ordering with rollback on failure
 * - Safe hasControl(), 10-band EQ, headset list, surround & ear compensation ABIs
 */
public class DiracSound extends AudioEffect {

    public static final int EQ_BAND_COUNT = 10;

    private static final int DIRACSOUND_PARAM_HEADSET_TYPE = 1;
    private static final int DIRACSOUND_PARAM_EQ_LEVEL = 2;
    private static final int DIRACSOUND_PARAM_MUSIC = 4;
    private static final int DIRACSOUND_PARAM_HIFI = 8;
    private static final int DIRACSOUND_PARAM_EAR_COMP_ENABLE = 9;
    private static final int DIRACSOUND_PARAM_EAR_COMP_PRESET = 14;
    private static final int DIRACSOUND_PARAM_SCENE = 15;
    private static final int DIRACSOUND_PARAM_HEADSET_LIST = 19;
    private static final int DIRACSOUND_PARAM_SURROUND = 20;
    private static final int DIRACSOUND_PARAM_ENABLE = 25;

    private static final UUID EFFECT_TYPE_DIRACSOUND =
            UUID.fromString("5b8e36a5-144a-4c38-b1d7-0002a5d5c51b");

    public DiracSound(int priority, int audioSession) {
        super(EFFECT_TYPE_NULL, EFFECT_TYPE_DIRACSOUND, priority, audioSession);
    }

    @Override
    public boolean hasControl() {
        try {
            return super.hasControl();
        } catch (IllegalStateException ignored) {
            return false;
        }
    }

    @Override
    public int setEnabled(boolean enabled) throws IllegalStateException {
        if (!enabled) {
            RuntimeException failure = null;
            try {
                checkStatus(super.setEnabled(false));
            } catch (RuntimeException e) {
                failure = e;
            }
            try {
                checkStatus(setParameter(DIRACSOUND_PARAM_ENABLE, 0));
            } catch (RuntimeException e) {
                if (failure == null) {
                    failure = e;
                } else if (failure != e) {
                    failure.addSuppressed(e);
                }
            }
            if (failure != null) throw failure;
            return SUCCESS;
        }

        checkStatus(setParameter(DIRACSOUND_PARAM_ENABLE, 1));
        int status;
        try {
            status = super.setEnabled(true);
        } catch (RuntimeException e) {
            try {
                checkStatus(setParameter(DIRACSOUND_PARAM_ENABLE, 0));
            } catch (RuntimeException rollback) {
                if (e != rollback) e.addSuppressed(rollback);
            }
            throw e;
        }
        if (status != SUCCESS) {
            IllegalStateException failure =
                    new IllegalStateException("Framework MiSound enable failed: " + status);
            try {
                checkStatus(super.setEnabled(false));
            } catch (RuntimeException rollback) {
                failure.addSuppressed(rollback);
            }
            try {
                checkStatus(setParameter(DIRACSOUND_PARAM_ENABLE, 0));
            } catch (RuntimeException rollback) {
                failure.addSuppressed(rollback);
            }
            throw failure;
        }
        return SUCCESS;
    }

    private int intParameter(int parameter) {
        int[] value = new int[1];
        int count = getParameter(parameter, value);
        checkStatus(count);
        if (count != 1) {
            throw new IllegalStateException("Incomplete MiSound scalar: " + count);
        }
        return value[0];
    }

    public int getMusic() throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException, RuntimeException {
        return intParameter(DIRACSOUND_PARAM_MUSIC);
    }

    public void setMusic(int enable) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException, RuntimeException {
        checkStatus(setParameter(DIRACSOUND_PARAM_MUSIC, enable == 1 ? 1 : 0));
    }

    public void setHeadsetType(int type) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException, RuntimeException {
        if (type < 0 || type > 255) {
            throw new IllegalArgumentException("Headset type out of range: " + type);
        }
        checkStatus(setParameter(DIRACSOUND_PARAM_HEADSET_TYPE, type));
    }

    public int[] getHeadsetList() {
        byte[] reply = new byte[300];
        int size = getParameter(DIRACSOUND_PARAM_HEADSET_LIST, reply);
        checkStatus(size);
        if (size < 4 || size > reply.length) return new int[0];
        ByteBuffer buffer = ByteBuffer.wrap(reply).order(ByteOrder.LITTLE_ENDIAN);
        int count = buffer.getInt();
        if (count < 0 || count > (size - 4) / 4) return new int[0];
        int[] list = new int[count];
        for (int i = 0; i < count; i++) {
            list[i] = buffer.getInt();
        }
        return list;
    }

    public void setLevel(int band, float level) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException, RuntimeException {
        if (band < 0 || band >= EQ_BAND_COUNT || !Float.isFinite(level)) {
            throw new IllegalArgumentException("Invalid EQ band/level: " + band + "=" + level);
        }
        // Native libmisoundfx.so setter uses strtof, which requires a NUL-terminated C string.
        byte[] value = (level + "\u0000").getBytes(StandardCharsets.US_ASCII);
        checkStatus(setParameter(new int[]{DIRACSOUND_PARAM_EQ_LEVEL, band}, value));
    }

    public void setHifiMode(int mode) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException, RuntimeException {
        checkStatus(setParameter(DIRACSOUND_PARAM_HIFI, mode == 1 ? 1 : 0));
    }

    public void setSurroundEnabled(boolean enabled) {
        checkStatus(setParameter(DIRACSOUND_PARAM_SURROUND, enabled ? 1 : 0));
    }

    public void setEarCompensationEnabled(boolean enabled) {
        checkStatus(setParameter(DIRACSOUND_PARAM_EAR_COMP_ENABLE, enabled ? 1 : 0));
    }

    public void setEarCompensationPreset(int preset) {
        if (preset < 1 || preset > 3) {
            throw new IllegalArgumentException("Ear compensation preset out of range: " + preset);
        }
        checkStatus(setParameter(DIRACSOUND_PARAM_EAR_COMP_PRESET, preset));
    }

    public void setScenario(int scene) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException, RuntimeException {
        checkStatus(setParameter(DIRACSOUND_PARAM_SCENE, scene));
    }
}
