package com.pgraphics.paisystemmanager;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public class AntiTheftBootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        boolean armed = context.getSharedPreferences("pai_anti_theft", Context.MODE_PRIVATE)
                .getBoolean("armed", false);
        if (!armed) return;
        Intent service = new Intent(context, AntiTheftService.class);
        service.setAction(AntiTheftService.ACTION_ARM);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(service);
        else context.startService(service);
    }
}
