package com.pgraphics.paisystemmanager;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

public class FullChargeAlarmService extends Service {

    public static final String ACTION_ENABLE =
            "com.pgraphics.paisystemmanager.action.ENABLE_FULL_CHARGE_ALARM";
    public static final String ACTION_DISABLE =
            "com.pgraphics.paisystemmanager.action.DISABLE_FULL_CHARGE_ALARM";
    public static final String ACTION_TEST =
            "com.pgraphics.paisystemmanager.action.TEST_FULL_CHARGE_ALARM";
    public static final String ACTION_DISMISS =
            "com.pgraphics.paisystemmanager.action.DISMISS_FULL_CHARGE_ALARM";

    private static final String TAG = "PAI_CHARGE_ALARM";
    private static final String PREFS = "pai_full_charge_alarm";
    private static final String CHANNEL_ID = "pai_full_charge_alarm";
    private static final int NOTIFICATION_ID = 2101;

    private MediaPlayer alarmPlayer;
    private boolean receiverRegistered = false;
    private boolean monitorEnabled = false;
    private boolean alarmRinging = false;
    private boolean fullChargeAlreadyAlerted = false;
    private boolean alarmDismissed = false;
    private int currentPercent = -1;
    private boolean currentlyPlugged = false;

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                return;
            }

            int level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
            int scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
            int status = intent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS,
                    android.os.BatteryManager.BATTERY_STATUS_UNKNOWN);
            int plugged = intent.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0);

            currentPercent = level >= 0 && scale > 0 ? (level * 100 / scale) : -1;
            // Prefer Android's explicit plug source. A CHARGING status is a
            // safe fallback for devices that briefly report an unknown plug source.
            currentlyPlugged = plugged != 0
                    || status == android.os.BatteryManager.BATTERY_STATUS_CHARGING
                    || (status == android.os.BatteryManager.BATTERY_STATUS_FULL
                    && fullChargeAlreadyAlerted);

            if (!currentlyPlugged) {
                fullChargeAlreadyAlerted = false;
                alarmDismissed = false;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putBoolean("full_charge_alerted", false)
                        .putBoolean("alarm_dismissed", false)
                        .apply();
                if (alarmRinging) {
                    stopAlarmSound();
                    updateNotification("Charger disconnected. Full-charge alarm reset.");
                } else if (monitorEnabled) {
                    updateNotification("Monitoring battery offline. Charger disconnected.");
                }
                return;
            }

            boolean fullyCharged = status == android.os.BatteryManager.BATTERY_STATUS_FULL
                    || (currentPercent >= 100
                    && status == android.os.BatteryManager.BATTERY_STATUS_CHARGING);

            if (monitorEnabled && fullyCharged && !fullChargeAlreadyAlerted) {
                fullChargeAlreadyAlerted = true;
                alarmDismissed = false;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putBoolean("full_charge_alerted", true)
                        .putBoolean("alarm_dismissed", false)
                        .apply();
                startAlarmSound();
                updateNotification("Battery fully charged. Tap Stop alarm when ready.");
            } else if (monitorEnabled && !alarmRinging) {
                updateNotification("Monitoring battery offline. Current charge: "
                        + (currentPercent >= 0 ? currentPercent + "%" : "Unavailable"));
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        android.content.SharedPreferences prefs =
                getSharedPreferences(PREFS, MODE_PRIVATE);
        fullChargeAlreadyAlerted = prefs.getBoolean("full_charge_alerted", false);
        alarmDismissed = prefs.getBoolean("alarm_dismissed", false);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();

        if (ACTION_DISABLE.equals(action)) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putBoolean("enabled", false)
                    .putBoolean("full_charge_alerted", false)
                    .putBoolean("alarm_dismissed", false)
                    .apply();
            monitorEnabled = false;
            fullChargeAlreadyAlerted = false;
            alarmDismissed = false;
            stopAlarmSound();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        monitorEnabled = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean("enabled", false);

        if (ACTION_ENABLE.equals(action)) {
            monitorEnabled = true;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putBoolean("enabled", true).apply();
        }

        if (ACTION_TEST.equals(action)) {
            startForeground(NOTIFICATION_ID, buildNotification(
                    "Testing P AI's offline full-charge alarm."));
            startAlarmSound();
            return START_STICKY;
        }

        if (ACTION_DISMISS.equals(action)) {
            stopAlarmSound();
            if (monitorEnabled) {
                alarmDismissed = true;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putBoolean("alarm_dismissed", true).apply();
            }
            if (!monitorEnabled) {
                stopForeground(true);
                stopSelf();
                return START_NOT_STICKY;
            }
        }

        if (!monitorEnabled) {
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        startForeground(NOTIFICATION_ID,
                buildNotification("Monitoring battery offline."));
        registerBatteryReceiver();
        readCurrentBatteryState();

        // If Android recreates this foreground service while the battery is
        // still full, resume an alarm that the user had not dismissed.
        if (fullChargeAlreadyAlerted && !alarmDismissed && currentlyPlugged) {
            startAlarmSound();
        }
        return START_STICKY;
    }

    private void registerBatteryReceiver() {
        if (receiverRegistered) return;
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        registerReceiver(batteryReceiver, filter);
        receiverRegistered = true;
    }

    private void readCurrentBatteryState() {
        Intent battery = registerReceiver(null,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (battery != null) {
            batteryReceiver.onReceive(this, battery);
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "P AI Full-Charge Alarm",
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Offline battery monitoring and full-charge alarm.");
            channel.setSound(null, null);
            channel.enableVibration(true);
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification(String message) {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent openPending = PendingIntent.getActivity(this, 2101,
                openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent dismissIntent = new Intent(this, FullChargeAlarmService.class);
        dismissIntent.setAction(ACTION_DISMISS);
        PendingIntent dismissPending = PendingIntent.getService(this, 2102,
                dismissIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        builder.setSmallIcon(android.R.drawable.ic_lock_idle_charging)
                .setContentTitle("P AI — Full-Charge Monitor")
                .setContentText(message)
                .setContentIntent(openPending)
                .setCategory(Notification.CATEGORY_ALARM)
                .setOngoing(monitorEnabled || alarmRinging)
                .setOnlyAlertOnce(true);

        if (alarmRinging) {
            builder.addAction(android.R.drawable.ic_media_pause,
                    "STOP ALARM", dismissPending);
        }
        return builder.build();
    }

    private void updateNotification(String message) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification(message));
    }

    private void startAlarmSound() {
        if (alarmRinging) return;
        try {
            Uri sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (sound == null) {
                sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            }
            if (sound == null) {
                Log.e(TAG, "No system alarm sound is available.");
                return;
            }

            alarmPlayer = new MediaPlayer();
            alarmPlayer.setDataSource(this, sound);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                alarmPlayer.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build());
            } else {
                alarmPlayer.setAudioStreamType(android.media.AudioManager.STREAM_ALARM);
            }
            alarmPlayer.setLooping(true);
            alarmPlayer.setVolume(1.0f, 1.0f);
            alarmPlayer.setOnErrorListener((player, what, extra) -> {
                stopAlarmSound();
                return true;
            });
            alarmPlayer.prepare();
            alarmPlayer.start();
            alarmRinging = true;
            updateNotification("FULLY CHARGED — alarm is ringing. Tap Stop alarm.");
        } catch (Exception exception) {
            Log.e(TAG, "Could not start full-charge alarm sound.", exception);
            stopAlarmSound();
        }
    }

    private void stopAlarmSound() {
        alarmRinging = false;
        if (alarmPlayer != null) {
            try {
                if (alarmPlayer.isPlaying()) alarmPlayer.stop();
            } catch (Exception ignored) {
            }
            try {
                alarmPlayer.release();
            } catch (Exception ignored) {
            }
            alarmPlayer = null;
        }
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        // The foreground service remains independent of the dashboard task.
    }

    @Override
    public void onDestroy() {
        stopAlarmSound();
        if (receiverRegistered) {
            try {
                unregisterReceiver(batteryReceiver);
            } catch (Exception ignored) {
            }
            receiverRegistered = false;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
