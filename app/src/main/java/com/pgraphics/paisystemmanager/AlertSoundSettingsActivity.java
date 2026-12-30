package com.pgraphics.paisystemmanager;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.graphics.drawable.GradientDrawable;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** User controls for the full-charge and intruder alarm sounds and flashlight. */
public class AlertSoundSettingsActivity extends Activity {
    private static final int REQUEST_FULL_CHARGE_RINGTONE = 7201;
    private static final int REQUEST_INTRUDER_RINGTONE = 7202;
    private static final int REQUEST_CAMERA_PERMISSION = 7203;
    private static final String PREFS = AlertEffects.PREFS;
    private SharedPreferences prefs;
    private CheckBox fullFlash;
    private CheckBox intruderFlash;
    private int pendingPermissionChoice;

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
        root.setPadding(dp(18), dp(18), dp(18), dp(22));
        root.setBackground(PAITheme.createTechBackground());

        TextView title = text("ALERT SOUND & FLASH SETTINGS", 20, PAITheme.CYAN, true);
        root.addView(title);
        root.addView(text("Choose how P AI sounds and flashes when either alarm is triggered. The default sound is the built-in repeating P AI siren.", 13, PAITheme.ICE_WHITE, false), paramsTop(8));

        addAlarmSection(root, "FULL-CHARGE ALARM", false);
        addAlarmSection(root, "INTRUDER / ANTI-THEFT ALARM", true);

        Button permission = button("ENABLE FLASHLIGHT ACCESS");
        root.addView(permission, paramsTop(18));
        permission.setOnClickListener(v -> requestCameraPermission());

        root.addView(text("Flashlight blinking requires camera permission and a phone with an LED flash. P AI uses the flash only while one of these alarms is sounding, and turns it off when the alarm stops.", 11, PAITheme.MUTED, false), paramsTop(8));

        Button back = button("DONE");
        root.addView(back, paramsTop(18));
        back.setOnClickListener(v -> finish());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);
    }

    private void addAlarmSection(LinearLayout root, String heading, boolean intruder) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(14), dp(14), dp(14));
        panel.setBackground(panelBackground());
        root.addView(panel, paramsTop(16));
        panel.addView(text(heading, 15, PAITheme.CYAN, true));

        String soundKey = intruder ? AlertEffects.INTRUDER_SOUND : AlertEffects.FULL_CHARGE_SOUND;
        String flashKey = intruder ? AlertEffects.INTRUDER_FLASH : AlertEffects.FULL_CHARGE_FLASH;
        String saved = prefs.getString(soundKey, AlertEffects.USE_PAI_SIREN);
        panel.addView(text("CURRENT SOUND: " + (AlertEffects.USE_PAI_SIREN.equals(saved)
                ? "P AI SIREN" : "CUSTOM MUSIC FILE"), 12, PAITheme.ICE_WHITE, true), paramsTop(8));

        Button choose = button("CHOOSE MUSIC FILE");
        panel.addView(choose, paramsTop(9));
        choose.setOnClickListener(v -> chooseRingtone(intruder));

        Button reset = button("USE DEFAULT P AI SIREN");
        panel.addView(reset, paramsTop(8));
        reset.setOnClickListener(v -> {
            releaseSavedAudioPermission(soundKey, null);
            prefs.edit().putString(soundKey, AlertEffects.USE_PAI_SIREN).apply();
            PAIToast.makeText(this, "P AI siren selected.", Toast.LENGTH_SHORT).show();
            rebuild();
        });

        CheckBox flash = new CheckBox(this);
        flash.setText("Blink flashlight while this alarm is sounding");
        flash.setTextColor(PAITheme.ICE_WHITE);
        flash.setButtonTintList(android.content.res.ColorStateList.valueOf(PAITheme.CYAN));
        flash.setChecked(prefs.getBoolean(flashKey, true));
        panel.addView(flash, paramsTop(8));
        flash.setOnCheckedChangeListener((buttonView, checked) -> {
            if (checked && Build.VERSION.SDK_INT >= 23
                    && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                pendingPermissionChoice = intruder ? 2 : 1;
                requestCameraPermission();
                return;
            }
            prefs.edit().putBoolean(flashKey, checked).apply();
        });
        if (intruder) intruderFlash = flash; else fullFlash = flash;
    }

    private void rebuild() {
        buildScreen();
    }

    /**
     * Use Android's document picker so the user can select normal music files.
     * The persistable URI grant keeps the selected track readable after P AI closes
     * and after a device restart.
     */
    private void chooseRingtone(boolean intruder) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("audio/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        intent.putExtra(Intent.EXTRA_TITLE,
                intruder ? "Choose Intruder Alert Music" : "Choose Full-Charge Alarm Music");
        startActivityForResult(intent, intruder
                ? REQUEST_INTRUDER_RINGTONE : REQUEST_FULL_CHARGE_RINGTONE);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_FULL_CHARGE_RINGTONE
                && requestCode != REQUEST_INTRUDER_RINGTONE) return;
        if (resultCode != RESULT_OK || data == null) return;

        Uri selected = data.getData();
        if (selected == null || !"content".equalsIgnoreCase(selected.getScheme())) {
            PAIToast.makeText(this, "Please choose an audio file from the music or files picker.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        int grantedFlags = data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION;
        if (grantedFlags == 0) {
            PAIToast.makeText(this, "Android did not grant access to that audio file. Please choose it again.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        try {
            getContentResolver().takePersistableUriPermission(selected, grantedFlags);
        } catch (SecurityException e) {
            PAIToast.makeText(this, "P AI could not keep access to that music file. Please choose it from the Android Files picker.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        String key = requestCode == REQUEST_INTRUDER_RINGTONE
                ? AlertEffects.INTRUDER_SOUND : AlertEffects.FULL_CHARGE_SOUND;
        releaseSavedAudioPermission(key, selected);
        prefs.edit().putString(key, selected.toString()).apply();
        PAIToast.makeText(this, "Music file saved for this alarm.", Toast.LENGTH_SHORT).show();
        buildScreen();
    }

    /** Release an old document grant when the user replaces or resets a custom track. */
    private void releaseSavedAudioPermission(String preferenceKey, Uri keepUri) {
        String previous = prefs.getString(preferenceKey, AlertEffects.USE_PAI_SIREN);
        if (previous == null || AlertEffects.USE_PAI_SIREN.equals(previous)) return;
        try {
            Uri oldUri = Uri.parse(previous);
            if (oldUri.equals(keepUri)) return;
            if ("content".equalsIgnoreCase(oldUri.getScheme())) {
                getContentResolver().releasePersistableUriPermission(
                        oldUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            }
        } catch (Exception ignored) {
            // A missing or already-released grant must not block changing the alarm sound.
        }
    }

    private void requestCameraPermission() {
        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQUEST_CAMERA_PERMISSION);
        } else {
            PAIToast.makeText(this, "Flashlight access is already available.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQUEST_CAMERA_PERMISSION) {
            boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) {
                if (pendingPermissionChoice == 1) prefs.edit().putBoolean(AlertEffects.FULL_CHARGE_FLASH, true).apply();
                if (pendingPermissionChoice == 2) prefs.edit().putBoolean(AlertEffects.INTRUDER_FLASH, true).apply();
                PAIToast.makeText(this, "Flashlight access granted.", Toast.LENGTH_SHORT).show();
                buildScreen();
            } else {
                if (pendingPermissionChoice == 1) {
                    prefs.edit().putBoolean(AlertEffects.FULL_CHARGE_FLASH, false).apply();
                    if (fullFlash != null) fullFlash.setChecked(false);
                }
                if (pendingPermissionChoice == 2) {
                    prefs.edit().putBoolean(AlertEffects.INTRUDER_FLASH, false).apply();
                    if (intruderFlash != null) intruderFlash.setChecked(false);
                }
                PAIToast.makeText(this, "Flashlight permission was not granted. Alarm sound will still work.", Toast.LENGTH_LONG).show();
            }
            pendingPermissionChoice = 0;
        }
    }

    private GradientDrawable panelBackground() {
        GradientDrawable d = new GradientDrawable();
        d.setColor(PAITheme.PANEL);
        d.setCornerRadius(dp(14));
        d.setStroke(dp(1), PAITheme.CYAN);
        return d;
    }

    private GradientDrawable buttonBackground() {
        GradientDrawable d = new GradientDrawable();
        d.setColor(PAITheme.PANEL_LIGHT);
        d.setCornerRadius(dp(10));
        d.setStroke(dp(1), PAITheme.ELECTRIC_BLUE);
        return d;
    }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(PAITheme.ICE_WHITE);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setBackground(buttonBackground());
        return b;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        return t;
    }

    private LinearLayout.LayoutParams paramsTop(int margin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(margin);
        return p;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
