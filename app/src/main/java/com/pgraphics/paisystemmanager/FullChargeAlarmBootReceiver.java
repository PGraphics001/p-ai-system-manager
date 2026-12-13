package com.pgraphics.paisystemmanager;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public class FullChargeAlarmBootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }

        boolean enabled = context.getSharedPreferences(
                "pai_full_charge_alarm", Context.MODE_PRIVATE)
                .getBoolean("enabled", false);
        if (!enabled) return;

        Intent serviceIntent = new Intent(context, FullChargeAlarmService.class);
        serviceIntent.setAction(FullChargeAlarmService.ACTION_ENABLE);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent);
            } else {
                context.startService(serviceIntent);
            }
        } catch (Exception exception) {
            android.util.Log.e("PAI_CHARGE_ALARM",
                    "Could not restore full-charge monitoring after boot or update.",
                    exception);
        }
    }
}
