/*
 * SPDX-FileCopyrightText: 2018-2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.dirac;

import android.content.Context;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserHandle;
import android.util.Log;
import android.view.KeyEvent;

import java.util.List;

public class DiracUtils {
    private static final String TAG = "DiracUtils";

    private static DiracUtils mInstance;
    private DiracSound mDiracSound;
    private final MediaSessionManager mMediaSessionManager;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Context mContext;

    public DiracUtils(Context context) {
        mContext = context.getApplicationContext();
        mMediaSessionManager = (MediaSessionManager) mContext
                .getSystemService(Context.MEDIA_SESSION_SERVICE);
        mDiracSound = new DiracSound(0, 0);
    }

    public static synchronized DiracUtils getInstance(Context context) {
        if (mInstance == null) {
            mInstance = new DiracUtils(context);
        }
        return mInstance;
    }

    private void triggerPlayPause(MediaController controller) {
        long when = SystemClock.uptimeMillis();
        final KeyEvent evDownPause = new KeyEvent(when, when, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0);
        final KeyEvent evUpPause = KeyEvent.changeAction(evDownPause, KeyEvent.ACTION_UP);
        final KeyEvent evDownPlay = new KeyEvent(when, when, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0);
        final KeyEvent evUpPlay = KeyEvent.changeAction(evDownPlay, KeyEvent.ACTION_UP);
        mHandler.post(() -> controller.dispatchMediaButtonEvent(evDownPause));
        mHandler.postDelayed(() -> controller.dispatchMediaButtonEvent(evUpPause), 20);
        mHandler.postDelayed(() -> controller.dispatchMediaButtonEvent(evDownPlay), 1000);
        mHandler.postDelayed(() -> controller.dispatchMediaButtonEvent(evUpPlay), 1020);
    }

    private int getMediaControllerPlaybackState(MediaController controller) {
        if (controller != null) {
            final PlaybackState playbackState = controller.getPlaybackState();
            if (playbackState != null) {
                return playbackState.getState();
            }
        }
        return PlaybackState.STATE_NONE;
    }

    private void refreshPlaybackIfNecessary() {
        if (mMediaSessionManager == null) return;
        try {
            final List<MediaController> sessions =
                    mMediaSessionManager.getActiveSessionsForUser(null, UserHandle.ALL);
            for (MediaController aController : sessions) {
                if (PlaybackState.STATE_PLAYING == getMediaControllerPlaybackState(aController)) {
                    triggerPlayPause(aController);
                    break;
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to refresh active media session", e);
        }
    }

    public void setEnabled(boolean enable) {
        if (mDiracSound == null) return;
        try {
            mDiracSound.setEnabled(enable);
            mDiracSound.setMusic(enable ? 1 : 0);
            if (enable) {
                refreshPlaybackIfNecessary();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to set Dirac enabled=" + enable, e);
        }
    }

    public boolean isDiracEnabled() {
        if (mDiracSound == null) return false;
        try {
            return mDiracSound.getMusic() == 1;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public void setLevel(String preset) {
        if (mDiracSound == null || preset == null || preset.isEmpty()) return;
        String[] level = preset.split("\\s*,\\s*");
        try {
            for (int band = 0; band < level.length; band++) {
                mDiracSound.setLevel(band, Float.parseFloat(level[band]));
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to set Dirac EQ preset", e);
        }
    }

    public void setHeadsetType(int paramInt) {
        if (mDiracSound == null) return;
        try {
            mDiracSound.setHeadsetType(paramInt);
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to set headset type", e);
        }
    }

    public boolean getHifiMode() {
        AudioManager audioManager = mContext.getSystemService(AudioManager.class);
        if (audioManager == null) return false;
        String params = audioManager.getParameters("hifi_mode");
        return params != null && params.contains("true");
    }

    public void setHifiMode(int paramInt) {
        AudioManager audioManager = mContext.getSystemService(AudioManager.class);
        if (audioManager != null) {
            audioManager.setParameters("hifi_mode=" + (paramInt == 1));
        }
        if (mDiracSound == null) return;
        try {
            mDiracSound.setHifiMode(paramInt);
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to set Hi-Fi mode", e);
        }
    }

    public void setScenario(int sceneInt) {
        if (mDiracSound == null) return;
        try {
            mDiracSound.setScenario(sceneInt);
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to set scenario", e);
        }
    }
}
