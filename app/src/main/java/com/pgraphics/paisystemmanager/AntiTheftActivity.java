package com.pgraphics.paisystemmanager;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.ComponentName;
import android.app.admin.DevicePolicyManager;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public class AntiTheftActivity extends Activity {
    private static final String PREFS = "pai_anti_theft";
    private static final int REQUEST_NOTIFICATIONS = 6101;
    private SharedPreferences prefs;
    private TextView status;
    private CheckBox motion;
    private CheckBox charger;
    private CheckBox proximity;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        getWindow().setStatusBarColor(PAITheme.BACKGROUND);
        getWindow().setNavigationBarColor(PAITheme.BACKGROUND);
        buildScreen();
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(20));
        root.setBackground(PAITheme.createTechBackground());

        TextView heading = text("ANTI-THEFT PROTECTION", 20, PAITheme.CYAN, true);
        root.addView(heading);
        root.addView(text("Protect your phone with on-device movement and charger alerts.", 13,
                PAITheme.ICE_WHITE, false), paramsTop(8));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(15), dp(15), dp(15), dp(15));
        panel.setBackground(panelBackground());
        root.addView(panel, paramsTop(18));

        LinearLayout runnerCard = new LinearLayout(this);
        runnerCard.setOrientation(LinearLayout.VERTICAL);
        runnerCard.setPadding(dp(12), dp(12), dp(12), dp(10));
        GradientDrawable runnerBackground = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] { Color.rgb(10, 43, 72), Color.rgb(7, 24, 45) });
        runnerBackground.setCornerRadius(dp(15));
        runnerBackground.setStroke(dp(1), Color.rgb(0, 177, 224));
        runnerCard.setBackground(runnerBackground);
        panel.addView(runnerCard, paramsTop(2));

        LinearLayout runnerHeading = new LinearLayout(this);
        runnerHeading.setGravity(Gravity.CENTER_VERTICAL);
        runnerHeading.setOrientation(LinearLayout.HORIZONTAL);
        TextView runnerTitle = text("INTRUDER WATCH", 13, PAITheme.CYAN, true);
        runnerHeading.addView(runnerTitle, new LinearLayout.LayoutParams(
                0, -2, 1f));
        TextView liveLabel = text("● LIVE", 10, Color.rgb(92, 224, 174), true);
        runnerHeading.addView(liveLabel);
        runnerCard.addView(runnerHeading);

        ImageView runnerArtwork = new ImageView(this);
        runnerArtwork.setImageResource(R.drawable.anti_theft_dictator_poster);
        runnerArtwork.setScaleType(ImageView.ScaleType.FIT_CENTER);
        runnerArtwork.setAdjustViewBounds(true);
        runnerArtwork.setContentDescription(
                "PAI Anti Theft Dictator artwork showing a security officer chasing a phone thief");
        runnerArtwork.setBackgroundColor(Color.rgb(4, 13, 35));
        runnerCard.addView(runnerArtwork, new LinearLayout.LayoutParams(
                -1, dp(270)));

        // Subtle looping motion gives the supplied running artwork a lively feel
        // without cropping or distorting the original illustration.
        ObjectAnimator runningMotion = ObjectAnimator.ofFloat(
                runnerArtwork, "translationY", -dp(3), dp(3));
        runningMotion.setDuration(850);
        runningMotion.setRepeatCount(ValueAnimator.INFINITE);
        runningMotion.setRepeatMode(ValueAnimator.REVERSE);
        runningMotion.setInterpolator(new AccelerateDecelerateInterpolator());
        runnerArtwork.post(runningMotion::start);

        status = text("", 14, PAITheme.SUCCESS, true);
        panel.addView(status);
        panel.addView(text("Detection options", 13, PAITheme.CYAN, true), paramsTop(14));

        motion = check("Motion detection", "Trigger when the armed phone is moved.", "motion_enabled", true);
        charger = check("Charger removal", "Trigger when the charging cable is disconnected.", "charger_enabled", true);
        proximity = check("Pocket-removal detection", "Uses the proximity sensor when supported; may not be available on every phone.", "proximity_enabled", false);
        panel.addView(motion, paramsTop(8));
        panel.addView(charger, paramsTop(8));
        panel.addView(proximity, paramsTop(8));

        Button pinButton = button("SET OR CHANGE SECURITY PIN");
        panel.addView(pinButton, paramsTop(16));
        pinButton.setOnClickListener(v -> { if (prefs.getBoolean("armed", false)) { PAIToast.makeText(this, "Disarm protection with your current PIN before changing it.", Toast.LENGTH_LONG).show(); } else { setPin(); } });

        Button armButton = button(prefs.getBoolean("armed", false) ? "DISARM PROTECTION" : "ARM MY PHONE");
        panel.addView(armButton, paramsTop(10));
        armButton.setOnClickListener(v -> {
            if (prefs.getBoolean("armed", false)) {
                verifyPinThenDisarm();
            } else {
                if (!hasPin()) {
                    PAIToast.makeText(this, "Set your Anti-Theft PIN before arming.", Toast.LENGTH_LONG).show();
                    setPin();
                    return;
                }
                saveOptions();
                requestNotificationThenArm();
            }
        });

        Button testButton = button("TEST ALARM");
        panel.addView(testButton, paramsTop(10));
        testButton.setOnClickListener(v -> {
            if (!hasPin()) {
                PAIToast.makeText(this, "Set your Anti-Theft PIN first.", Toast.LENGTH_LONG).show();
                setPin();
                return;
            }
            Intent intent = new Intent(this, AntiTheftService.class);
            intent.setAction(AntiTheftService.ACTION_TEST);
            startServiceCompat(intent);
        });

        Button soundSettings = button("ALERT SOUND & FLASH SETTINGS");
        panel.addView(soundSettings, paramsTop(12));
        soundSettings.setOnClickListener(v ->
                startActivity(new Intent(this, AlertSoundSettingsActivity.class)));

        panel.addView(text("INTRUDER ALERT", 15, PAITheme.CYAN, true), paramsTop(22));
        panel.addView(text("Android-supported failed-unlock monitoring. Android will ask you to approve P AI as a device administrator. No camera is activated.", 12, PAITheme.ICE_WHITE, false), paramsTop(6));
        Button enableIntruder = button(isIntruderAdminActive()
                ? "DISABLE FAILED-UNLOCK MONITORING" : "ENABLE FAILED-UNLOCK MONITORING");
        panel.addView(enableIntruder, paramsTop(10));
        enableIntruder.setOnClickListener(v -> {
            if (isIntruderAdminActive()) confirmDisableIntruderAdmin();
            else requestIntruderAdmin();
        });
        Button viewIntruderLog = button("VIEW INTRUDER ACTIVITY LOG");
        panel.addView(viewIntruderLog, paramsTop(10));
        viewIntruderLog.setOnClickListener(v -> showIntruderLog());
        TextView note = text("Important: keep P AI allowed to run in the background on your Redmi phone. Motion detection can be affected by battery restrictions. Pocket-removal detection is optional and depends on the device sensor. Failed-unlock monitoring requires explicit Device Administrator approval and depends on Android/device support.", 11, PAITheme.MUTED, false);
        note.setLineSpacing(dp(3), 1f);
        panel.addView(note, paramsTop(16));

        Button back = button("BACK TO P AI");
        root.addView(back, paramsTop(14));
        back.setOnClickListener(v -> finish());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);
        refreshState(armButton);
    }

    private ComponentName intruderAdminComponent() {
        return new ComponentName(this, IntruderAlertAdminReceiver.class);
    }

    private boolean isIntruderAdminActive() {
        DevicePolicyManager manager = (DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
        return manager != null && manager.isAdminActive(intruderAdminComponent());
    }

    private void requestIntruderAdmin() {
        if (isIntruderAdminActive()) return;
        Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
        intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, intruderAdminComponent());
        intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "P AI uses Android's device-administrator failed-login callback to record supported failed screen-unlock attempts. It does not read your password or take photos.");
        startActivity(intent);
    }

    private void confirmDisableIntruderAdmin() {
        new AlertDialog.Builder(this)
                .setTitle("Disable Intruder Alert?")
                .setMessage("P AI will stop receiving Android failed-unlock callbacks. Existing activity records will remain on this phone.")
                .setPositiveButton("DISABLE", (dialog, which) -> {
                    DevicePolicyManager manager =
                            (DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
                    if (manager != null && manager.isAdminActive(intruderAdminComponent())) {
                        manager.removeActiveAdmin(intruderAdminComponent());
                    }
                    PAIToast.makeText(this, "Failed-unlock monitoring disabled.", Toast.LENGTH_SHORT).show();
                    buildScreen();
                })
                .setNegativeButton("CANCEL", null)
                .show();
    }

    private void showIntruderLog() {
        SharedPreferences log = getSharedPreferences("pai_intruder_alert", MODE_PRIVATE);
        int count = log.getInt("failed_unlock_count", 0);
        String history = log.getString("failed_unlock_history", "");
        StringBuilder message = new StringBuilder();
        message.append("Recorded failed unlock attempts: ").append(count);
        if (history == null || history.trim().isEmpty()) {
            message.append("\n\nNo failed-unlock events have been recorded yet.");
        } else {
            String[] entries = history.split("\n");
            java.text.SimpleDateFormat format = new java.text.SimpleDateFormat(
                    "dd MMM yyyy, hh:mm:ss a", java.util.Locale.getDefault());
            message.append("\n\nRECENT EVENTS");
            for (int i = entries.length - 1; i >= 0; i--) {
                try {
                    long time = Long.parseLong(entries[i]);
                    message.append("\n• ").append(format.format(new java.util.Date(time)));
                } catch (Exception ignored) { }
            }
        }
        message.append("\n\nAndroid may not report every authentication method or every failed attempt on every device. P AI cannot identify the person or capture a photo from this callback.");
        new AlertDialog.Builder(this).setTitle("Intruder Activity Log")
                .setMessage(message.toString()).setPositiveButton("CLOSE", null).show();
    }

    @Override protected void onResume() {
        super.onResume();
        if (prefs != null) buildScreen();
    }

    private CheckBox check(String title, String description, String key, boolean defaultValue) {
        CheckBox box = new CheckBox(this);
        box.setText(title + "\n" + description);
        box.setTextColor(PAITheme.ICE_WHITE);
        box.setTextSize(13);
        box.setButtonTintList(android.content.res.ColorStateList.valueOf(PAITheme.CYAN));
        box.setChecked(prefs.getBoolean(key, defaultValue));
        box.setOnCheckedChangeListener((button, checked) -> prefs.edit().putBoolean(key, checked).apply());
        return box;
    }

    private void refreshState(Button armButton) {
        boolean armed = prefs.getBoolean("armed", false);
        status.setText(armed ? "● PROTECTION IS ARMED" : "○ PROTECTION IS DISARMED");
        status.setTextColor(armed ? PAITheme.SUCCESS : PAITheme.MUTED);
        armButton.setText(armed ? "DISARM PROTECTION" : "ARM MY PHONE");
    }

    private boolean hasPin() { return prefs.contains("pin_hash") && prefs.contains("pin_salt"); }

    private void setPin() {
        EditText first = pinInput("Create a 4–8 digit PIN");
        LinearLayout layout = dialogLayout(first);
        EditText second = pinInput("Confirm your PIN");
        layout.addView(PAIPasswordInput.wrap(this, second), paramsTop(10));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Set Anti-Theft PIN")
                .setView(layout)
                .setPositiveButton("SAVE PIN", (d, w) -> {
                    String a = first.getText().toString();
                    String b = second.getText().toString();
                    if (!a.matches("[0-9]{4,8}") || !a.equals(b)) {
                        PAIToast.makeText(this, "PINs must match and contain 4–8 digits.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    byte[] salt = new byte[16];
                    new SecureRandom().nextBytes(salt);
                    prefs.edit().putString("pin_salt", hex(salt))
                            .putString("pin_hash", hash(a, salt)).apply();
                    PAIToast.makeText(this, "Anti-Theft PIN saved on this device.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("CANCEL", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, false);
    }

    private void verifyPinThenDisarm() {
        EditText entry = pinInput("Enter your Anti-Theft PIN");
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Confirm it's you")
                .setView(PAIPasswordInput.wrap(this, entry))
                .setPositiveButton("DISARM", (d, w) -> {
                    byte[] salt = fromHex(prefs.getString("pin_salt", ""));
                    if (salt != null && constantEquals(hash(entry.getText().toString(), salt),
                            prefs.getString("pin_hash", ""))) {
                        Intent intent = new Intent(this, AntiTheftService.class);
                        intent.setAction(AntiTheftService.ACTION_DISARM);
                        startService(intent);
                        prefs.edit().putBoolean("armed", false).apply();
                        PAIToast.makeText(this, "Anti-Theft protection disarmed.", Toast.LENGTH_SHORT).show();
                        buildScreen();
                    } else {
                        PAIToast.makeText(this, "Incorrect PIN. Protection remains armed.", Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("CANCEL", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, false);
    }

    private void saveOptions() {
        prefs.edit().putBoolean("motion_enabled", motion.isChecked())
                .putBoolean("charger_enabled", charger.isChecked())
                .putBoolean("proximity_enabled", proximity.isChecked()).apply();
    }

    private void requestNotificationThenArm() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
            return;
        }
        armNow();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQUEST_NOTIFICATIONS) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) armNow();
            else PAIToast.makeText(this, "Notifications are needed to show protection status.", Toast.LENGTH_LONG).show();
        }
    }

    private void armNow() {
        prefs.edit().putBoolean("armed", true).apply();
        Intent intent = new Intent(this, AntiTheftService.class);
        intent.setAction(AntiTheftService.ACTION_ARM);
        startServiceCompat(intent);
        PAIToast.makeText(this, "P AI Anti-Theft protection armed.", Toast.LENGTH_SHORT).show();
        buildScreen();
    }

    private void startServiceCompat(Intent intent) {
        if (AntiTheftService.ACTION_DISARM.equals(intent.getAction())) startService(intent);
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent);
        else startService(intent);
    }

    private EditText pinInput(String hint) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setTextColor(PAITheme.ICE_WHITE);
        input.setHintTextColor(PAITheme.MUTED);
        input.setBackgroundTintList(android.content.res.ColorStateList.valueOf(PAITheme.CYAN));
        input.setPadding(dp(10), dp(12), dp(10), dp(12));
        return input;
    }

    private LinearLayout dialogLayout(EditText input) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(12), dp(8), dp(12), dp(4));
        layout.addView(PAIPasswordInput.wrap(this, input), paramsTop(2));
        return layout;
    }

    private String hash(String pin, byte[] salt) {
        PBEKeySpec spec = null;
        try {
            spec = new PBEKeySpec(pin.toCharArray(), salt, 120000, 256);
            byte[] derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
                    .generateSecret(spec).getEncoded();
            return hex(derived);
        } catch (Exception e) {
            throw new IllegalStateException("Could not securely process Anti-Theft PIN.", e);
        } finally {
            if (spec != null) spec.clearPassword();
        }
    }

    private String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        for (byte b : bytes) out.append(String.format(java.util.Locale.US, "%02x", b & 255));
        return out.toString();
    }

    private byte[] fromHex(String value) {
        try {
            if (value == null || value.length() % 2 != 0) return null;
            byte[] out = new byte[value.length() / 2];
            for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(value.substring(i*2, i*2+2), 16);
            return out;
        } catch (Exception e) { return null; }
    }

    private boolean constantEquals(String a, String b) {
        return a != null && b != null && MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value); view.setTextSize(size); view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private Button button(String value) {
        Button button = new Button(this);
        button.setText(value); button.setTextColor(PAITheme.ICE_WHITE);
        button.setAllCaps(false);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PAITheme.PANEL_LIGHT); bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), PAITheme.CYAN);
        button.setBackground(bg);
        return button;
    }

    private GradientDrawable panelBackground() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PAITheme.PANEL); bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), PAITheme.CYAN);
        return bg;
    }

    private LinearLayout.LayoutParams paramsTop(int margin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(margin); return p;
    }

    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }
}
