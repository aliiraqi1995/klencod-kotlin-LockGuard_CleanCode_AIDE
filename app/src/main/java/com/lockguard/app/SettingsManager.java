package com.lockguard.app;

import android.content.Context;
import android.content.SharedPreferences;

public class SettingsManager {
    private static final String PREF_NAME = "lockguard_prefs";

    public static final String KEY_THRESHOLD = "attempt_threshold"; // 1, 2, or 3
    public static final String KEY_FAILED_COUNT = "failed_attempts_count";
    public static final String KEY_NIGHT_FLASH = "night_screen_flash"; // default true
    public static final String KEY_ALARM_SOUND = "alarm_sound"; // default false
    public static final String KEY_STEALTH_MODE = "stealth_mode"; // default false
    public static final String KEY_GUARD_ENABLED = "guard_enabled"; // default true

    private final SharedPreferences prefs;

    public SettingsManager(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public int getAttemptThreshold() {
        return prefs.getInt(KEY_THRESHOLD, 1);
    }

    public void setAttemptThreshold(int threshold) {
        prefs.edit().putInt(KEY_THRESHOLD, threshold).apply();
    }

    public int getFailedAttemptsCount() {
        return prefs.getInt(KEY_FAILED_COUNT, 0);
    }

    public void setFailedAttemptsCount(int count) {
        prefs.edit().putInt(KEY_FAILED_COUNT, count).apply();
    }

    public int incrementFailedAttempts() {
        int next = getFailedAttemptsCount() + 1;
        setFailedAttemptsCount(next);
        return next;
    }

    public void resetFailedAttempts() {
        setFailedAttemptsCount(0);
    }

    public boolean isNightFlashEnabled() {
        return prefs.getBoolean(KEY_NIGHT_FLASH, true);
    }

    public void setNightFlashEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_NIGHT_FLASH, enabled).apply();
    }

    public boolean isAlarmSoundEnabled() {
        return prefs.getBoolean(KEY_ALARM_SOUND, false);
    }

    public void setAlarmSoundEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_ALARM_SOUND, enabled).apply();
    }

    public boolean isStealthModeEnabled() {
        return prefs.getBoolean(KEY_STEALTH_MODE, false);
    }

    public void setStealthModeEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_STEALTH_MODE, enabled).apply();
    }

    public boolean isGuardEnabled() {
        return prefs.getBoolean(KEY_GUARD_ENABLED, true);
    }

    public void setGuardEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_GUARD_ENABLED, enabled).apply();
    }
}
