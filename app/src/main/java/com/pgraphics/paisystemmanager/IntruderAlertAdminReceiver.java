package com.pgraphics.paisystemmanager;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public class IntruderAlertAdminReceiver extends DeviceAdminReceiver {
    private static final String PREFS = "pai_intruder_alert";
    private static final String CHANNEL_ID = "pai_intruder_alerts";
    private static final int NOTIFICATION_ID = 7310;

    @Override
    public void onPasswordFailed(Context context, Intent intent) {
        super.onPasswordFailed(context, intent);
        long now = System.currentTimeMillis();
        android.content.SharedPreferences prefs =
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int count = prefs.getInt("failed_unlock_count", 0) + 1;
        String history = prefs.getString("failed_unlock_history", "");
        StringBuilder updated = new StringBuilder(history == null ? "" : history);
        if (updated.length() > 0) updated.append('\n');
        updated.append(now);
        String[] entries = updated.toString().split("\\n");
        StringBuilder limited = new StringBuilder();
        int start = Math.max(0, entries.length - 30);
        for (int i = start; i < entries.length; i++) {
            if (limited.length() > 0) limited.append('\n');
            limited.append(entries[i]);
        }
        prefs.edit().putInt("failed_unlock_count", count)
                .putLong("last_failed_unlock", now)
                .putString("failed_unlock_history", limited.toString())
                .apply();
        showAlert(context, count);
    }

    @Override
    public void onEnabled(Context context, Intent intent) {
        super.onEnabled(context, intent);
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean("admin_enabled", true).apply();
    }

    @Override
    public void onDisabled(Context context, Intent intent) {
        super.onDisabled(context, intent);
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean("admin_enabled", false).apply();
    }

    private void showAlert(Context context, int count) {
        NotificationManager manager = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Intruder Alert", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Alerts when Android reports a failed device unlock.");
            manager.createNotificationChannel(channel);
        }
        Intent open = new Intent(context, AntiTheftActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(context, 7310, open,
                PendingIntent.FLAG_UPDATE_CURRENT |
                        (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(context, CHANNEL_ID)
                : new Notification.Builder(context);
        Notification notification = builder
                .setSmallIcon(R.drawable.p_ai_launcher)
                .setContentTitle("P AI Intruder Alert")
                .setContentText("Android reported a failed unlock attempt. Total recorded: " + count)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build();
        try { manager.notify(NOTIFICATION_ID, notification); }
        catch (SecurityException ignored) { }
    }
}
