package com.lockguard.app;

import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

public class IntruderAdminReceiver extends DeviceAdminReceiver {
    private static final String TAG = "LockGuardAdmin";

    @Override
    public void onPasswordFailed(@NonNull Context context, @NonNull Intent intent) {
        super.onPasswordFailed(context, intent);
        SettingsManager settings = new SettingsManager(context);
        if (!settings.isGuardEnabled()) {
            return;
        }

        int currentFailures = settings.incrementFailedAttempts();
        int threshold = settings.getAttemptThreshold();
        Log.d(TAG, "Failed attempt #" + currentFailures + " (threshold=" + threshold + ")");

        if (currentFailures >= threshold) {
            settings.resetFailedAttempts();
            triggerSilentBackgroundCapture(context, currentFailures);
        }
    }

    @Override
    public void onPasswordSucceeded(@NonNull Context context, @NonNull Intent intent) {
        super.onPasswordSucceeded(context, intent);
        new SettingsManager(context).resetFailedAttempts();
    }

    private void triggerSilentBackgroundCapture(Context context, int attemptNumber) {
        SettingsManager settings = new SettingsManager(context);
        Intent serviceIntent = new Intent(context, CameraCaptureService.class);
        serviceIntent.putExtra(CameraCaptureService.EXTRA_ATTEMPT_NUMBER, attemptNumber);
        serviceIntent.putExtra(CameraCaptureService.EXTRA_NIGHT_FLASH, settings.isNightFlashEnabled());
        serviceIntent.putExtra(CameraCaptureService.EXTRA_ALARM_SOUND, settings.isAlarmSoundEnabled());
        serviceIntent.putExtra(CameraCaptureService.EXTRA_STEALTH_MODE, settings.isStealthModeEnabled());

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, serviceIntent);
            } else {
                context.startService(serviceIntent);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to start capture service", e);
        }
    }
}
