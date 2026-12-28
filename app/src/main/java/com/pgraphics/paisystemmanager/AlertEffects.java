package com.pgraphics.paisystemmanager;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/** Shared sound and flashlight output for P AI alarms. */
public final class AlertEffects {
    public static final String PREFS = "pai_alert_preferences";
    public static final String USE_PAI_SIREN = "pai://siren";
    public static final String FULL_CHARGE_SOUND = "full_charge_sound_uri";
    public static final String INTRUDER_SOUND = "intruder_sound_uri";
    public static final String FULL_CHARGE_FLASH = "full_charge_flash";
    public static final String INTRUDER_FLASH = "intruder_flash";

    private static final String TAG = "PAI_ALERT_EFFECTS";
    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaPlayer mediaPlayer;
    private AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;
    private AudioManager.OnAudioFocusChangeListener audioFocusChangeListener;
    private int previousAlarmVolume = -1;
    private int boostedAlarmVolume = -1;
    private AudioTrack sirenTrack;
    private Thread sirenThread;
    private CameraManager cameraManager;
    private String cameraId;
    private boolean torchOn;
    private volatile boolean active;
    private String flashPreferenceKey = FULL_CHARGE_FLASH;
    private boolean flashState;
    private final Runnable flashRunnable = new Runnable() {
        @Override public void run() {
            if (!active || !flashEnabled()) return;
            flashState = !flashState;
            setTorch(flashState);
            handler.postDelayed(this, 400L);
        }
    };

    public AlertEffects(Context context) {
        this.context = context.getApplicationContext();
    }

    public void start(boolean intruderAlert) {
        if (active) return;
        active = true;
        beginAlarmAudio();
        android.content.SharedPreferences prefs =
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String key = intruderAlert ? INTRUDER_SOUND : FULL_CHARGE_SOUND;
        flashPreferenceKey = intruderAlert ? INTRUDER_FLASH : FULL_CHARGE_FLASH;
        String sound = prefs.getString(key, USE_PAI_SIREN);
        if (sound == null || sound.trim().isEmpty() || USE_PAI_SIREN.equals(sound)) {
            startSiren();
        } else {
            startSelectedRingtone(sound);
        }
        if (flashEnabled()) {
            cameraManager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            cameraId = findFlashCamera();
            if (cameraId != null && hasCameraPermission()) {
                flashState = true;
                setTorch(true);
                handler.postDelayed(flashRunnable, 400L);
            } else {
                Log.w(TAG, "Flashlight alert unavailable: permission or flash hardware missing.");
            }
        }
    }

    private boolean flashEnabled() {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(flashPreferenceKey, true);
    }

    private boolean hasCameraPermission() {
        return Build.VERSION.SDK_INT < 23
                || context.checkSelfPermission(Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    private String findFlashCamera() {
        if (cameraManager == null) return null;
        try {
            for (String id : cameraManager.getCameraIdList()) {
                android.hardware.camera2.CameraCharacteristics c =
                        cameraManager.getCameraCharacteristics(id);
                Boolean available = c.get(
                        android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = c.get(
                        android.hardware.camera2.CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(available)
                        && (facing == null || facing
                        != android.hardware.camera2.CameraCharacteristics.LENS_FACING_FRONT)) {
                    return id;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to locate flashlight camera.", e);
        }
        return null;
    }

    private void setTorch(boolean enabled) {
        if (cameraManager == null || cameraId == null || !hasCameraPermission()) return;
        try {
            cameraManager.setTorchMode(cameraId, enabled);
            torchOn = enabled;
        } catch (CameraAccessException | SecurityException e) {
            Log.w(TAG, "Flashlight could not be changed.", e);
        }
    }

    /** Temporarily uses the device's alarm stream at maximum volume while P AI is ringing. */
    private void beginAlarmAudio() {
        try {
            audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (audioManager == null) return;
            int current = audioManager.getStreamVolume(AudioManager.STREAM_ALARM);
            int maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM);
            if (maximum > 0 && current < maximum) {
                previousAlarmVolume = current;
                boostedAlarmVolume = maximum;
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maximum, 0);
            }
            audioFocusChangeListener = focusChange -> {
                // Keep the alarm under P AI's control; do not silently stop it on transient focus changes.
            };
            if (Build.VERSION.SDK_INT >= 26) {
                audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ALARM)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build())
                        .setOnAudioFocusChangeListener(audioFocusChangeListener)
                        .setAcceptsDelayedFocusGain(false)
                        .build();
                audioManager.requestAudioFocus(audioFocusRequest);
            } else {
                audioManager.requestAudioFocus(audioFocusChangeListener,
                        AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not boost alarm stream; using the current device volume.", e);
        }
    }

    private void endAlarmAudio() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26 && audioFocusRequest != null) {
                audioManager.abandonAudioFocusRequest(audioFocusRequest);
            } else if (audioFocusChangeListener != null) {
                audioManager.abandonAudioFocus(audioFocusChangeListener);
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not release alarm audio focus.", e);
        }
        try {
            // Restore the previous alarm volume only if it is still at the level P AI set.
            // This avoids overwriting a volume adjustment made manually during the alarm.
            if (previousAlarmVolume >= 0 && boostedAlarmVolume >= 0
                    && audioManager.getStreamVolume(AudioManager.STREAM_ALARM) == boostedAlarmVolume) {
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, previousAlarmVolume, 0);
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not restore the previous alarm volume.", e);
        }
        previousAlarmVolume = -1;
        boostedAlarmVolume = -1;
        audioFocusRequest = null;
        audioFocusChangeListener = null;
        audioManager = null;
    }

    private void startSelectedRingtone(String value) {
        try {
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setDataSource(context, Uri.parse(value));
            mediaPlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
            mediaPlayer.setLooping(true);
            mediaPlayer.setVolume(1f, 1f);
            mediaPlayer.setOnErrorListener((mp, what, extra) -> {
                Log.e(TAG, "Selected alarm ringtone failed; switching to the P AI siren.");
                releaseMediaPlayer();
                startSiren();
                return true;
            });
            mediaPlayer.prepare();
            mediaPlayer.start();
        } catch (Exception e) {
            Log.e(TAG, "Selected ringtone unavailable; falling back to P AI siren.", e);
            releaseMediaPlayer();
            startSiren();
        }
    }

    /** Creates a repeating two-tone rising/falling siren without an external audio file. */
    private void startSiren() {
        final int sampleRate = 22050;
        final int samples = 2048;
        try {
            AudioAttributes attributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            AudioFormat format = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build();
            if (Build.VERSION.SDK_INT >= 26) {
                sirenTrack = new AudioTrack.Builder()
                        .setAudioAttributes(attributes)
                        .setAudioFormat(format)
                        .setBufferSizeInBytes(samples * 2)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build();
            } else {
                sirenTrack = new AudioTrack(attributes, format, samples * 2,
                        AudioTrack.MODE_STREAM, android.media.AudioManager.AUDIO_SESSION_ID_GENERATE);
            }
            if (sirenTrack == null) return;
            sirenTrack.setVolume(1.0f);
            sirenTrack.play();
            sirenThread = new Thread(() -> {
                short[] buffer = new short[samples];
                long samplePosition = 0;
                double phase = 0.0;
                while (active && !Thread.currentThread().isInterrupted()) {
                    for (int i = 0; i < samples; i++, samplePosition++) {
                        double seconds = samplePosition / (double) sampleRate;
                        double sweep = (Math.sin(2.0 * Math.PI * seconds / 1.35) + 1.0) / 2.0;
                        double frequency = 650.0 + 520.0 * sweep;
                        phase += 2.0 * Math.PI * frequency / sampleRate;
                        double envelope = 0.88 + 0.10 * Math.sin(2.0 * Math.PI * seconds * 2.0);
                        buffer[i] = (short) (Math.sin(phase) * envelope * Short.MAX_VALUE * 0.94);
                    }
                    if (!active || sirenTrack == null) break;
                    sirenTrack.write(buffer, 0, buffer.length, AudioTrack.WRITE_BLOCKING);
                }
            }, "PAI-Siren");
            sirenThread.start();
        } catch (Exception e) {
            Log.e(TAG, "Could not create P AI siren.", e);
        }
    }

    private void releaseMediaPlayer() {
        if (mediaPlayer != null) {
            try { if (mediaPlayer.isPlaying()) mediaPlayer.stop(); } catch (Exception ignored) { }
            try { mediaPlayer.release(); } catch (Exception ignored) { }
            mediaPlayer = null;
        }
    }

    private void stopSound() {
        releaseMediaPlayer();
        if (sirenThread != null) {
            sirenThread.interrupt();
            sirenThread = null;
        }
        if (sirenTrack != null) {
            try { sirenTrack.pause(); } catch (Exception ignored) { }
            try { sirenTrack.flush(); } catch (Exception ignored) { }
            try { sirenTrack.stop(); } catch (Exception ignored) { }
            try { sirenTrack.release(); } catch (Exception ignored) { }
            sirenTrack = null;
        }
        endAlarmAudio();
    }

    public void stop() {
        active = false;
        handler.removeCallbacks(flashRunnable);
        stopSound();
        if (torchOn) setTorch(false);
        flashState = false;
    }
}
