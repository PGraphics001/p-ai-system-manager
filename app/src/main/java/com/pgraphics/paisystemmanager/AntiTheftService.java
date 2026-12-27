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
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;

public class AntiTheftService extends Service implements SensorEventListener {
    public static final String ACTION_ARM = "com.pgraphics.paisystemmanager.action.ANTI_THEFT_ARM";
    public static final String ACTION_DISARM = "com.pgraphics.paisystemmanager.action.ANTI_THEFT_DISARM";
    public static final String ACTION_TEST = "com.pgraphics.paisystemmanager.action.ANTI_THEFT_TEST";
    private static final String PREFS = "pai_anti_theft";
    private static final String CHANNEL = "pai_anti_theft_alerts";
    private static final int NOTIFICATION_ID = 6102;
    private SensorManager sensors;
    private Sensor accelerometer;
    private Sensor proximity;
    private MediaPlayer player;
    private Vibrator vibrator;
    private PowerManager.WakeLock monitoringWakeLock;
    private boolean receiverRegistered;
    private boolean armed;
    private boolean ringing;
    private boolean hadNear;
    private long startedAt;
    private long lastMotionAt;
    private float lastX, lastY, lastZ;
    private boolean hasLast;
    private final BroadcastReceiver powerReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (armed && getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("charger_enabled", true)
                    && Intent.ACTION_POWER_DISCONNECTED.equals(intent.getAction())) {
                triggerAlarm("Charger disconnected");
            }
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (sensors != null) {
            accelerometer = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            proximity = sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_DISARM.equals(action)) {
            disarm();
            return START_NOT_STICKY;
        }
        if (ACTION_TEST.equals(action)) {
            startForeground(NOTIFICATION_ID, notification("Testing Anti-Theft alarm"));
            triggerAlarm("Alarm test");
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (!armed) {
                    ringing = false;
                    stopAlarm();
                    updateNotification("Alarm test completed.");
                    stopForeground(true);
                    stopSelf();
                }
            }, 7000L);
            return START_NOT_STICKY;
        }
        if (ACTION_ARM.equals(action)) {
            armed = true;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("armed", true).apply();
        } else {
            armed = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("armed", false);
        }
        if (!armed) { stopForeground(true); stopSelf(); return START_NOT_STICKY; }
        startForeground(NOTIFICATION_ID, notification("Protection armed — monitoring locally"));
        acquireMonitoringWakeLock();
        startedAt = android.os.SystemClock.elapsedRealtime();
        registerMonitoring();
        return START_STICKY;
    }

    private void acquireMonitoringWakeLock() {
        try {
            PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
            if (power != null && (monitoringWakeLock == null || !monitoringWakeLock.isHeld())) {
                monitoringWakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PAI:AntiTheft");
                monitoringWakeLock.setReferenceCounted(false);
                monitoringWakeLock.acquire();
            }
        } catch (Exception error) {
            Log.e("PAI_ANTI_THEFT", "Could not keep Anti-Theft monitoring active while screen is off.", error);
        }
    }

    private void releaseMonitoringWakeLock() {
        try {
            if (monitoringWakeLock != null && monitoringWakeLock.isHeld()) monitoringWakeLock.release();
        } catch (Exception error) {
            Log.e("PAI_ANTI_THEFT", "Could not release monitoring wake lock.", error);
        }
        monitoringWakeLock = null;
    }

    private void registerMonitoring() {
        if (!receiverRegistered) {
            IntentFilter filter = new IntentFilter(Intent.ACTION_POWER_DISCONNECTED);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(powerReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(powerReceiver, filter);
            receiverRegistered = true;
        }
        if (sensors != null) {
            if (accelerometer != null && getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("motion_enabled", true))
                sensors.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_NORMAL);
            if (proximity != null && getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("proximity_enabled", false))
                sensors.registerListener(this, proximity, SensorManager.SENSOR_DELAY_NORMAL);
        }
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (!armed || event == null || event.values == null) return;
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - startedAt < 5000) return;
        if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER
                && getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("motion_enabled", true)) {
            float x = event.values[0], y = event.values[1], z = event.values[2];
            if (hasLast) {
                float delta = Math.abs(x-lastX) + Math.abs(y-lastY) + Math.abs(z-lastZ);
                if (delta > 5.5f && now - lastMotionAt > 1800) {
                    lastMotionAt = now;
                    triggerAlarm("Phone movement detected");
                }
            }
            lastX=x; lastY=y; lastZ=z; hasLast=true;
        } else if (event.sensor.getType() == Sensor.TYPE_PROXIMITY
                && getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("proximity_enabled", false)) {
            boolean near = event.values[0] < event.sensor.getMaximumRange();
            if (near) hadNear = true;
            else if (hadNear) {
                hadNear = false;
                triggerAlarm("Pocket removal detected");
            }
        }
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    private void triggerAlarm(String reason) {
        if (ringing) return;
        ringing = true;
        updateNotification("ALERT: " + reason + " — enter your PIN in P AI to disarm");
        try {
            Uri sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (sound == null) sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            if (sound != null) {
                player = new MediaPlayer();
                player.setDataSource(this, sound);
                player.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                player.setLooping(true);
                player.prepare();
                player.start();
            }
        } catch (Exception e) { Log.e("PAI_ANTI_THEFT", "Alarm audio failed", e); }
        try {
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 26)
                    vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0,500,300,500}, 0));
                else vibrator.vibrate(new long[]{0,500,300,500}, 0);
            }
        } catch (Exception e) { Log.e("PAI_ANTI_THEFT", "Vibration failed", e); }
    }

    private void disarm() {
        armed = false; ringing = false;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("armed", false).apply();
        stopAlarm();
        releaseMonitoringWakeLock();
        if (sensors != null) sensors.unregisterListener(this);
        if (receiverRegistered) {
            try { unregisterReceiver(powerReceiver); } catch (Exception ignored) { }
            receiverRegistered = false;
        }
        stopForeground(true);
        stopSelf();
    }

    private void stopAlarm() {
        if (player != null) {
            try { if (player.isPlaying()) player.stop(); } catch (Exception ignored) { }
            try { player.release(); } catch (Exception ignored) { }
            player = null;
        }
        if (vibrator != null) try { vibrator.cancel(); } catch (Exception ignored) { }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "P AI Anti-Theft", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Anti-Theft armed status and alarm alerts.");
            channel.setSound(null, null);
            channel.enableVibration(true);
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private Notification notification(String message) {
        Intent open = new Intent(this, AntiTheftActivity.class);
        PendingIntent pending = PendingIntent.getActivity(this, 6102, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        return builder.setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentTitle(ringing ? "P AI — ANTI-THEFT ALERT" : "P AI — Anti-Theft armed")
                .setContentText(message).setContentIntent(pending)
                .setCategory(Notification.CATEGORY_ALARM).setOngoing(true)
                .setOnlyAlertOnce(!ringing).build();
    }

    private void updateNotification(String message) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) manager.notify(NOTIFICATION_ID, notification(message));
    }

    @Override public void onDestroy() {
        stopAlarm();
        releaseMonitoringWakeLock();
        if (sensors != null) sensors.unregisterListener(this);
        if (receiverRegistered) try { unregisterReceiver(powerReceiver); } catch (Exception ignored) { }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
