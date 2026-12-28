package com.pgraphics.paisystemmanager;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.RingtoneManager;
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
                ? "P AI SIREN" : "CUSTOM RINGTONE"), 12, PAITheme.ICE_WHITE, true), paramsTop(8));

        Button choose = button("CHOOSE RINGTONE");
        panel.addView(choose, paramsTop(9));
        choose.setOnClickListener(v -> chooseRingtone(intruder));

        Button reset = button("USE DEFAULT P AI SIREN");
        panel.addView(reset, paramsTop(8));
        reset.setOnClickListener(v -> {
            prefs.edit().putString(soundKey, AlertEffects.USE_PAI_SIREN).apply();
            Toast.makeText(this, "P AI siren selected.", Toast.LENGTH_SHORT).show();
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

    private void chooseRingtone(boolean intruder) {
        Intent intent = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM);
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE,
                intruder ? "Choose Intruder Alert Sound" : "Choose Full-Charge Alarm Sound");
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false);
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
        String key = intruder ? AlertEffects.INTRUDER_SOUND : AlertEffects.FULL_CHARGE_SOUND;
        String current = prefs.getString(key, AlertEffects.USE_PAI_SIREN);
        if (!AlertEffects.USE_PAI_SIREN.equals(current)) {
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(current));
        }
        startActivityForResult(intent, intruder
                ? REQUEST_INTRUDER_RINGTONE : REQUEST_FULL_CHARGE_RINGTONE);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        if (requestCode == REQUEST_FULL_CHARGE_RINGTONE
                || requestCode == REQUEST_INTRUDER_RINGTONE) {
            Uri selected = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            if (selected == null) {
                Toast.makeText(this, "No ringtone selected. Your current sound was kept.", Toast.LENGTH_SHORT).show();
                return;
            }
            String key = requestCode == REQUEST_INTRUDER_RINGTONE
                    ? AlertEffects.INTRUDER_SOUND : AlertEffects.FULL_CHARGE_SOUND;
            prefs.edit().putString(key, selected.toString()).apply();
            Toast.makeText(this, "Alarm ringtone saved.", Toast.LENGTH_SHORT).show();
            buildScreen();
        }
    }

    private void requestCameraPermission() {
        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQUEST_CAMERA_PERMISSION);
        } else {
            Toast.makeText(this, "Flashlight access is already available.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQUEST_CAMERA_PERMISSION) {
            boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) {
                if (pendingPermissionChoice == 1) prefs.edit().putBoolean(AlertEffects.FULL_CHARGE_FLASH, true).apply();
                if (pendingPermissionChoice == 2) prefs.edit().putBoolean(AlertEffects.INTRUDER_FLASH, true).apply();
                Toast.makeText(this, "Flashlight access granted.", Toast.LENGTH_SHORT).show();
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
                Toast.makeText(this, "Flashlight permission was not granted. Alarm sound will still work.", Toast.LENGTH_LONG).show();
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
