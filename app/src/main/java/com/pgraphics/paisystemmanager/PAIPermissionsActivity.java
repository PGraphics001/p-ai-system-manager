package com.pgraphics.paisystemmanager;

import android.Manifest;
import android.app.Activity;
import android.app.admin.DevicePolicyManager;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.fragment.app.FragmentActivity;

public class PAIPermissionsActivity extends FragmentActivity {
    private static final int BG = PAITheme.BACKGROUND;
    private static final int PANEL = PAITheme.PANEL;
    private static final int WHITE = PAITheme.ICE_WHITE;
    private static final int CYAN = PAITheme.CYAN;
    private static final int MUTED = PAITheme.MUTED;

    private LinearLayout content;
    private static final int REQ_MIC = 5101;
    private static final int REQ_CONTACTS = 5102;
    private static final int REQ_CALL = 5103;
    private static final int REQ_CAMERA = 5104;
    private static final int REQ_NOTIFICATIONS = 5105;
    private static final int REQ_FOLDER = 5106;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(PAITheme.createTechBackground());

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(12), dp(16), dp(12));
        header.setBackground(PAITheme.createTechBarBackground());
        TextView back = text("‹", 30, CYAN, true);
        header.addView(back, new LinearLayout.LayoutParams(dp(42), dp(46)));
        back.setOnClickListener(v -> finish());
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text("Permissions Centre", 20, WHITE, true));
        titles.addView(text("Manage access used by PAI features", 11, MUTED, false));
        header.addView(titles);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        renderPermissions();
    }

    @Override protected void onResume() {
        super.onResume();
        if (content != null) renderPermissions();
    }

    private void renderPermissions() {
        content.removeAllViews();
        addText("Your control, your choice", 17, CYAN, true, 0, 6);
        addText("PAI only asks for access when a feature needs it. Android displays the official permission prompt or settings page. You can deny or revoke access at any time; the related feature may then be limited.", 13, WHITE, false, 0, 14);

        addPermission("Microphone", "Used for PAI voice commands and voice recognition.",
                has(Manifest.permission.RECORD_AUDIO), "Enable access", () -> request(Manifest.permission.RECORD_AUDIO, REQ_MIC));
        addPermission("Contacts", "Used when you choose contact-based actions in PAI.",
                has(Manifest.permission.READ_CONTACTS), "Enable access", () -> request(Manifest.permission.READ_CONTACTS, REQ_CONTACTS));
        addPermission("Phone calls", "Used only for the calling feature when you choose to place a call.",
                has(Manifest.permission.CALL_PHONE), "Enable access", () -> request(Manifest.permission.CALL_PHONE, REQ_CALL));
        addPermission("Camera and flashlight", "Used for PAI alarm flashlight alerts. PAI does not take photos from this permission screen.",
                has(Manifest.permission.CAMERA), "Enable access", () -> request(Manifest.permission.CAMERA, REQ_CAMERA));

        addPermission("Notifications", "Allows PAI to show alerts and ongoing service notifications.",
                areNotificationsEnabled(), "Manage notifications", this::openNotificationSettings);

        boolean folderGranted = !getContentResolver().getPersistedUriPermissions().isEmpty();
        addPermission("Selected folder access", "Choose a folder that PAI may read for the storage tools. Folder access is not the same as access to every file on the phone.",
                folderGranted, "Choose folder", this::chooseFolder);

        boolean admin = isDeviceAdminEnabled();
        addPermission("Anti-Theft device administrator", "Optional extra device-protection controls. Android will show the exact powers before you approve them.",
                admin, admin ? "Enabled" : "Review and enable", this::openDeviceAdmin);

        addPermission("App notifications and other app permissions", "Review all PAI permissions in Android settings, including permissions you previously denied.",
                true, "Open Android settings", this::openAppSettings);

        addText("Important", 14, CYAN, true, 0, 5);
        addText("Some Android features are restricted by the operating system or device manufacturer. PAI cannot grant itself special access, bypass a denial, or guarantee that every feature is available on every phone.", 12, MUTED, false, 0, 4);
    }

    private void addPermission(String title, String description, boolean enabled,
                               String actionLabel, Runnable action) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        card.setBackground(PAITheme.createTechBarBackground());
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.bottomMargin = dp(10);
        content.addView(card, cp);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = text(title, 14, WHITE, true);
        top.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        TextView status = text(enabled ? "ENABLED" : "NOT ENABLED", 10,
                enabled ? PAITheme.SUCCESS : CYAN, true);
        top.addView(status);
        card.addView(top);
        TextView detail = text(description, 11, MUTED, false);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, -2);
        dp.topMargin = dp(6);
        card.addView(detail, dp);

        TextView button = text(actionLabel, 12, BG, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), dp(10), dp(12), dp(10));
        button.setBackground(PAITheme.createTechBarBackground());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = dp(11);
        card.addView(button, bp);
        button.setOnClickListener(v -> action.run());
    }

    private boolean has(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void request(String permission, int code) {
        if (has(permission)) {
            Toast.makeText(this, "This access is already enabled.", Toast.LENGTH_SHORT).show();
            return;
        }
        requestPermissions(new String[]{permission}, code);
    }

    private void chooseFolder() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(intent, REQ_FOLDER);
        } catch (Exception e) {
            Toast.makeText(this, "Android folder picker could not be opened.", Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FOLDER && resultCode == Activity.RESULT_OK
                && data != null && data.getData() != null) {
            Uri uri = data.getData();
            int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            try {
                getContentResolver().takePersistableUriPermission(uri, flags);
                Toast.makeText(this, "Selected folder access saved.", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Folder access was selected but could not be saved permanently.", Toast.LENGTH_LONG).show();
            }
            renderPermissions();
        }
    }

    private boolean isDeviceAdminEnabled() {
        DevicePolicyManager manager = (DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
        ComponentName receiver = new ComponentName(this, IntruderAlertAdminReceiver.class);
        return manager != null && manager.isAdminActive(receiver);
    }

    private void openDeviceAdmin() {
        if (isDeviceAdminEnabled()) {
            Toast.makeText(this, "Anti-Theft administrator access is already enabled.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
            intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                    new ComponentName(this, IntruderAlertAdminReceiver.class));
            intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "Review the Android explanation before enabling the optional PAI Anti-Theft protection.");
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Android device administrator settings could not be opened.", Toast.LENGTH_LONG).show();
        }
    }

    private boolean areNotificationsEnabled() {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        return manager != null && manager.areNotificationsEnabled();
    }

    private void openNotificationSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(intent);
        } catch (Exception e) {
            openAppSettings();
        }
    }

    private void openAppSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Android app settings could not be opened.", Toast.LENGTH_LONG).show();
        }
    }

    private void addText(String value, int size, int color, boolean bold, int top, int bottom) {
        TextView view = text(value, size, color, bold);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(top);
        p.bottomMargin = dp(bottom);
        content.addView(view, p);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        return view;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
