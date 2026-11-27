package com.lockguard.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)) {
            SettingsManager settings = new SettingsManager(context);
            settings.resetFailedAttempts();
            Log.d("LockGuardBoot", "Boot completed; guard state ready: " + settings.isGuardEnabled());
        }
    }
}
