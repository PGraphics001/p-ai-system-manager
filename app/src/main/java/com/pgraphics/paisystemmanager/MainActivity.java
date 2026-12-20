package com.pgraphics.paisystemmanager;

import androidx.fragment.app.FragmentActivity;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.app.ActivityManager;
import android.Manifest;
import android.content.Intent;
import android.content.Context;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Build;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.StatFs;
import android.provider.Settings;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.animation.LinearInterpolator;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.util.Log;

import java.text.DecimalFormat;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends FragmentActivity {

    // =========================================================
    // BRAND COLOURS
    // =========================================================

    private static final int BACKGROUND =
            PAITheme.BACKGROUND;

    private static final int PANEL =
            PAITheme.PANEL;

    private static final int PANEL_LIGHT =
            PAITheme.PANEL_LIGHT;

    private static final int BLUE =
            PAITheme.ELECTRIC_BLUE;

    private static final int CYAN =
            PAITheme.CYAN;

    private static final int WHITE =
            PAITheme.ICE_WHITE;

    private static final int MUTED =
            PAITheme.MUTED;

    private static final int GREEN =
            PAITheme.SUCCESS;

    // =========================================================
    // USER INTERFACE
    // =========================================================

    private FrameLayout screenRoot;

    private LinearLayout mainLayout;

    private LinearLayout contentContainer;

    private TextView storageValue;
    private TextView ramValue;
    private TextView availableRamValue;
    private RamGaugeView ramGauge;
    private TextView batteryValue;
    private TextView androidValue;

    private TextView statusMessage;

    private AuthSessionManager sessionManager;
    private AlertDialog activeAntivirusScanDialog;
    private ObjectAnimator activeAntivirusScanAnimator;
    private TextView activeAntivirusScanStatus;
    private volatile boolean antivirusScanCancellationRequested = false;
    private boolean signingOut = false;
    private boolean startupFailed = false;
    private String startupFailureDetails = "";
    private static final String STARTUP_DIAGNOSTIC_TAG = "PAI_STARTUP_DIAGNOSTIC";
    private static final int REQUEST_FULL_CHARGE_NOTIFICATION_PERMISSION = 2103;
    private String pendingFullChargeAlarmAction;
    private static final int REQUEST_STORAGE_TREE = 2104;
    private static final int REQUEST_APK_INSPECTION = 2105;
    private static final int REQUEST_DEVICE_FILE_SCAN = 2106;
    private String pendingDeviceScanMode = "DEEP";
    private static final int REQUEST_JUNK_CLEANER_TREE = 2107;
    private static final int MAX_JUNK_SCAN_DOCUMENTS = 6000;
    private static final int MAX_JUNK_CANDIDATES = 250;
    private static final int MAX_DEVICE_SCAN_DOCUMENTS = 3000;
    private static final long MAX_DEVICE_SCAN_BYTES = 512L * 1024L * 1024L;
    private static final long MAX_DEVICE_SCAN_FILE_BYTES = 100L * 1024L * 1024L;
    private static final int MAX_ONLINE_LOOKUPS_PER_SCAN = 5;
    private static final int MAX_STORAGE_SCAN_DOCUMENTS = 12000;
    private static final int MAX_STORAGE_SCAN_DEPTH = 20;

    private static class StorageScanEntry {
        final String name;
        final long size;

        StorageScanEntry(String name, long size) {
            this.name = name;
            this.size = Math.max(0L, size);
        }
    }

    private static class StorageScanResult {
        long measuredBytes;
        int files;
        int folders;
        int inaccessibleFolders;
        boolean limitReached;
        final List<StorageScanEntry> largestFiles = new ArrayList<>();
    }


    private static class JunkCandidate {
        final Uri uri;
        final String name;
        final long size;
        JunkCandidate(Uri uri, String name, long size) {
            this.uri = uri;
            this.name = name;
            this.size = Math.max(0L, size);
        }
    }

    private static class JunkScanResult {
        String folderName = "Selected folder";
        int filesSeen;
        int foldersSeen;
        int skipped;
        boolean limitReached;
        long candidateBytes;
        final List<JunkCandidate> candidates = new ArrayList<>();
    }

    private static class DeviceFileFingerprint {
        final String name;
        final String sha256;
        final Uri fileUri;
        final Uri parentUri;
        final Uri treeUri;

        DeviceFileFingerprint(String name, String sha256, Uri fileUri,
                              Uri parentUri, Uri treeUri) {
            this.name = name;
            this.sha256 = sha256;
            this.fileUri = fileUri;
            this.parentUri = parentUri;
            this.treeUri = treeUri;
        }
    }

    private static class DeviceFileThreat {
        final String name;
        final String sha256;
        final Uri fileUri;
        final Uri parentUri;
        final Uri treeUri;
        final String source;

        DeviceFileThreat(DeviceFileFingerprint file, String source) {
            this.name = file.name;
            this.sha256 = file.sha256;
            this.fileUri = file.fileUri;
            this.parentUri = file.parentUri;
            this.treeUri = file.treeUri;
            this.source = source;
        }
    }

    private interface DeviceScanProgressListener {
        void onProgress(int filesHashed, int foldersVisited, long bytesHashed);
    }

    private static class DeviceFileScanResult {
        String scanMode = "Selected folder";
        int filesFound;
        int filesHashed;
        int foldersFound;
        int unreadableFiles;
        int oversizedFiles;
        int inaccessibleFolders;
        long bytesHashed;
        boolean documentLimitReached;
        boolean byteLimitReached;
        int malwareSignatureMatches;
        int testPatternMatches;
        final List<String> detections = new ArrayList<>();
        final List<String> sampleFingerprints = new ArrayList<>();
        final List<DeviceFileFingerprint> onlineCandidates = new ArrayList<>();
        final List<DeviceFileThreat> threats = new ArrayList<>();
        int onlineLookups;
        int onlineKnownMalware;
        int onlineNoMatch;
        int onlineErrors;
        boolean onlineLookupStarted;
        boolean cancelled;
        final List<String> onlineDetections = new ArrayList<>();
    }

    // =========================================================
    // ACTIVITY LIFECYCLE
    // =========================================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            getWindow().setStatusBarColor(BACKGROUND);
            getWindow().setNavigationBarColor(BACKGROUND);
            getWindow().getDecorView().setSystemUiVisibility(0);

            sessionManager = AuthSessionManager.getInstance(this);
            buildDashboard();
            updateDeviceInformation();
        } catch (Throwable error) {
            showStartupFailure(error, "MainActivity.onCreate");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (startupFailed) return;

        try {
            updateDeviceInformation();
        } catch (Throwable error) {
            showStartupFailure(error, "MainActivity.onResume");
        }
    }

    /**
     * Keeps startup failures visible and captures a copyable stack trace instead
     * of allowing the Home screen initialization to close the whole app.
     */
    private void showStartupFailure(Throwable error, String stage) {
        startupFailed = true;

        StringWriter trace = new StringWriter();
        if (error != null) {
            error.printStackTrace(new PrintWriter(trace));
        } else {
            trace.append("Unknown startup error.");
        }

        startupFailureDetails = "P AI STARTUP DIAGNOSTIC\\n"
                + "Stage: " + stage + "\\n"
                + "Android: " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")\\n"
                + "Device: " + Build.MANUFACTURER + " " + Build.MODEL + "\\n\\n"
                + trace.toString();

        Log.e(STARTUP_DIAGNOSTIC_TAG, startupFailureDetails, error);

        try {
            LinearLayout panel = new LinearLayout(this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setPadding(dp(22), dp(28), dp(22), dp(24));
            panel.setBackgroundColor(BACKGROUND);

            TextView heading = new TextView(this);
            heading.setText("P AI HOME COULD NOT START");
            heading.setTextColor(CYAN);
            heading.setTextSize(20);
            heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            panel.addView(heading);

            TextView message = new TextView(this);
            message.setText("P AI has safely stopped Home-screen initialization. Your saved account and data have not been cleared. Copy the diagnostic details below and send them to the developer for a precise fix.");
            message.setTextColor(WHITE);
            message.setTextSize(14);
            message.setPadding(0, dp(14), 0, dp(18));
            panel.addView(message);

            TextView copy = new TextView(this);
            copy.setText("COPY ERROR DETAILS");
            copy.setTextColor(BACKGROUND);
            copy.setTextSize(14);
            copy.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            copy.setGravity(Gravity.CENTER);
            copy.setPadding(dp(14), dp(14), dp(14), dp(14));
            copy.setBackground(PAITheme.createTechBarBackground());
            copy.setOnClickListener(view -> {
                try {
                    ClipboardManager clipboard = (ClipboardManager) getSystemService(
                            Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText(
                                "P AI startup diagnostic", startupFailureDetails));
                        Toast.makeText(this, "Diagnostic copied. Review it for private information before sharing.",
                                Toast.LENGTH_LONG).show();
                    }
                } catch (Exception copyError) {
                    Log.e(STARTUP_DIAGNOSTIC_TAG, "Could not copy startup diagnostic", copyError);
                    Toast.makeText(this, "Unable to copy diagnostic details.",
                            Toast.LENGTH_SHORT).show();
                }
            });
            panel.addView(copy);

            TextView summary = new TextView(this);
            String errorName = error == null ? "Unknown error"
                    : error.getClass().getSimpleName() + ": " + String.valueOf(error.getMessage());
            summary.setText("ERROR SUMMARY\\n" + errorName
                    + "\\n\\nDiagnostic tag: " + STARTUP_DIAGNOSTIC_TAG);
            summary.setTextColor(MUTED);
            summary.setTextSize(12);
            summary.setPadding(0, dp(18), 0, 0);
            panel.addView(summary);

            ScrollView scroll = new ScrollView(this);
            scroll.addView(panel);
            setContentView(scroll);
        } catch (Throwable displayError) {
            Log.e(STARTUP_DIAGNOSTIC_TAG,
                    "Unable to display startup diagnostic screen", displayError);
        }
    }

    // =========================================================
    // MAIN DASHBOARD CONSTRUCTION
    // =========================================================

    private void buildDashboard() {

        screenRoot = new FrameLayout(this);

        screenRoot.setBackground(PAITheme.createTechBackground());

        mainLayout = new LinearLayout(this);

        mainLayout.setOrientation(
                LinearLayout.VERTICAL
        );

        mainLayout.setBackgroundColor(Color.TRANSPARENT);

        screenRoot.addView(
                mainLayout,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                )
        );

        // TOP NAVIGATION
        buildTopBar();

        // SCROLLABLE DASHBOARD
        ScrollView scrollView = new ScrollView(this);

        scrollView.setFillViewport(true);

        scrollView.setVerticalScrollBarEnabled(false);

        contentContainer = new LinearLayout(this);

        contentContainer.setOrientation(
                LinearLayout.VERTICAL
        );

        contentContainer.setPadding(
                dp(18),
                dp(15),
                dp(18),
                dp(20)
        );

        scrollView.addView(
                contentContainer,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                )
        );

        mainLayout.addView(
                scrollView,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        0,
                        1
                )
        );

        buildWelcomeSection();

        buildDeviceOverview();

        buildMaintenanceShortcutCard();

        // The existing offline alarm service is surfaced directly on the home screen.
        addFullChargeAlarmControls(contentContainer);

        buildFeatureSection();

        buildRecentActivitySection();

        // BOTTOM NAVIGATION
        buildBottomNavigation();

        setContentView(screenRoot);
    }

    // =========================================================
    // TOP NAVIGATION BAR
    // =========================================================

    private void buildTopBar() {
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(15), dp(10), dp(15), dp(10));
        topBar.setBackground(PAITheme.createTechBarBackground());

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.p_ai_launcher);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        topBar.addView(logo, new LinearLayout.LayoutParams(dp(54), dp(54)));

        LinearLayout brandContainer = new LinearLayout(this);
        brandContainer.setOrientation(LinearLayout.VERTICAL);
        brandContainer.setPadding(dp(10), 0, 0, 0);
        TextView brand = createText("P AI", 20, WHITE, true);
        TextView subtitle = createText("SYSTEM MANAGER™", 10, CYAN, true);
        subtitle.setLetterSpacing(0.10f);
        brandContainer.addView(brand);
        brandContainer.addView(subtitle);
        topBar.addView(brandContainer, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView settingsButton = createText("⚙", 26, CYAN, true);
        settingsButton.setGravity(Gravity.CENTER);
        settingsButton.setContentDescription("Open settings");
        topBar.addView(settingsButton, new LinearLayout.LayoutParams(dp(46), dp(48)));
        settingsButton.setOnClickListener(v -> openPreferences());

        mainLayout.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View divider = new View(this);
        divider.setBackgroundColor(PAITheme.ELECTRIC_BLUE);
        mainLayout.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
    }

    private void buildWelcomeSection() {

        TextView greeting = createText(
                "SMARTER • FASTER • MORE SECURE",
                17,
                CYAN,
                true
        );

        contentContainer.addView(greeting);

        TextView description = createText(
                "Your intelligent assistant and device manager.",
                12,
                MUTED,
                false
        );

        LinearLayout.LayoutParams descriptionParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        descriptionParams.topMargin = dp(7);

        contentContainer.addView(
                description,
                descriptionParams
        );

        // STATUS CARD
        LinearLayout statusCard = new LinearLayout(this);

        statusCard.setOrientation(
                LinearLayout.VERTICAL
        );

        statusCard.setPadding(
                dp(16),
                dp(15),
                dp(16),
                dp(15)
        );

        statusCard.setBackground(
                roundedBackground(PANEL_LIGHT, 16, CYAN)
        );

        LinearLayout.LayoutParams cardParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        cardParams.topMargin = dp(20);

        contentContainer.addView(
                statusCard,
                cardParams
        );

        LinearLayout statusRow = new LinearLayout(this);

        statusRow.setGravity(
                Gravity.CENTER_VERTICAL
        );

        TextView indicator = createText(
                "●",
                16,
                GREEN,
                true
        );

        statusRow.addView(indicator);

        TextView statusTitle = createText(
                "  DEVICE STATUS",
                14,
                WHITE,
                true
        );

        statusRow.addView(statusTitle);

        statusCard.addView(statusRow);

        statusMessage = createText(
                "Live device readings are available",
                12,
                MUTED,
                false
        );

        LinearLayout.LayoutParams messageParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        messageParams.topMargin = dp(7);

        statusCard.addView(
                statusMessage,
                messageParams
        );
    }

    // =========================================================
    // DEVICE OVERVIEW
    // =========================================================

    private void buildDeviceOverview() {
        addSectionTitle("Device Health", "Live readings from your Android device");

        LinearLayout healthCard = new LinearLayout(this);
        healthCard.setOrientation(LinearLayout.HORIZONTAL);
        healthCard.setGravity(Gravity.CENTER_VERTICAL);
        healthCard.setPadding(dp(12), dp(16), dp(12), dp(16));
        healthCard.setBackground(roundedBackground(PANEL, 20, PAITheme.ELECTRIC_BLUE));

        FrameLayout gaugeFrame = new FrameLayout(this);
        ramGauge = new RamGaugeView(this);
        gaugeFrame.addView(ramGauge, new FrameLayout.LayoutParams(
                dp(150), dp(150), Gravity.CENTER));
        healthCard.addView(gaugeFrame, new LinearLayout.LayoutParams(dp(154), dp(154)));

        LinearLayout metrics = new LinearLayout(this);
        metrics.setOrientation(LinearLayout.VERTICAL);
        metrics.setPadding(dp(10), dp(2), dp(2), dp(2));
        healthCard.addView(metrics, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        ramValue = createText("--", 16, CYAN, true);
        availableRamValue = createText("--", 16, CYAN, true);
        batteryValue = createText("--", 16, CYAN, true);
        storageValue = createText("--", 16, CYAN, true);
        androidValue = createText("--", 13, MUTED, true);

        addDashboardMetric(metrics, "RAM USAGE", ramValue);
        addDashboardMetric(metrics, "AVAILABLE RAM", availableRamValue);
        addDashboardMetric(metrics, "BATTERY LEVEL", batteryValue);
        addDashboardMetric(metrics, "FREE STORAGE", storageValue);

        contentContainer.addView(healthCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        healthCard.setOnClickListener(v -> showMemoryInformation());
    }

    private void addDashboardMetric(LinearLayout parent, String label, TextView value) {
        LinearLayout metric = new LinearLayout(this);
        metric.setOrientation(LinearLayout.VERTICAL);
        metric.setPadding(0, dp(4), 0, dp(7));
        TextView heading = createText(label, 9, MUTED, true);
        heading.setLetterSpacing(0.08f);
        metric.addView(heading);
        value.setSingleLine(true);
        value.setTextSize(16);
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        valueParams.topMargin = dp(2);
        metric.addView(value, valueParams);
        parent.addView(metric);
    }

        private View createIconTile(String icon, int iconColor, int size) {
        FrameLayout tile = new FrameLayout(this);
        tile.setBackground(roundedBackground(PANEL_LIGHT, 12, CYAN));

        TextView iconView = createText(icon, size >= 44 ? 25 : 21,
                iconColor, true);
        iconView.setGravity(Gravity.CENTER);

        tile.addView(iconView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        return tile;
    }

    // =========================================================
    // INFORMATION CARD
    // =========================================================

    private void buildMaintenanceShortcutCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(16), dp(14), dp(15), dp(14));
        card.setBackground(roundedBackground(PAITheme.PANEL_LIGHT, 18, PAITheme.CYAN));
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(16);

        card.addView(createIconTile("🚀", CYAN, 46),
                new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams detailsParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        detailsParams.leftMargin = dp(13);
        details.addView(createText("BOOST SYSTEM PERFORMANCE", 15, WHITE, true));
        TextView subtitle = createText("Clean and optimise your device safely", 11, MUTED, false);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleParams.topMargin = dp(4);
        details.addView(subtitle, subtitleParams);
        card.addView(details, detailsParams);
        card.addView(createText("›", 30, CYAN, true));
        card.setOnClickListener(v -> openTools());
        contentContainer.addView(card, params);
    }

        private void buildFeatureSection() {
        addSectionTitle("Device Tools", "Your essential management controls");

        LinearLayout rowOne = new LinearLayout(this);
        rowOne.setOrientation(LinearLayout.HORIZONTAL);
        rowOne.addView(createFeatureCard("🧹", "Junk Cleaner",
                "Scan shared device folders", CYAN, this::showJunkCleaner), weightedParams());
        rowOne.addView(createFeatureCard("▤", "Storage Manager",
                "Analyse and manage storage", PAITheme.ELECTRIC_BLUE,
                this::openAdvancedStorageManagement), weightedParams());
        contentContainer.addView(rowOne);

        LinearLayout rowTwo = new LinearLayout(this);
        rowTwo.setOrientation(LinearLayout.HORIZONTAL);
        rowTwo.addView(createFeatureCard("♨", "Thermal Guide",
                "Safe steps when your phone gets hot", CYAN,
                this::showThermalSafetyTips), weightedParams());
        rowTwo.addView(createFeatureCard("▥", "System Monitor",
                "Review live device readings", PAITheme.ELECTRIC_BLUE,
                this::openDeviceManager), weightedParams());
        LinearLayout.LayoutParams rowTwoParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowTwoParams.topMargin = dp(10);
        contentContainer.addView(rowTwo, rowTwoParams);

        LinearLayout rowThree = new LinearLayout(this);
        rowThree.setOrientation(LinearLayout.HORIZONTAL);
        rowThree.addView(createFeatureCard("◈", "Security Centre",
                "Privacy, biometrics and app permissions", CYAN,
                this::showSecurityCenter), weightedParams());
        rowThree.addView(createFeatureCard("⌁", "Battery Settings",
                "Open Android battery and power controls", PAITheme.ELECTRIC_BLUE,
                () -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS));
                    } catch (Exception exception) {
                        showMessage("Android battery settings could not be opened.");
                    }
                }), weightedParams());
        LinearLayout.LayoutParams rowThreeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowThreeParams.topMargin = dp(10);
        contentContainer.addView(rowThree, rowThreeParams);

        // Keep the in-app App Manager directly accessible from the home dashboard.
        // It lists installed user and system apps inside P AI instead of opening Android Settings.
        View appManagerCard = createFeatureCard(
                "▦", "App Manager",
                "Browse installed apps, real icons and app details inside P AI",
                CYAN, this::openAppManager);
        LinearLayout.LayoutParams appManagerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        appManagerParams.topMargin = dp(10);
        contentContainer.addView(appManagerCard, appManagerParams);

    }

        private View createFeatureCard(
            String icon,
            String title,
            String description,
            int iconColor,
            Runnable action
    ) {

        LinearLayout card = new LinearLayout(this);

        card.setOrientation(
                LinearLayout.VERTICAL
        );

        card.setGravity(Gravity.CENTER_VERTICAL);

        card.setPadding(
                dp(13),
                dp(16),
                dp(10),
                dp(16)
        );

        card.setBackground(
                roundedBackground(PANEL, 15, PANEL_LIGHT)
        );

        card.setClickable(true);

        card.setFocusable(true);

        card.addView(
                createIconTile(icon, iconColor, 44),
                new LinearLayout.LayoutParams(dp(44), dp(44))
        );

        TextView titleView = createText(
                title,
                13,
                WHITE,
                true
        );

        LinearLayout.LayoutParams titleParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        titleParams.topMargin = dp(11);

        card.addView(titleView, titleParams);

        TextView descriptionView = createText(
                description,
                10,
                MUTED,
                false
        );

        descriptionView.setMaxLines(2);

        LinearLayout.LayoutParams descriptionParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        descriptionParams.topMargin = dp(5);

        card.addView(
                descriptionView,
                descriptionParams
        );

        card.setOnClickListener(v -> action.run());

        return card;
    }

    // =========================================================
    // RECENT ACTIVITY
    // =========================================================

    private void showThermalSafetyTips() {
        showInformationDialog("THERMAL SAFETY GUIDE",
                "P AI can display Android-reported battery and device information, but it cannot directly cool the processor.\n\n"
                        + "If your phone becomes hot:\n"
                        + "• Pause demanding games or apps.\n"
                        + "• Disconnect the charger if charging is adding heat.\n"
                        + "• Keep the phone out of direct sunlight.\n"
                        + "• Let it cool naturally in a shaded, ventilated place.\n"
                        + "• Do not put it in a fridge or freezer.");
    }

    private void buildRecentActivitySection() {

        addSectionTitle(
                "System Status",
                "Current application status"
        );

        LinearLayout activityCard = new LinearLayout(this);

        activityCard.setOrientation(
                LinearLayout.HORIZONTAL
        );

        activityCard.setGravity(Gravity.CENTER_VERTICAL);

        activityCard.setPadding(
                dp(15),
                dp(16),
                dp(15),
                dp(16)
        );

        activityCard.setBackground(
                roundedBackground(PANEL, 15, CYAN)
        );

        activityCard.addView(
                createIconTile("◷", CYAN, 44),
                new LinearLayout.LayoutParams(dp(44), dp(44))
        );

        LinearLayout activityDetails = new LinearLayout(this);

        activityDetails.setOrientation(LinearLayout.VERTICAL);

        LinearLayout.LayoutParams detailsParams =
                new LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1
                );

        detailsParams.leftMargin = dp(13);

        TextView activity = createText(
                "P AI is ready",
                14,
                WHITE,
                true
        );

        activityDetails.addView(activity);

        TextView activityDescription = createText(
                "Your dashboard and device management tools are available.",
                11,
                MUTED,
                false
        );

        LinearLayout.LayoutParams activityParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        activityParams.topMargin = dp(5);

        activityDetails.addView(
                activityDescription,
                activityParams
        );

        activityCard.addView(activityDetails, detailsParams);

        TextView statusDot = createText(
                "●",
                13,
                GREEN,
                true
        );

        statusDot.setContentDescription("P AI Home ready");

        activityCard.addView(
                statusDot,
                new LinearLayout.LayoutParams(
                        dp(20),
                        dp(30)
                )
        );

        contentContainer.addView(activityCard);
    }

    // =========================================================
    // BOTTOM NAVIGATION
    // =========================================================

    private void buildBottomNavigation() {
        LinearLayout navigation = new LinearLayout(this);
        navigation.setOrientation(LinearLayout.HORIZONTAL);
        navigation.setGravity(Gravity.CENTER_VERTICAL);
        navigation.setBackground(PAITheme.createTechBarBackground());
        navigation.setPadding(dp(4), dp(8), dp(4), dp(8));

        addBottomItem(navigation, "⌂", "Home", true, this::showDashboard);
        addBottomItem(navigation, "◌", "Chat", false, this::openChat);
        addBottomItem(navigation, "◷", "History", false, this::openChatHistory);
        addBottomItem(navigation, "⬡", "Security", false, this::showSecurityCenter);
        addBottomItem(navigation, "⋯", "More", false, this::showNavigationDrawer);

        mainLayout.addView(navigation, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(66)));
    }

    private void openChatHistory() {
        try {
            Intent intent = new Intent();
            intent.setClassName(this, getPackageName() + ".ChatActivity");
            intent.putExtra("open_history", true);
            startActivity(intent);
        } catch (Exception exception) {
            showMessage("P AI conversation history could not be opened.");
        }
    }

    private void showSecurityCenter() {
        deviceManagerOpen = true;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(12), dp(14), dp(12));
        root.setBackground(PAITheme.createTechBackground());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        TextView back = createText("‹", 34, CYAN, true);
        back.setGravity(Gravity.CENTER);
        topBar.addView(back, new LinearLayout.LayoutParams(dp(42), dp(44)));
        back.setOnClickListener(view -> returnToDashboard());
        TextView miniShield = createText("🛡️", 24, CYAN, true);
        topBar.addView(miniShield, new LinearLayout.LayoutParams(dp(38), dp(38)));
        LinearLayout brandStack = new LinearLayout(this);
        brandStack.setOrientation(LinearLayout.VERTICAL);
        TextView brand = createText("P AI SECURITY CENTRE", 14, WHITE, true);
        TextView subtitle = createText("SMART DEVICE PROTECTION", 9, CYAN, true);
        brandStack.addView(brand);
        brandStack.addView(subtitle);
        topBar.addView(brandStack, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView version = createText("MANUAL", 9, CYAN, true);
        version.setPadding(dp(9), dp(6), dp(9), dp(6));
        version.setBackground(roundedBackground(Color.rgb(10, 56, 57), 20,
                Color.rgb(48, 180, 145)));
        topBar.addView(version);
        content.addView(topBar);

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(dp(14), dp(15), dp(14), dp(16));
        LinearLayout.LayoutParams heroParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        heroParams.topMargin = dp(12);
        hero.setBackground(roundedBackground(Color.rgb(5, 22, 49), 20, CYAN));

        TextView shield = createText("🛡️", 70, CYAN, true);
        shield.setGravity(Gravity.CENTER);
        hero.addView(shield, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(92)));

        TextView headline = createText("YOUR DEVICE. YOUR DEFENCE.", 16, WHITE, true);
        headline.setGravity(Gravity.CENTER);
        hero.addView(headline);

        TextView tagline = createText(
                "FILE SCANNING  •  APK INSPECTION  •  APP SECURITY",
                9, CYAN, true);
        tagline.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams taglineParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        taglineParams.topMargin = dp(6);
        hero.addView(tagline, taglineParams);

        TextView state = createText("●  READY — NO SCAN RUNNING", 11,
                Color.rgb(91, 224, 180), true);
        state.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stateParams.topMargin = dp(12);
        hero.addView(state, stateParams);
        content.addView(hero, heroParams);

        LinearLayout scanCard = new LinearLayout(this);
        scanCard.setOrientation(LinearLayout.HORIZONTAL);
        scanCard.setGravity(Gravity.CENTER_VERTICAL);
        scanCard.setPadding(dp(14), dp(13), dp(14), dp(13));
        scanCard.setBackground(roundedBackground(Color.rgb(8, 43, 78), 17,
                PAITheme.ELECTRIC_BLUE));
        LinearLayout scanText = new LinearLayout(this);
        scanText.setOrientation(LinearLayout.VERTICAL);
        TextView scanTitle = createText("⚡  START DEVICE SCAN", 14, WHITE, true);
        TextView scanDescription = createText(
                "Choose a folder and check files for known threats.", 10, MUTED, false);
        scanText.addView(scanTitle);
        LinearLayout.LayoutParams scanDescParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scanDescParams.topMargin = dp(4);
        scanText.addView(scanDescription, scanDescParams);
        scanCard.addView(scanText, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView arrow = createText("➜", 25, CYAN, true);
        scanCard.addView(arrow);
        LinearLayout.LayoutParams scanCardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scanCardParams.topMargin = dp(11);
        content.addView(scanCard, scanCardParams);
        scanCard.setClickable(true);
        scanCard.setFocusable(true);
        scanCard.setOnClickListener(view -> showAntivirusScanOptions());

        TextView toolsTitle = createText("SECURITY TOOLKIT", 12, WHITE, true);
        LinearLayout.LayoutParams toolsTitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        toolsTitleParams.topMargin = dp(17);
        toolsTitleParams.bottomMargin = dp(8);
        content.addView(toolsTitle, toolsTitleParams);

        LinearLayout rowOne = new LinearLayout(this);
        rowOne.setOrientation(LinearLayout.HORIZONTAL);
        rowOne.addView(createSecurityToolCard("📦", "APK INSPECTOR",
                "Inspect an APK file", CYAN,
                view -> openApkInspectionPicker()), securityToolWeight());
        rowOne.addView(createSecurityToolCard("📱", "APP AUDIT",
                "Review app permissions", PAITheme.ELECTRIC_BLUE,
                view -> showAppPermissionAudit()), securityToolWeight());
        content.addView(rowOne);

        LinearLayout rowTwo = new LinearLayout(this);
        rowTwo.setOrientation(LinearLayout.HORIZONTAL);
        rowTwo.addView(createSecurityToolCard("🔐", "PRIVACY GUARD",
                "Privacy and safety guidance", CYAN,
                view -> showPrivacyInformation()), securityToolWeight());
        rowTwo.addView(createSecurityToolCard("🧰", "SCAN GUIDE",
                "Understand scan coverage", PAITheme.ELECTRIC_BLUE,
                view -> showPrivacyInformation()), securityToolWeight());
        LinearLayout.LayoutParams rowTwoParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowTwoParams.topMargin = dp(8);
        content.addView(rowTwo, rowTwoParams);

        TextView statusTitle = createText("PROTECTION MODULES", 12, WHITE, true);
        LinearLayout.LayoutParams statusTitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusTitleParams.topMargin = dp(16);
        statusTitleParams.bottomMargin = dp(8);
        content.addView(statusTitle, statusTitleParams);

        LinearLayout statusPanel = new LinearLayout(this);
        statusPanel.setOrientation(LinearLayout.VERTICAL);
        statusPanel.setPadding(dp(12), dp(10), dp(12), dp(10));
        statusPanel.setBackground(roundedBackground(Color.rgb(8, 27, 53), 15,
                Color.rgb(36, 91, 145)));
        addSecurityStatusLine(statusPanel, "✓", "Manual file scanning", "READY");
        addSecurityStatusLine(statusPanel, "✓", "APK metadata inspection", "READY");
        addSecurityStatusLine(statusPanel, "✓", "Installed-app permission audit", "READY");
        addSecurityStatusLine(statusPanel, "!", "Always-on real-time protection",
                "NOT ENABLED");
        content.addView(statusPanel);

        TextView note = createText(
                "SCAN SCOPE: P AI checks only folders you select and files it can access. Android-protected system and app-private areas are not scanned. A scan with no known match does not certify a file as safe. Keep Google Play Protect enabled.",
                10, MUTED, false);
        note.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noteParams.topMargin = dp(11);
        content.addView(note);

        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private LinearLayout.LayoutParams securityToolWeight() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.leftMargin = dp(4);
        params.rightMargin = dp(4);
        return params;
    }

    private LinearLayout createSecurityToolCard(String iconText, String title,
                                                String description, int accent,
                                                View.OnClickListener listener) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(9), dp(11), dp(9), dp(10));
        card.setBackground(roundedBackground(Color.rgb(9, 29, 58), 15, accent));
        TextView icon = createText(iconText, 31, accent, true);
        icon.setGravity(Gravity.CENTER);
        card.addView(icon, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        TextView name = createText(title, 10, WHITE, true);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = dp(6);
        card.addView(name, nameParams);
        TextView detail = createText(description, 9, MUTED, false);
        detail.setGravity(Gravity.CENTER);
        detail.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = dp(5);
        card.addView(detail, detailParams);
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(listener);
        return card;
    }

    private void addSecurityStatusLine(LinearLayout parent, String symbol,
                                       String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView marker = createText(symbol, 13,
                "!".equals(symbol) ? Color.rgb(255, 190, 80) : Color.rgb(91, 224, 180),
                true);
        row.addView(marker, new LinearLayout.LayoutParams(dp(22),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView name = createText(label, 10, WHITE, false);
        row.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView status = createText(value, 9,
                "Not enabled".equals(value) ? Color.rgb(255, 190, 80) : CYAN, true);
        row.addView(status);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.topMargin = dp(5);
        rowParams.bottomMargin = dp(5);
        parent.addView(row, rowParams);
    }

    /**
     * Audits granted sensitive permissions for launchable apps visible to this app.
     * Android package-visibility rules mean this is not a whole-device malware scan.
     * This audit is read-only: it does not change permissions or uninstall apps.
     */
    private void showAppPermissionAudit() {
        try {
            Intent launcherIntent = new Intent(Intent.ACTION_MAIN);
            launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<android.content.pm.ResolveInfo> launchableApps =
                    getPackageManager().queryIntentActivities(launcherIntent, 0);

            Set<String> auditedPackages = new HashSet<>();
            StringBuilder findings = new StringBuilder();
            int appsChecked = 0;
            int appsWithSensitiveAccess = 0;

            for (android.content.pm.ResolveInfo resolveInfo : launchableApps) {
                if (resolveInfo.activityInfo == null) continue;
                String packageName = resolveInfo.activityInfo.packageName;
                if (!auditedPackages.add(packageName)) continue;

                try {
                    android.content.pm.PackageInfo packageInfo =
                            getPackageManager().getPackageInfo(
                                    packageName, PackageManager.GET_PERMISSIONS);
                    appsChecked++;

                    String[] requested = packageInfo.requestedPermissions;
                    int[] flags = packageInfo.requestedPermissionsFlags;
                    if (requested == null || flags == null) continue;

                    ArrayList<String> grantedSensitive = new ArrayList<>();
                    Set<String> grantedPermissionNames = new HashSet<>();
                    for (int i = 0; i < requested.length; i++) {
                        if (i >= flags.length
                                || (flags[i] & android.content.pm.PackageInfo.REQUESTED_PERMISSION_GRANTED) == 0) {
                            continue;
                        }
                        String permission = requested[i];
                        if (isSensitiveRuntimePermission(permission)) {
                            grantedSensitive.add(permissionLabel(permission));
                            grantedPermissionNames.add(permission);
                        }
                    }

                    if (!grantedSensitive.isEmpty()) {
                        appsWithSensitiveAccess++;
                        String appName = resolveInfo.loadLabel(getPackageManager()).toString();
                        findings.append("• ").append(appName).append("\n  ")
                                .append(android.text.TextUtils.join(", ", grantedSensitive))
                                .append("\n")
                                .append(buildPermissionRiskAssessment(grantedPermissionNames))
                                .append("\n\n");
                    }
                } catch (PackageManager.NameNotFoundException ignored) {
                    // An app may be removed while the audit is running.
                } catch (RuntimeException ignored) {
                    // Skip packages Android does not allow this app to inspect.
                }
            }

            StringBuilder report = new StringBuilder();
            report.append("READ-ONLY PERMISSION AUDIT\n\n")
                    .append("Launchable apps checked: ").append(appsChecked).append("\n")
                    .append("Apps with granted sensitive permissions: ")
                    .append(appsWithSensitiveAccess).append("\n\n");

            if (findings.length() == 0) {
                report.append("No granted sensitive permissions were identified in the apps Android allowed P AI to inspect.");
            } else {
                report.append("GRANTED SENSITIVE PERMISSIONS\n\n").append(findings);
            }

            report.append("\nThis is a permission review, not a malware scan. Android may hide some installed packages from third-party apps. Review whether each permission is appropriate for that app. P AI has not changed any settings.");
            showInformationDialog("P AI APP SECURITY AUDIT", report.toString());
        } catch (Exception exception) {
            showMessage("The app permission audit could not be completed. Please try again.");
        }
    }

    private boolean isSensitiveRuntimePermission(String permission) {
        return permission != null && (
                permission.equals(Manifest.permission.CAMERA)
                || permission.equals(Manifest.permission.RECORD_AUDIO)
                || permission.equals(Manifest.permission.ACCESS_FINE_LOCATION)
                || permission.equals(Manifest.permission.ACCESS_COARSE_LOCATION)
                || permission.equals(Manifest.permission.READ_CONTACTS)
                || permission.equals(Manifest.permission.WRITE_CONTACTS)
                || permission.equals(Manifest.permission.READ_CALL_LOG)
                || permission.equals(Manifest.permission.WRITE_CALL_LOG)
                || permission.equals(Manifest.permission.CALL_PHONE)
                || permission.equals(Manifest.permission.READ_SMS)
                || permission.equals(Manifest.permission.SEND_SMS)
                || permission.equals(Manifest.permission.RECEIVE_SMS)
                || permission.equals(Manifest.permission.READ_CALENDAR)
                || permission.equals(Manifest.permission.WRITE_CALENDAR)
                || permission.equals(Manifest.permission.BODY_SENSORS)
                || permission.equals("android.permission.BLUETOOTH_SCAN")
                || permission.equals("android.permission.BLUETOOTH_CONNECT"));
    }

    private String permissionLabel(String permission) {
        if (permission.contains("CAMERA")) return "Camera";
        if (permission.contains("RECORD_AUDIO")) return "Microphone";
        if (permission.contains("LOCATION")) return "Location";
        if (permission.contains("CONTACTS")) return "Contacts";
        if (permission.contains("CALL_LOG") || permission.contains("CALL_PHONE")) return "Calls";
        if (permission.contains("SMS")) return "SMS";
        if (permission.contains("CALENDAR")) return "Calendar";
        if (permission.contains("BODY_SENSORS")) return "Body sensors";
        if (permission.contains("BLUETOOTH")) return "Nearby devices";
        return permission;
    }

    /**
     * Flags combinations that deserve a human review. These are heuristics only:
     * requested permissions do not prove misuse, malware or harmful behaviour.
     */
    private String buildPermissionRiskAssessment(Set<String> permissions) {
        if (permissions == null || permissions.isEmpty()) {
            return "LOW SIGNAL — No permissions in P AI's sensitive-permission review list were identified. This does not certify the app as safe.";
        }

        boolean location = permissions.contains(Manifest.permission.ACCESS_FINE_LOCATION)
                || permissions.contains(Manifest.permission.ACCESS_COARSE_LOCATION);
        boolean camera = permissions.contains(Manifest.permission.CAMERA);
        boolean microphone = permissions.contains(Manifest.permission.RECORD_AUDIO);
        boolean contacts = permissions.contains(Manifest.permission.READ_CONTACTS)
                || permissions.contains(Manifest.permission.WRITE_CONTACTS);
        boolean sms = permissions.contains(Manifest.permission.READ_SMS)
                || permissions.contains(Manifest.permission.SEND_SMS)
                || permissions.contains(Manifest.permission.RECEIVE_SMS);
        boolean callData = permissions.contains(Manifest.permission.READ_CALL_LOG)
                || permissions.contains(Manifest.permission.WRITE_CALL_LOG)
                || permissions.contains(Manifest.permission.CALL_PHONE);

        int categories = 0;
        if (location) categories++;
        if (camera) categories++;
        if (microphone) categories++;
        if (contacts) categories++;
        if (sms) categories++;
        if (callData) categories++;
        if (permissions.contains(Manifest.permission.READ_CALENDAR)
                || permissions.contains(Manifest.permission.WRITE_CALENDAR)) categories++;
        if (permissions.contains(Manifest.permission.BODY_SENSORS)) categories++;
        if (permissions.contains("android.permission.BLUETOOTH_SCAN")
                || permissions.contains("android.permission.BLUETOOTH_CONNECT")) categories++;

        ArrayList<String> flags = new ArrayList<>();
        if (sms && (contacts || callData)) {
            flags.add("HIGHER REVIEW PRIORITY — SMS access is combined with contacts or call-related access.");
        }
        if (location && (camera || microphone)) {
            flags.add("REVIEW — Location is combined with camera or microphone access.");
        }
        if (contacts && callData) {
            flags.add("REVIEW — Contacts are combined with call-related access.");
        }
        if (categories >= 4) {
            flags.add("BROAD ACCESS — Sensitive permissions span " + categories + " categories; check whether every category is needed.");
        }

        if (flags.isEmpty()) {
            return "NO COMBINATION FLAG — No high-priority combination from P AI's current rules was identified. Review each permission against the app's purpose.";
        }

        StringBuilder result = new StringBuilder();
        for (String flag : flags) {
            result.append("• ").append(flag).append("\n");
        }
        result.append("These are review prompts, not a malware verdict. Legitimate apps may need these permissions for their features.");
        return result.toString();
    }

    private void addBottomItem(
            LinearLayout parent,
            String icon,
            String label,
            boolean selected,
            Runnable action
    ) {

        LinearLayout item = new LinearLayout(this);

        item.setOrientation(
                LinearLayout.VERTICAL
        );

        item.setGravity(Gravity.CENTER);

        TextView iconView = createText(
                icon,
                22,
                selected ? CYAN : MUTED,
                true
        );

        TextView labelView = createText(
                label,
                10,
                selected ? CYAN : MUTED,
                true
        );

        item.addView(iconView);

        LinearLayout.LayoutParams labelParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        labelParams.topMargin = dp(3);

        item.addView(labelView, labelParams);

        item.setOnClickListener(v -> action.run());

        parent.addView(
                item,
                new LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        1
                )
        );
    }

    // =========================================================
    // NAVIGATION DRAWER
    // =========================================================

    private void showNavigationDrawer() {
        final String[] menuItems = {
                "Home", "App Manager", "Device Manager", "Storage Manager", "Tools",
                "Account Settings", "Preferences", "Update Manager", "Help and About", "Log Out"
        };

        LinearLayout drawer = new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setPadding(dp(18), dp(22), dp(18), dp(15));
        drawer.setBackground(PAITheme.createTechBackground());

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.p_ai_launcher);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(dp(90), dp(90));
        logoParams.gravity = Gravity.CENTER_HORIZONTAL;
        drawer.addView(logo, logoParams);

        TextView heading = createText("P AI SYSTEM MANAGER", 17, WHITE, true);
        heading.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headingParams.topMargin = dp(7);
        headingParams.bottomMargin = dp(18);
        drawer.addView(heading, headingParams);

        AlertDialog dialog = new AlertDialog.Builder(this).create();
        for (int i = 0; i < menuItems.length; i++) {
            final int selectedIndex = i;
            boolean isLogoutItem = selectedIndex == menuItems.length - 1;
            TextView item = createText(menuItems[i], 14,
                    isLogoutItem ? PAITheme.DANGER : WHITE, i == 0 || isLogoutItem);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(14), dp(13), dp(10), dp(13));
            item.setBackground(roundedBackground(
                    isLogoutItem ? PAITheme.DANGER_PANEL : PANEL, 12,
                    isLogoutItem ? Color.rgb(255, 125, 135) : PAITheme.ELECTRIC_BLUE));
            LinearLayout.LayoutParams itemParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            itemParams.bottomMargin = dp(7);
            drawer.addView(item, itemParams);
            item.setOnClickListener(v -> {
                dialog.dismiss();
                handleDrawerSelection(selectedIndex);
            });
        }

        ScrollView scroll = new ScrollView(this);
        scroll.addView(drawer);
        dialog.setView(scroll, dp(12), dp(8), dp(12), dp(8));
        dialog.show();
        PAITheme.styleDialog(dialog, false);
    }

        private void handleDrawerSelection(int position) {
        switch (position) {
            case 0: showDashboard(); break;
            case 1: openAppManager(); break;
            case 2: openDeviceManager(); break;
            case 3: openAdvancedStorageManagement(); break;
            case 4: openTools(); break;
            case 5: openAccountSettings(); break;
            case 6: openPreferences(); break;
            case 7: UpdateManager.checkForUpdates(this); break;
            case 8: showHelpAndAbout(); break;
            case 9: showLogoutNotice(); break;
            default: break;
        }
    }

    private void showDashboard() {
        // The Home destination must restore the actual dashboard, not only show a toast.
        returnToDashboard();
    }

    // =========================================================
    // CHAT NAVIGATION
    // =========================================================

    private void openChat() {

        try {

            Intent intent = new Intent();

            intent.setClassName(
                    this,
                    getPackageName() + ".ChatActivity"
            );

            startActivity(intent);

        } catch (Exception e) {

            Toast.makeText(
                    this,
                    "P AI Chat could not be opened. Please try again.",
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    // =========================================================
    // APP MANAGER
    // =========================================================

    private void openAppManager() {
        deviceManagerOpen = true;
        try {
            final PackageManager packageManager = getPackageManager();
            final ArrayList<android.content.pm.ApplicationInfo> installedApps =
                    new ArrayList<>(packageManager.getInstalledApplications(
                            PackageManager.GET_META_DATA));
            Collections.sort(installedApps, (first, second) ->
                    String.CASE_INSENSITIVE_ORDER.compare(
                            first.loadLabel(packageManager).toString(),
                            second.loadLabel(packageManager).toString()));

            LinearLayout root = new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setBackground(PAITheme.createTechBackground());

            LinearLayout header = new LinearLayout(this);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(dp(16), dp(12), dp(16), dp(12));
            header.setBackground(PAITheme.createTechBarBackground());

            TextView back = createText("‹", 32, CYAN, true);
            back.setGravity(Gravity.CENTER);
            header.addView(back, new LinearLayout.LayoutParams(dp(42), dp(46)));
            back.setOnClickListener(v -> returnToDashboard());

            LinearLayout heading = new LinearLayout(this);
            heading.setOrientation(LinearLayout.VERTICAL);
            TextView title = createText("P AI APP MANAGER", 17, WHITE, true);
            TextView subtitle = createText("INSTALLED APPLICATIONS", 10, CYAN, true);
            heading.addView(title);
            heading.addView(subtitle);
            header.addView(heading, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            root.addView(header);

            View divider = new View(this);
            divider.setBackgroundColor(BLUE);
            root.addView(divider, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

            LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(15), dp(14), dp(15), dp(14));
            root.addView(body, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

            TextView count = createText("", 12, MUTED, false);
            body.addView(count);

            android.widget.EditText search = new android.widget.EditText(this);
            search.setSingleLine(true);
            search.setTextSize(14);
            search.setTextColor(WHITE);
            search.setHintTextColor(MUTED);
            search.setHint("Search app name or package");
            search.setPadding(dp(13), dp(8), dp(13), dp(8));
            search.setBackground(roundedBackground(PANEL_LIGHT, 12, CYAN));
            LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            searchParams.topMargin = dp(12);
            body.addView(search, searchParams);

            LinearLayout filters = new LinearLayout(this);
            filters.setOrientation(LinearLayout.HORIZONTAL);
            filters.setGravity(Gravity.CENTER);
            filters.setPadding(0, dp(10), 0, dp(10));
            body.addView(filters);

            ScrollView scroll = new ScrollView(this);
            scroll.setFillViewport(false);
            scroll.setVerticalScrollBarEnabled(false);
            LinearLayout appList = new LinearLayout(this);
            appList.setOrientation(LinearLayout.VERTICAL);
            scroll.addView(appList);
            body.addView(scroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

            final String[] category = {"ALL"};
            final String[] query = {""};

            Runnable renderApps = () -> {
                appList.removeAllViews();
                int shown = 0;
                for (android.content.pm.ApplicationInfo app : installedApps) {
                    boolean systemApp = (app.flags
                            & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                            || (app.flags
                            & android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
                    if ("SYSTEM".equals(category[0]) && !systemApp) continue;
                    if ("USER".equals(category[0]) && systemApp) continue;

                    String appName;
                    try {
                        appName = app.loadLabel(packageManager).toString();
                    } catch (Exception ignored) {
                        appName = app.packageName;
                    }
                    String lowerQuery = query[0].toLowerCase(java.util.Locale.ROOT);
                    if (!appName.toLowerCase(java.util.Locale.ROOT).contains(lowerQuery)
                            && !app.packageName.toLowerCase(java.util.Locale.ROOT)
                            .contains(lowerQuery)) continue;

                    shown++;
                    LinearLayout row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(11), dp(10), dp(11), dp(10));
                    row.setBackground(roundedBackground(PANEL, 12, PANEL_LIGHT));
                    LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rowParams.bottomMargin = dp(8);
                    appList.addView(row, rowParams);

                    ImageView icon = new ImageView(this);
                    icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    try {
                        icon.setImageDrawable(app.loadIcon(packageManager));
                    } catch (Exception ignored) {
                        icon.setImageResource(android.R.drawable.sym_def_app_icon);
                    }
                    row.addView(icon, new LinearLayout.LayoutParams(dp(46), dp(46)));

                    LinearLayout labels = new LinearLayout(this);
                    labels.setOrientation(LinearLayout.VERTICAL);
                    labels.setPadding(dp(11), 0, dp(7), 0);
                    TextView name = createText(appName, 14, WHITE, true);
                    TextView type = createText(
                            (systemApp ? "SYSTEM APP" : "USER APP") + "  •  "
                                    + app.packageName, 9, MUTED, false);
                    type.setMaxLines(2);
                    type.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    labels.addView(name);
                    labels.addView(type);
                    row.addView(labels, new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                    TextView arrow = createText("›", 25, CYAN, true);
                    row.addView(arrow);

                    final String selectedName = appName;
                    final String selectedPackage = app.packageName;
                    row.setOnClickListener(v ->
                            showInAppApplicationActions(selectedName, selectedPackage));
                }
                count.setText(shown + " applications shown  •  "
                        + installedApps.size() + " detected");
                if (shown == 0) {
                    TextView empty = createText("No applications match this search.",
                            13, MUTED, false);
                    empty.setGravity(Gravity.CENTER);
                    empty.setPadding(0, dp(35), 0, dp(35));
                    appList.addView(empty);
                }
            };

            String[] filterNames = {"ALL", "USER", "SYSTEM"};
            for (String filter : filterNames) {
                TextView chip = createText(filter, 10, WHITE, true);
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(dp(12), dp(9), dp(12), dp(9));
                chip.setBackground(roundedBackground(PANEL_LIGHT, 18, CYAN));
                LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
                chipParams.setMargins(dp(3), 0, dp(3), 0);
                filters.addView(chip, chipParams);
                chip.setOnClickListener(v -> {
                    category[0] = filter;
                    for (int i = 0; i < filters.getChildCount(); i++) {
                        TextView item = (TextView) filters.getChildAt(i);
                        String label = item.getText().toString();
                        item.setTextColor(label.equals(filter) ? CYAN : WHITE);
                    }
                    renderApps.run();
                });
            }

            search.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
                @Override public void onTextChanged(CharSequence s, int st, int before, int count) {
                    query[0] = s.toString().trim();
                    renderApps.run();
                }
                @Override public void afterTextChanged(android.text.Editable s) { }
            });

            TextView note = createText(
                    "App icons and labels are read from Android. App details stay inside P AI. "
                            + "Android may restrict access to certain protected system packages.",
                    10, MUTED, false);
            note.setPadding(dp(2), dp(10), dp(2), 0);
            body.addView(note);

            setContentView(root);
            renderApps.run();
        } catch (Exception error) {
            Log.e("PAI_APP_MANAGER", "Unable to load installed applications", error);
            showMessage("P AI could not load the installed applications.");
        }
    }

    private void showInAppApplicationActions(String appName, String packageName) {
        String[] actions = {"OPEN APPLICATION", "VIEW DETAILS", "CLOSE"};
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(appName)
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        Intent launch = getPackageManager().getLaunchIntentForPackage(packageName);
                        if (launch == null) {
                            showMessage("This application has no launchable screen.");
                        } else {
                            try {
                                startActivity(launch);
                            } catch (Exception error) {
                                showMessage("This application could not be opened.");
                            }
                        }
                    } else if (which == 1) {
                        showInAppApplicationDetails(appName, packageName);
                    }
                })
                .setNegativeButton("Back", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, false);
    }

    private void showInAppApplicationDetails(String appName, String packageName) {
        try {
            android.content.pm.PackageInfo info =
                    getPackageManager().getPackageInfo(packageName, 0);
            long versionCode = Build.VERSION.SDK_INT >= 28
                    ? info.getLongVersionCode() : info.versionCode;
            long apkBytes = 0L;
            if (info.applicationInfo != null) {
                if (info.applicationInfo.sourceDir != null) {
                    java.io.File baseApk = new java.io.File(info.applicationInfo.sourceDir);
                    if (baseApk.isFile()) apkBytes += baseApk.length();
                }
                String[] splitDirs = info.applicationInfo.splitSourceDirs;
                if (splitDirs != null) {
                    for (String splitPath : splitDirs) {
                        if (splitPath == null) continue;
                        java.io.File splitApk = new java.io.File(splitPath);
                        if (splitApk.isFile()) apkBytes += splitApk.length();
                    }
                }
            }
            boolean systemApp = info.applicationInfo != null
                    && ((info.applicationInfo.flags
                    & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                    || (info.applicationInfo.flags
                    & android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0);
            String details = "Application: " + appName
                    + "\\nPackage: " + packageName
                    + "\\nType: " + (systemApp ? "Preinstalled / system" : "User-installed")
                    + "\\nVersion: " + (info.versionName == null ? "Not provided" : info.versionName)
                    + "\\nVersion code: " + versionCode
                    + "\\nInstalled APK files (base + splits): " + formatStorage(apkBytes)
                    + "\\nInstalled: " + android.text.format.DateFormat.format(
                    "dd MMM yyyy, HH:mm", info.firstInstallTime)
                    + "\\nLast updated: " + android.text.format.DateFormat.format(
                    "dd MMM yyyy, HH:mm", info.lastUpdateTime)
                    + "\\n\\nStorage note: This is the combined size of accessible installed APK "
                    + "files only. It is not the app's full storage use or private data/cache size; "
                    + "Android restricts access to those figures for other apps.";
            AlertDialog detailsDialog = new AlertDialog.Builder(this)
                    .setTitle("APPLICATION DETAILS")
                    .setMessage(details)
                    .setPositiveButton("Close", null)
                    .create();
            detailsDialog.show();
            PAITheme.styleDialog(detailsDialog, false);
        } catch (Exception error) {
            showMessage("Application details could not be read.");
        }
    }

    private void showAppManagementActions(String appName, String packageName) {
        final String[] choices = packageName.equals(getPackageName())
                ? new String[] {"Open application", "Application details", "Clear P AI cache"}
                : new String[] {"Open application", "Application details", "Clear cache instructions", "Uninstall application"};

        AlertDialog actions = new AlertDialog.Builder(this)
                .setTitle(appName)
                .setItems(choices, (dialog, which) -> {
                    if (which == 0) {
                        Intent launchIntent = getPackageManager()
                                .getLaunchIntentForPackage(packageName);
                        if (launchIntent != null) {
                            try {
                                startActivity(launchIntent);
                            } catch (Exception e) {
                                showMessage("This application could not be opened.");
                            }
                        } else {
                            showMessage("No launch activity is available for this app.");
                        }
                    } else if (which == 1) {
                        showApplicationDetails(appName, packageName);
                    } else if (packageName.equals(getPackageName())) {
                        new AlertDialog.Builder(this)
                                .setTitle("Clear P AI cache?")
                                .setMessage("Only temporary cache files will be removed. Your account and saved conversations are not intentionally deleted.")
                                .setPositiveButton("Clear Cache", (confirmDialog, confirm) ->
                                        clearOwnApplicationCache())
                                .setNegativeButton("Cancel", null)
                                .show();
                    } else if (which == 2) {
                        showMessage("Android controls cache removal for other apps. Open App Info, choose Storage, then Clear cache.");
                        openApplicationSettings(packageName);
                    } else if (which == 3) {
                        requestApplicationUninstall(appName, packageName);
                    }
                })
                .setNegativeButton("Back", null)
                .create();
        actions.show();
        PAITheme.styleDialog(actions, false);
    }

    private void showApplicationDetails(String appName, String packageName) {
        try {
            android.content.pm.PackageInfo info =
                    getPackageManager().getPackageInfo(packageName, 0);
            String version = info.versionName == null ? "Not provided" : info.versionName;
            long versionCode = Build.VERSION.SDK_INT >= 28
                    ? info.getLongVersionCode() : info.versionCode;
            String installed = android.text.format.DateFormat.format(
                    "dd MMM yyyy, HH:mm", info.firstInstallTime).toString();
            String updated = android.text.format.DateFormat.format(
                    "dd MMM yyyy, HH:mm", info.lastUpdateTime).toString();

            String details = "Application: " + appName
                    + "\nPackage: " + packageName
                    + "\nVersion: " + version
                    + "\nVersion code: " + versionCode
                    + "\nInstalled: " + installed
                    + "\nLast updated: " + updated
                    + "\nSystem application: "
                    + ((info.applicationInfo.flags
                    & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0 ? "Yes" : "No");

            AlertDialog detailDialog = new AlertDialog.Builder(this)
                    .setTitle("APPLICATION DETAILS")
                    .setMessage(details)
                    .setPositiveButton("Open App Info", (dialog, which) ->
                            openApplicationSettings(packageName))
                    .setNegativeButton("Close", null)
                    .create();
            detailDialog.show();
            PAITheme.styleDialog(detailDialog, false);
        } catch (Exception e) {
            showMessage("Application details could not be read.");
        }
    }

    private void requestApplicationUninstall(String appName, String packageName) {
        if (packageName.equals(getPackageName())) {
            showMessage("P AI cannot uninstall itself from inside its own App Manager.");
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("Uninstall " + appName + "?")
                .setMessage("Android will show its official uninstall confirmation. System and protected apps may not be removable.")
                .setPositiveButton("Continue", (dialog, which) -> {
                    try {
                        Intent uninstall = new Intent(Intent.ACTION_DELETE,
                                android.net.Uri.parse("package:" + packageName));
                        startActivity(uninstall);
                    } catch (Exception e) {
                        showMessage("Android does not allow this application to be uninstalled here.");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openApplicationSettings(String packageName) {
        try {
            Intent infoIntent = new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:" + packageName)
            );
            startActivity(infoIntent);
        } catch (Exception e) {
            showMessage("Application settings are unavailable.");
        }
    }

    private interface MaintenanceTask {
        String execute() throws Exception;
    }

    /**
     * Shared animated interaction for maintenance actions. The animation is a
     * visual progress cue; the task result is always based on the real operation.
     */
    private void showAnimatedMaintenanceTool(String title, String iconText,
                                               String description, String actionLabel,
                                               boolean sweepMotion,
                                               MaintenanceTask task) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(dp(22), dp(18), dp(22), dp(18));
        panel.setBackground(roundedBackground(PANEL, 18, CYAN));

        TextView icon = createText(iconText, 64, CYAN, true);
        icon.setGravity(Gravity.CENTER);
        panel.addView(icon, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(112)));

        TextView detail = createText(description, 12, WHITE, false);
        detail.setGravity(Gravity.CENTER);
        detail.setLineSpacing(dp(3), 1.0f);
        panel.addView(detail);

        ProgressBar progress = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(5));
        progressParams.topMargin = dp(18);
        panel.addView(progress, progressParams);

        TextView status = createText("Ready when you are.", 12, MUTED, false);
        status.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = dp(12);
        panel.addView(status, statusParams);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(panel)
                .setPositiveButton(actionLabel, null)
                .setNegativeButton("CLOSE", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, false);

        final boolean[] running = {false};
        final boolean[] completed = {false};
        final ObjectAnimator[] animator = {null};
        dialog.setOnDismissListener(ignored -> {
            if (animator[0] != null) animator[0].cancel();
        });

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (completed[0]) {
                dialog.dismiss();
                return;
            }
            if (running[0]) return;
            running[0] = true;
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            status.setText("P AI is working. Please wait…");
            progress.setVisibility(View.VISIBLE);
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);

            if ("🧹".equals(iconText)) {
                animator[0] = ObjectAnimator.ofFloat(icon, View.ROTATION,
                        -28f, 28f, -28f);
                animator[0].setDuration(420L);
            } else if ("🚀".equals(iconText)) {
                animator[0] = ObjectAnimator.ofFloat(icon, View.TRANSLATION_Y,
                        0f, -dp(22), 0f);
                animator[0].setDuration(650L);
            } else {
                animator[0] = ObjectAnimator.ofFloat(icon, View.ROTATION,
                        0f, 360f);
                animator[0].setDuration(900L);
                animator[0].setInterpolator(new LinearInterpolator());
            }
            animator[0].setRepeatCount(ValueAnimator.INFINITE);
            animator[0].start();

            new android.os.Handler(getMainLooper()).postDelayed(() ->
                    new Thread(() -> {
                        String result;
                        try {
                            result = task.execute();
                        } catch (Exception exception) {
                            android.util.Log.e("PAI_MAINTENANCE",
                                    "Maintenance action failed: " + title, exception);
                            result = "P AI could not complete this operation. Please try again.";
                        }
                        final String finalResult = result;
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            if (animator[0] != null) animator[0].cancel();
                            icon.setRotation(0f);
                            icon.setTranslationY(0f);
                            progress.setVisibility(View.GONE);
                            detail.setText(finalResult);
                            status.setText("Operation finished — review the actual result above.");
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText("DONE");
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                            completed[0] = true;
                            running[0] = false;
                        });
                    }, "PAI-Maintenance-Action").start(), 1800L);
        });
    }

    private void showJunkCleaner() {
        long ownCache = getDirectorySize(getCacheDir());
        if (getExternalCacheDir() != null) ownCache += getDirectorySize(getExternalCacheDir());

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(22), dp(24), dp(22), dp(20));
        page.setBackgroundColor(Color.rgb(5, 16, 39));

        TextView logo = createText("P AI", 34, WHITE, true);
        logo.setGravity(Gravity.CENTER);
        page.addView(logo, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        TextView title = createText("JUNK CLEANER", 21, CYAN, true);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.topMargin = dp(6);
        page.addView(title, titleParams);

        TextView subtitle = createText(
                "Find clearly temporary files in storage you choose. Review every item before anything is deleted.",
                13, MUTED, false);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleParams.topMargin = dp(10);
        page.addView(subtitle, subtitleParams);

        LinearLayout cacheCard = new LinearLayout(this);
        cacheCard.setOrientation(LinearLayout.VERTICAL);
        cacheCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        cacheCard.setBackground(roundedBackground(PANEL, 18, CYAN));
        LinearLayout.LayoutParams cacheCardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cacheCardParams.topMargin = dp(24);
        page.addView(cacheCard, cacheCardParams);

        cacheCard.addView(createText("P AI APP CACHE", 12, MUTED, true));
        TextView cacheValue = createText(formatStorage(ownCache), 25, WHITE, true);
        LinearLayout.LayoutParams cacheValueParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cacheValueParams.topMargin = dp(5);
        cacheCard.addView(cacheValue, cacheValueParams);
        cacheCard.addView(createText(
                "Cache belonging to P AI only. Other apps' private caches are protected by Android.",
                11, MUTED, false));

        TextView scanInfo = createText(
                "Choose a shared-storage folder to scan. P AI will never delete files during the scan.",
                13, WHITE, false);
        scanInfo.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        infoParams.topMargin = dp(22);
        page.addView(scanInfo, infoParams);

        android.widget.Button scanButton = new android.widget.Button(this);
        scanButton.setText("START SMART SCAN");
        scanButton.setTextColor(Color.WHITE);
        scanButton.setAllCaps(false);
        scanButton.setBackground(roundedBackground(Color.rgb(0, 105, 235), 28, CYAN));
        LinearLayout.LayoutParams scanParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        scanParams.topMargin = dp(20);
        page.addView(scanButton, scanParams);

        android.widget.Button storageButton = new android.widget.Button(this);
        storageButton.setText("OPEN ANDROID STORAGE");
        storageButton.setAllCaps(false);
        storageButton.setTextColor(CYAN);
        storageButton.setBackground(roundedBackground(PANEL, 28, CYAN));
        LinearLayout.LayoutParams storageParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        storageParams.topMargin = dp(12);
        page.addView(storageButton, storageParams);

        android.widget.Button closeButton = new android.widget.Button(this);
        closeButton.setText("CLOSE");
        closeButton.setAllCaps(false);
        closeButton.setTextColor(MUTED);
        closeButton.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        closeParams.topMargin = dp(8);
        page.addView(closeButton, closeParams);

        AlertDialog dialog = new AlertDialog.Builder(this).setView(page).create();
        dialog.setOnShowListener(ignored -> {
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                dialog.getWindow().setLayout(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT);
            }
        });
        scanButton.setOnClickListener(view -> {
            dialog.dismiss();
            openJunkCleanerPicker();
        });
        storageButton.setOnClickListener(view -> openAndroidStorageSettings());
        closeButton.setOnClickListener(view -> dialog.dismiss());
        dialog.show();
        PAITheme.styleDialog(dialog, false);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
        }
    }

    private void openJunkCleanerPicker() {
        try {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(picker, REQUEST_JUNK_CLEANER_TREE);
        } catch (Exception exception) {
            showMessage("Android's secure folder picker could not be opened.");
            Log.e("PAI_JUNK_CLEANER", "Folder picker unavailable.", exception);
        }
    }

    private void startJunkScan(Intent data) {
        Uri treeUri = data.getData();
        if (treeUri == null) {
            showMessage("No folder was selected. Please choose a folder and try again.");
            return;
        }
        int flags = data.getFlags()
                & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try {
            getContentResolver().takePersistableUriPermission(treeUri, flags);
        } catch (Exception exception) {
            Log.w("PAI_JUNK_CLEANER", "Using temporary folder permission.", exception);
        }

        LinearLayout scanPanel = new LinearLayout(this);
        scanPanel.setOrientation(LinearLayout.VERTICAL);
        scanPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        scanPanel.setPadding(dp(24), dp(28), dp(24), dp(28));
        scanPanel.setBackgroundColor(Color.rgb(5, 16, 39));

        TextView logo = createText("P AI", 32, WHITE, true);
        logo.setGravity(Gravity.CENTER);
        scanPanel.addView(logo, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));
        TextView broom = createText("🧹", 66, CYAN, true);
        broom.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams broomParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(132));
        broomParams.topMargin = dp(28);
        scanPanel.addView(broom, broomParams);

        TextView heading = createText("SCANNING YOUR SELECTED FOLDER", 17, WHITE, true);
        heading.setGravity(Gravity.CENTER);
        scanPanel.addView(heading);
        TextView scanText = createText(
                "Checking files for known temporary-file patterns. Your files are safe during this scan.",
                12, MUTED, false);
        scanText.setGravity(Gravity.CENTER);
        scanText.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams scanTextParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scanTextParams.topMargin = dp(10);
        scanPanel.addView(scanText, scanTextParams);

        ProgressBar scanProgress = new ProgressBar(this);
        scanProgress.setIndeterminate(true);
        LinearLayout.LayoutParams scanProgressParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        scanProgressParams.topMargin = dp(26);
        scanPanel.addView(scanProgress, scanProgressParams);
        TextView progressLabel = createText(
                "Scanning… Progress will complete when the folder inspection finishes.",
                11, CYAN, true);
        progressLabel.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams progressLabelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        progressLabelParams.topMargin = dp(12);
        scanPanel.addView(progressLabel, progressLabelParams);

        AlertDialog scanning = new AlertDialog.Builder(this)
                .setView(scanPanel)
                .setCancelable(false)
                .create();
        scanning.show();
        PAITheme.styleDialog(scanning, false);
        if (scanning.getWindow() != null) {
            scanning.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            scanning.getWindow().setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
        }
        ObjectAnimator broomAnimator = ObjectAnimator.ofFloat(
                broom, View.ROTATION, -18f, 18f, -18f);
        broomAnimator.setDuration(650L);
        broomAnimator.setRepeatCount(ValueAnimator.INFINITE);
        broomAnimator.start();
        scanning.setOnDismissListener(ignored -> broomAnimator.cancel());
        new Thread(() -> {
            JunkScanResult result = scanJunkFolder(treeUri);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                scanProgress.setIndeterminate(false);
                scanProgress.setMax(100);
                scanProgress.setProgress(100);
                progressLabel.setText("100% — Folder inspection complete");
                scanning.dismiss();
                showJunkScanReview(result);
            });
        }, "PAI-Junk-Folder-Scan").start();
    }

    private JunkScanResult scanJunkFolder(Uri treeUri) {
        JunkScanResult result = new JunkScanResult();
        ArrayDeque<StorageScanNode> pending = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        String[] projection = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
        };
        try {
            String rootId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId);
            pending.add(new StorageScanNode(rootUri, 0));
            visited.add(rootId);
            try (Cursor root = getContentResolver().query(rootUri,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null)) {
                if (root != null && root.moveToFirst()) {
                    int nameCol = root.getColumnIndex(
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME);
                    if (nameCol >= 0) result.folderName = root.getString(nameCol);
                }
            }
        } catch (Exception exception) {
            result.skipped++;
            return result;
        }

        int examined = 0;
        while (!pending.isEmpty() && result.candidates.size() < MAX_JUNK_CANDIDATES) {
            StorageScanNode node = pending.removeFirst();
            if (node.depth > MAX_STORAGE_SCAN_DEPTH) {
                result.limitReached = true;
                continue;
            }
            try {
                String parentId = DocumentsContract.getDocumentId(node.documentUri);
                Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId);
                try (Cursor cursor = getContentResolver().query(children, projection,
                        null, null, null)) {
                    if (cursor == null) {
                        result.skipped++;
                        continue;
                    }
                    int idCol = cursor.getColumnIndex(
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID);
                    int nameCol = cursor.getColumnIndex(
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME);
                    int mimeCol = cursor.getColumnIndex(
                            DocumentsContract.Document.COLUMN_MIME_TYPE);
                    int sizeCol = cursor.getColumnIndex(
                            DocumentsContract.Document.COLUMN_SIZE);
                    while (cursor.moveToNext()) {
                        examined++;
                        if (examined > MAX_JUNK_SCAN_DOCUMENTS) {
                            result.limitReached = true;
                            pending.clear();
                            break;
                        }
                        String id = idCol >= 0 ? cursor.getString(idCol) : null;
                        String name = nameCol >= 0 ? cursor.getString(nameCol) : "";
                        String mime = mimeCol >= 0 ? cursor.getString(mimeCol) : "";
                        if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                            result.foldersSeen++;
                            if (id != null && visited.add(id)) {
                                pending.addLast(new StorageScanNode(
                                        DocumentsContract.buildDocumentUriUsingTree(treeUri, id),
                                        node.depth + 1));
                            }
                            continue;
                        }
                        result.filesSeen++;
                        long size = sizeCol >= 0 && !cursor.isNull(sizeCol)
                                ? Math.max(0L, cursor.getLong(sizeCol)) : 0L;
                        if (id == null || !isConservativeJunkCandidate(name)) continue;
                        Uri fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id);
                        result.candidates.add(new JunkCandidate(fileUri, name, size));
                        result.candidateBytes += size;
                        if (result.candidates.size() >= MAX_JUNK_CANDIDATES) {
                            result.limitReached = true;
                            break;
                        }
                    }
                }
            } catch (Exception exception) {
                result.skipped++;
                Log.w("PAI_JUNK_CLEANER", "A selected folder could not be inspected.", exception);
            }
        }
        return result;
    }

    private boolean isConservativeJunkCandidate(String fileName) {
        if (fileName == null) return false;
        String name = fileName.trim().toLowerCase(java.util.Locale.ROOT);
        if (name.isEmpty()) return false;
        return name.endsWith(".tmp") || name.endsWith(".temp")
                || name.endsWith(".cache") || name.endsWith(".part")
                || name.endsWith(".crdownload") || name.endsWith(".download")
                || name.endsWith(".bak~") || name.endsWith("~");
    }

    private void showJunkScanReview(JunkScanResult result) {
        if (result == null) return;
        if (result.candidates.isEmpty()) {
            String message = "Folder scanned: " + result.folderName
                    + "\\nFiles checked: " + result.filesSeen
                    + "\\nNo files matching P AI's conservative temporary-file rules were found."
                    + (result.limitReached ? "\\nThe scan reached its safety limit." : "")
                    + "\\n\\nThis covers only the folder you selected. Android-protected app caches and system areas are not accessible to ordinary apps.";
            new AlertDialog.Builder(this).setTitle("JUNK SCAN RESULTS")
                    .setMessage(message)
                    .setPositiveButton("SCAN ANOTHER FOLDER", (d, w) -> openJunkCleanerPicker())
                    .setNeutralButton("ANDROID STORAGE", (d, w) -> openAndroidStorageSettings())
                    .setNegativeButton("DONE", null).show();
            return;
        }
        String[] labels = new String[result.candidates.size()];
        boolean[] checked = new boolean[result.candidates.size()];
        for (int i = 0; i < result.candidates.size(); i++) {
            JunkCandidate item = result.candidates.get(i);
            labels[i] = item.name + "  •  " + formatStorage(item.size);
            checked[i] = true;
        }
        AlertDialog review = new AlertDialog.Builder(this)
                .setTitle("REVIEW CLEANUP ITEMS")
                .setMessage("Folder: " + result.folderName + "\\nPossible temporary files: "
                        + result.candidates.size() + "  •  " + formatStorage(result.candidateBytes)
                        + "\\nUncheck anything you want to keep. Nothing is removed until you confirm.")
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) ->
                        checked[which] = isChecked)
                .setPositiveButton("DELETE SELECTED", (d, w) ->
                        confirmJunkDeletion(result, checked))
                .setNeutralButton("SCAN ANOTHER", (d, w) -> openJunkCleanerPicker())
                .setNegativeButton("CANCEL", null)
                .create();
        review.show();
        PAITheme.styleDialog(review, false);
    }

    private void confirmJunkDeletion(JunkScanResult result, boolean[] checked) {
        int selected = 0;
        long selectedBytes = 0L;
        for (int i = 0; i < result.candidates.size(); i++) {
            if (checked[i]) {
                selected++;
                selectedBytes += result.candidates.get(i).size;
            }
        }
        if (selected == 0) {
            showMessage("No cleanup items were selected.");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("CONFIRM DEVICE CLEANUP")
                .setMessage("Delete " + selected + " selected temporary files (about "
                        + formatStorage(selectedBytes) + ") from " + result.folderName
                        + "? This action cannot always be undone. Photos, videos, documents, APKs and archives are excluded by P AI's file rules.")
                .setPositiveButton("DELETE FILES", (d, w) -> deleteApprovedJunk(result, checked))
                .setNegativeButton("KEEP FILES", null)
                .show();
    }

    private void deleteApprovedJunk(JunkScanResult result, boolean[] checked) {
        LinearLayout cleaningPanel = new LinearLayout(this);
        cleaningPanel.setOrientation(LinearLayout.VERTICAL);
        cleaningPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        cleaningPanel.setPadding(dp(24), dp(28), dp(24), dp(28));
        cleaningPanel.setBackgroundColor(Color.rgb(5, 16, 39));
        TextView logo = createText("P AI", 30, WHITE, true);
        logo.setGravity(Gravity.CENTER);
        cleaningPanel.addView(logo, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));
        TextView cleaningIcon = createText("🧹", 66, CYAN, true);
        cleaningIcon.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(130));
        iconParams.topMargin = dp(24);
        cleaningPanel.addView(cleaningIcon, iconParams);
        TextView status = createText("CLEANING SELECTED TEMPORARY FILES", 16, WHITE, true);
        status.setGravity(Gravity.CENTER);
        cleaningPanel.addView(status);
        ProgressBar progress = new ProgressBar(this);
        progress.setIndeterminate(true);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        progressParams.topMargin = dp(22);
        cleaningPanel.addView(progress, progressParams);
        TextView detail = createText(
                "P AI is processing only the files you approved. Please wait.",
                12, MUTED, false);
        detail.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = dp(12);
        cleaningPanel.addView(detail, detailParams);

        AlertDialog cleaning = new AlertDialog.Builder(this)
                .setView(cleaningPanel)
                .setCancelable(false)
                .create();
        cleaning.show();
        PAITheme.styleDialog(cleaning, false);
        if (cleaning.getWindow() != null) {
            cleaning.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            cleaning.getWindow().setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
        }
        ObjectAnimator cleaningAnimator = ObjectAnimator.ofFloat(
                cleaningIcon, View.ROTATION, 0f, 360f);
        cleaningAnimator.setDuration(900L);
        cleaningAnimator.setRepeatCount(ValueAnimator.INFINITE);
        cleaningAnimator.start();
        cleaning.setOnDismissListener(ignored -> cleaningAnimator.cancel());

        new Thread(() -> {
            int deleted = 0;
            int failed = 0;
            long freed = 0L;
            for (int i = 0; i < result.candidates.size(); i++) {
                if (!checked[i]) continue;
                JunkCandidate item = result.candidates.get(i);
                try {
                    if (DocumentsContract.deleteDocument(getContentResolver(), item.uri)) {
                        deleted++;
                        freed += item.size;
                    } else {
                        failed++;
                    }
                } catch (Exception exception) {
                    failed++;
                    Log.w("PAI_JUNK_CLEANER",
                            "A user-approved temporary file could not be deleted.", exception);
                }
            }
            final int removed = deleted;
            final int errors = failed;
            final long bytes = freed;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                cleaning.dismiss();
                showJunkCleanupCompletion(removed, errors, bytes);
            });
        }, "PAI-Approved-Junk-Deletion").start();
    }

    private void showJunkCleanupCompletion(int removed, int errors, long bytes) {
        LinearLayout resultPanel = new LinearLayout(this);
        resultPanel.setOrientation(LinearLayout.VERTICAL);
        resultPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        resultPanel.setPadding(dp(24), dp(28), dp(24), dp(28));
        resultPanel.setBackgroundColor(Color.rgb(5, 16, 39));

        TextView logo = createText("P AI", 30, WHITE, true);
        logo.setGravity(Gravity.CENTER);
        resultPanel.addView(logo, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));
        TextView mark = createText(errors == 0 && removed > 0 ? "✓" : "!", 76,
                errors == 0 && removed > 0 ? Color.rgb(35, 220, 125) : CYAN, true);
        mark.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams markParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(150));
        markParams.topMargin = dp(22);
        resultPanel.addView(mark, markParams);
        TextView heading = createText(
                errors == 0 && removed > 0 ? "CLEANUP COMPLETED" : "CLEANUP REPORT",
                20, WHITE, true);
        heading.setGravity(Gravity.CENTER);
        resultPanel.addView(heading);
        TextView report = createText(
                "Files successfully deleted: " + removed
                        + "\nFiles not deleted: " + errors
                        + "\nReported space recovered: " + formatStorage(bytes)
                        + "\n\nOnly the files you selected in the approved folder were processed.",
                13, MUTED, false);
        report.setGravity(Gravity.CENTER);
        report.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams reportParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        reportParams.topMargin = dp(16);
        resultPanel.addView(report, reportParams);

        AlertDialog resultDialog = new AlertDialog.Builder(this)
                .setView(resultPanel)
                .setPositiveButton("DONE", null)
                .setNeutralButton("SCAN AGAIN", (d, w) -> openJunkCleanerPicker())
                .create();
        resultDialog.show();
        PAITheme.styleDialog(resultDialog, false);
        if (resultDialog.getWindow() != null) {
            resultDialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            resultDialog.getWindow().setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
        }
    }

    private void showSystemBoost() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(18), dp(18), dp(18));
        page.setBackgroundColor(Color.rgb(5, 16, 39));

        TextView brand = createText("P AI", 30, WHITE, true);
        brand.setGravity(Gravity.CENTER);
        page.addView(brand, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        TextView heading = createText("PERFORMANCE BOOSTER", 20, CYAN, true);
        heading.setGravity(Gravity.CENTER);
        page.addView(heading);

        TextView intro = createText(
                "Live device diagnostics and safe P AI maintenance. Android protects other apps from being force-stopped by ordinary apps.",
                12, MUTED, false);
        intro.setGravity(Gravity.CENTER);
        intro.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams introParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        introParams.topMargin = dp(8);
        page.addView(intro, introParams);

        LinearLayout metrics = new LinearLayout(this);
        metrics.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams metricsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        metricsParams.topMargin = dp(18);
        page.addView(metrics, metricsParams);

        TextView ramCard = createText("RAM\nReading device memory…", 15, WHITE, true);
        ramCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        ramCard.setBackground(roundedBackground(PANEL, 14, CYAN));
        metrics.addView(ramCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView storageCard = createText("INTERNAL STORAGE\nReading storage…", 15, WHITE, true);
        storageCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        storageCard.setBackground(roundedBackground(PANEL, 14, PAITheme.ELECTRIC_BLUE));
        LinearLayout.LayoutParams storageParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        storageParams.topMargin = dp(10);
        metrics.addView(storageCard, storageParams);

        TextView processCard = createText("P AI APP MEMORY\nReading app memory…", 15, WHITE, true);
        processCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        processCard.setBackground(roundedBackground(PANEL, 14, CYAN));
        LinearLayout.LayoutParams processParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        processParams.topMargin = dp(10);
        metrics.addView(processCard, processParams);

        TextView result = createText(
                "STATUS — Diagnostics have not been run yet. Refresh readings before maintenance.",
                12, MUTED, false);
        result.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams resultParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        resultParams.topMargin = dp(16);
        page.addView(result, resultParams);

        TextView notice = createText(
                "IMPORTANT: P AI can request garbage collection for its own process only. It cannot safely clear other apps’ private caches, force-stop other apps, or promise a device-wide speed increase.",
                11, MUTED, false);
        notice.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams noticeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noticeParams.topMargin = dp(12);
        page.addView(notice, noticeParams);

        android.widget.Button refresh = new android.widget.Button(this);
        refresh.setText("REFRESH DEVICE READINGS");
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        refreshParams.topMargin = dp(18);
        page.addView(refresh, refreshParams);

        android.widget.Button optimise = new android.widget.Button(this);
        optimise.setText("RUN SAFE P AI MAINTENANCE");
        LinearLayout.LayoutParams optimiseParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        optimiseParams.topMargin = dp(8);
        page.addView(optimise, optimiseParams);

        Runnable updateReadings = () -> {
            try {
                ActivityManager manager = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
                if (manager == null) throw new IllegalStateException("Memory service unavailable");
                ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
                manager.getMemoryInfo(memory);
                long used = Math.max(0L, memory.totalMem - memory.availMem);
                int percent = memory.totalMem > 0
                        ? (int) (used * 100L / memory.totalMem) : -1;
                ramCard.setText("DEVICE RAM\nTotal: " + formatStorage(memory.totalMem)
                        + "\nIn use: " + formatStorage(used)
                        + "\nAvailable: " + formatStorage(memory.availMem)
                        + "\nUsage: " + (percent >= 0 ? percent + "%" : "Unavailable")
                        + "\nAndroid low-memory signal: "
                        + (memory.lowMemory ? "Active" : "Not active"));

                StatFs storage = new StatFs(Environment.getDataDirectory().getPath());
                long total = storage.getTotalBytes();
                long available = storage.getAvailableBytes();
                long occupied = Math.max(0L, total - available);
                int storagePercent = total > 0 ? (int) (occupied * 100L / total) : -1;
                storageCard.setText("INTERNAL STORAGE\nTotal: " + formatStorage(total)
                        + "\nUsed: " + formatStorage(occupied)
                        + "\nAvailable: " + formatStorage(available)
                        + "\nUsage: " + (storagePercent >= 0
                        ? storagePercent + "%" : "Unavailable"));

                Runtime runtime = Runtime.getRuntime();
                long appUsed = Math.max(0L, runtime.totalMemory() - runtime.freeMemory());
                long appAllocated = runtime.totalMemory();
                processCard.setText("P AI APP MEMORY\nCurrently used by P AI: "
                        + formatStorage(appUsed) + "\nHeap allocated to P AI: "
                        + formatStorage(appAllocated)
                        + "\nMaximum heap: " + formatStorage(runtime.maxMemory()));
                result.setText("STATUS — Live Android readings refreshed successfully. "
                        + (memory.lowMemory ? "Android reports low-memory pressure."
                        : "Android does not currently report low-memory pressure."));
            } catch (Exception exception) {
                android.util.Log.e("PAI_BOOST", "Unable to refresh device readings", exception);
                result.setText("STATUS — Some device readings are unavailable. No optimisation was claimed.");
            }
        };
        refresh.setOnClickListener(v -> updateReadings.run());

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(page)
                .setNegativeButton("CLOSE", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, false);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
        }

        updateReadings.run();
        optimise.setOnClickListener(v -> {
            optimise.setEnabled(false);
            refresh.setEnabled(false);
            result.setText("WORKING — P AI is requesting cleanup of unused objects in its own process…");
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            new Thread(() -> {
                Runtime runtime = Runtime.getRuntime();
                long before = Math.max(0L, runtime.totalMemory() - runtime.freeMemory());
                System.gc();
                long after = Math.max(0L, runtime.totalMemory() - runtime.freeMemory());
                long observedDifference = before - after;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || !dialog.isShowing()) return;
                    updateReadings.run();
                    String difference = observedDifference > 0
                            ? formatStorage(observedDifference) + " less P AI heap in use after the request"
                            : observedDifference < 0
                            ? formatStorage(-observedDifference) + " more P AI heap in use after the request"
                            : "No measurable reduction in P AI heap use";
                    result.setText("MAINTENANCE COMPLETE\n" + difference
                            + ".\n\nThis measurement applies to P AI's own process only. "
                            + "No other apps were stopped and no device-wide speed increase is claimed.");
                    optimise.setText("MAINTENANCE COMPLETED");
                    optimise.setEnabled(true);
                    refresh.setEnabled(true);
                });
            }, "PAI-Safe-Performance-Maintenance").start();
        });
    }

    private void showCpuCooler() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(20), dp(20), dp(20));
        page.setBackgroundColor(Color.rgb(5, 16, 39));

        TextView brand = createText("P AI", 30, WHITE, true);
        brand.setGravity(Gravity.CENTER);
        page.addView(brand, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        TextView heading = createText("CPU COOLER", 21, CYAN, true);
        heading.setGravity(Gravity.CENTER);
        page.addView(heading);

        TextView intro = createText(
                "Thermal monitoring and practical cooling guidance. Android may expose battery temperature and device thermal status, but not the processor's exact temperature.",
                12, MUTED, false);
        intro.setGravity(Gravity.CENTER);
        intro.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams introParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        introParams.topMargin = dp(8);
        page.addView(intro, introParams);

        TextView temperature = createText("--.- °C", 42, WHITE, true);
        temperature.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams temperatureParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(100));
        temperatureParams.topMargin = dp(18);
        page.addView(temperature, temperatureParams);

        TextView temperatureLabel = createText(
                "BATTERY TEMPERATURE READING", 11, CYAN, true);
        temperatureLabel.setGravity(Gravity.CENTER);
        page.addView(temperatureLabel);

        LinearLayout thermalCard = new LinearLayout(this);
        thermalCard.setOrientation(LinearLayout.VERTICAL);
        thermalCard.setPadding(dp(15), dp(14), dp(15), dp(14));
        thermalCard.setBackground(roundedBackground(PANEL, 16, CYAN));
        LinearLayout.LayoutParams thermalParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        thermalParams.topMargin = dp(20);
        page.addView(thermalCard, thermalParams);

        TextView condition = createText("THERMAL CONDITION — Not checked", 15, WHITE, true);
        thermalCard.addView(condition);
        TextView androidStatus = createText("Android thermal status: Not checked", 12, MUTED, false);
        LinearLayout.LayoutParams androidStatusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        androidStatusParams.topMargin = dp(9);
        thermalCard.addView(androidStatus, androidStatusParams);
        TextView batteryState = createText("Battery state: Not checked", 12, MUTED, false);
        LinearLayout.LayoutParams batteryStateParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        batteryStateParams.topMargin = dp(7);
        thermalCard.addView(batteryState, batteryStateParams);

        TextView advice = createText(
                "Run a thermal check to receive guidance based on readings available from Android.",
                13, WHITE, false);
        advice.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams adviceParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        adviceParams.topMargin = dp(18);
        page.addView(advice, adviceParams);

        TextView limitation = createText(
                "P AI cannot physically cool the processor or control the phone's cooling hardware. Temperature readings may be unavailable on some devices.",
                11, MUTED, false);
        limitation.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams limitationParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        limitationParams.topMargin = dp(12);
        page.addView(limitation, limitationParams);

        android.widget.Button refresh = new android.widget.Button(this);
        refresh.setText("CHECK TEMPERATURE");
        refresh.setAllCaps(false);
        refresh.setTextColor(Color.WHITE);
        refresh.setBackground(roundedBackground(Color.rgb(0, 105, 235), 26, CYAN));
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        refreshParams.topMargin = dp(22);
        page.addView(refresh, refreshParams);

        android.widget.Button close = new android.widget.Button(this);
        close.setText("CLOSE");
        close.setAllCaps(false);
        close.setTextColor(CYAN);
        close.setBackground(roundedBackground(PANEL, 26, CYAN));
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        closeParams.topMargin = dp(9);
        page.addView(close, closeParams);

        AlertDialog dialog = new AlertDialog.Builder(this).setView(page).create();
        refresh.setOnClickListener(view -> {
            String batteryTemperature = "Not reported";
            double degrees = -1.0;
            Intent battery = registerReceiver(null,
                    new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            String charging = "Not reported";
            if (battery != null) {
                int raw = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
                if (raw >= 0) {
                    degrees = raw / 10.0;
                    batteryTemperature = String.format(java.util.Locale.US, "%.1f °C", degrees);
                }
                int plugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                int status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                charging = (status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL)
                        ? "Charging" : (plugged != 0 ? "Connected to power" : "Not charging");
            }

            String thermal = "Not exposed by this Android version";
            int thermalSeverity = -1;
            if (Build.VERSION.SDK_INT >= 29) {
                android.os.PowerManager power =
                        (android.os.PowerManager) getSystemService(POWER_SERVICE);
                if (power != null) {
                    thermalSeverity = power.getCurrentThermalStatus();
                    switch (thermalSeverity) {
                        case android.os.PowerManager.THERMAL_STATUS_NONE:
                            thermal = "Normal"; break;
                        case android.os.PowerManager.THERMAL_STATUS_LIGHT:
                            thermal = "Light"; break;
                        case android.os.PowerManager.THERMAL_STATUS_MODERATE:
                            thermal = "Moderate"; break;
                        case android.os.PowerManager.THERMAL_STATUS_SEVERE:
                            thermal = "Severe"; break;
                        case android.os.PowerManager.THERMAL_STATUS_CRITICAL:
                            thermal = "Critical"; break;
                        case android.os.PowerManager.THERMAL_STATUS_EMERGENCY:
                            thermal = "Emergency"; break;
                        case android.os.PowerManager.THERMAL_STATUS_SHUTDOWN:
                            thermal = "Shutdown"; break;
                        default:
                            thermal = "Not reported"; break;
                    }
                }
            }

            String level = "Not enough data";
            int levelColor = MUTED;
            if (thermalSeverity >= android.os.PowerManager.THERMAL_STATUS_SEVERE) {
                level = "High thermal warning";
                levelColor = Color.rgb(255, 90, 75);
            } else if (thermalSeverity >= android.os.PowerManager.THERMAL_STATUS_MODERATE) {
                level = "Elevated thermal status";
                levelColor = Color.rgb(255, 180, 65);
            } else if (degrees >= 0.0 && degrees >= 40.0) {
                level = "Battery temperature is high";
                levelColor = Color.rgb(255, 145, 65);
            } else if (degrees >= 0.0) {
                level = degrees >= 35.0 ? "Battery is warm" : "Battery temperature is normal";
                levelColor = degrees >= 35.0 ? Color.rgb(255, 200, 75) : GREEN;
            } else if (thermalSeverity >= 0) {
                level = "No elevated thermal status reported";
                levelColor = GREEN;
            }

            String guidance;
            if (thermalSeverity >= android.os.PowerManager.THERMAL_STATUS_SEVERE
                    || (degrees >= 0.0 && degrees >= 40.0)) {
                guidance = "Pause demanding games and apps. Stop charging if it is adding heat, move the phone out of direct sunlight, and let it cool naturally. If it remains unusually hot, stop using it and seek device support.";
            } else if (thermalSeverity >= android.os.PowerManager.THERMAL_STATUS_MODERATE
                    || (degrees >= 0.0 && degrees >= 35.0)) {
                guidance = "Consider closing demanding tasks you started, reduce screen brightness, avoid direct sunlight, and allow the phone to rest if it feels hot.";
            } else {
                guidance = "No elevated heat warning was detected in the readings available to P AI. Keep vents unobstructed and avoid prolonged heavy use while charging.";
            }

            temperature.setText(batteryTemperature.equals("Not reported")
                    ? "--.- °C" : batteryTemperature);
            temperature.setTextColor(levelColor);
            condition.setText("THERMAL CONDITION — " + level.toUpperCase(java.util.Locale.US));
            condition.setTextColor(levelColor);
            androidStatus.setText("Android thermal status: " + thermal);
            batteryState.setText("Battery state: " + charging);
            advice.setText(guidance);
        });
        close.setOnClickListener(view -> dialog.dismiss());
        dialog.show();
        PAITheme.styleDialog(dialog, false);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
        }
    }

    private void showAntivirusScanningDialog() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(24), dp(24), dp(24), dp(24));
        root.setBackground(PAITheme.createTechBackground());
        TextView shield = createText("🛡️", 64, CYAN, true);
        shield.setGravity(Gravity.CENTER);
        root.addView(shield, new LinearLayout.LayoutParams(-1, dp(112)));
        ProgressBar bar = new ProgressBar(this);
        bar.setIndeterminate(true);
        root.addView(bar);
        TextView title = createText("P AI ANTIVIRUS SCANNING", 17, WHITE, true);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = dp(20);
        root.addView(title, titleParams);
        activeAntivirusScanStatus = createText(
                "Preparing the selected shared-storage location...",
                12, MUTED, false);
        activeAntivirusScanStatus.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
        statusParams.topMargin = dp(12);
        root.addView(activeAntivirusScanStatus, statusParams);
        TextView stop = createText("STOP SCAN", 14, WHITE, true);
        stop.setGravity(Gravity.CENTER);
        stop.setPadding(dp(22), dp(13), dp(22), dp(13));
        stop.setBackground(roundedBackground(Color.rgb(104, 28, 48), 14,
                Color.rgb(255, 105, 115)));
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(-1, -2);
        stopParams.topMargin = dp(24);
        root.addView(stop, stopParams);
        stop.setClickable(true);
        stop.setFocusable(true);
        stop.setOnClickListener(v -> {
            antivirusScanCancellationRequested = true;
            stop.setText("STOPPING SCAN...");
            stop.setEnabled(false);
            if (activeAntivirusScanStatus != null) {
                activeAntivirusScanStatus.setText(
                        "Cancellation requested. Safely stopping the current file scan...");
            }
        });
        setContentView(root);
    }

    private void dismissAntivirusScanningDialog() {
        activeAntivirusScanStatus = null;
        if (activeAntivirusScanAnimator != null) {
            activeAntivirusScanAnimator.cancel();
            activeAntivirusScanAnimator = null;
        }
        if (activeAntivirusScanDialog != null) {
            activeAntivirusScanDialog.dismiss();
            activeAntivirusScanDialog = null;
        }
    }

    private void confirmClearOwnCache() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("CLEAR P AI CACHE?")
                .setMessage("This removes only temporary P AI cache files. It will not delete your conversations, account, saved contacts, preferences or personal files. It will not clear other apps' caches.")
                .setPositiveButton("CLEAR CACHE", (created, which) -> clearOwnApplicationCache())
                .setNegativeButton("CANCEL", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, false);
    }

    private void clearOwnApplicationCache() {
        java.util.ArrayList<java.io.File> cacheDirectories = new java.util.ArrayList<>();
        cacheDirectories.add(getCacheDir());
        cacheDirectories.add(getCodeCacheDir());
        java.io.File[] externalCacheDirectories = getExternalCacheDirs();
        if (externalCacheDirectories != null) {
            for (java.io.File directory : externalCacheDirectories) {
                if (directory != null) cacheDirectories.add(directory);
            }
        }

        long estimatedFreedBytes = 0L;
        int failedDirectories = 0;
        for (java.io.File directory : cacheDirectories) {
            if (directory == null || !directory.exists()) continue;
            try {
                long before = getDirectorySize(directory);
                deleteCacheContents(directory);
                long remaining = getDirectorySize(directory);
                estimatedFreedBytes += Math.max(0L, before - remaining);
            } catch (Exception error) {
                failedDirectories++;
                Log.w("PAI_STORAGE", "Unable to clear one P AI cache directory.", error);
            }
        }

        if (failedDirectories == 0) {
            showMessage("P AI cache cleanup finished. Approximately "
                    + formatStorage(estimatedFreedBytes) + " removed.");
        } else {
            showMessage("P AI removed approximately " + formatStorage(estimatedFreedBytes)
                    + ". Some temporary cache files could not be removed.");
        }
    }

    private long getDirectorySize(java.io.File directory) {
        if (directory == null || !directory.exists()) return 0L;
        if (directory.isFile()) return directory.length();
        long total = 0L;
        java.io.File[] files = directory.listFiles();
        if (files != null) {
            for (java.io.File file : files) total += getDirectorySize(file);
        }
        return total;
    }

    private void deleteCacheContents(java.io.File directory) {
        if (directory == null || !directory.exists()) return;
        java.io.File[] files = directory.listFiles();
        if (files == null) return;
        for (java.io.File file : files) {
            if (file.isDirectory()) {
                deleteCacheContents(file);
            }
            if (!file.delete() && file.exists()) {
                throw new IllegalStateException("Unable to remove cache entry");
            }
        }
    }

    // =========================================================
    // DEVICE MANAGER
    // =========================================================

    private boolean deviceManagerOpen = false;

    private void openDeviceManager() {

        deviceManagerOpen = true;

        FrameLayout root = new FrameLayout(this);
        root.setBackground(PAITheme.createTechBackground());

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        root.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(14), dp(16), dp(14));
        header.setBackground(PAITheme.createTechBarBackground());

        TextView back = createText("‹", 32, CYAN, true);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Back to Home");
        header.addView(back, new LinearLayout.LayoutParams(dp(42), dp(44)));
        back.setOnClickListener(v -> returnToDashboard());

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        TextView title = createText("DEVICE MANAGER", 17, WHITE, true);
        TextView subtitle = createText("Your phone at a glance", 11, MUTED, false);
        heading.addView(title);
        heading.addView(subtitle);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1
        );
        headingParams.leftMargin = dp(8);
        header.addView(heading, headingParams);

        TextView refresh = createText("↻", 25, CYAN, true);
        refresh.setGravity(Gravity.CENTER);
        refresh.setContentDescription("Refresh device information");
        refresh.setGravity(Gravity.CENTER);
        refresh.setBackground(roundedBackground(PANEL_LIGHT, 12, CYAN));
        refresh.setClickable(true);
        refresh.setFocusable(true);
        refresh.setOnClickListener(v -> openDeviceManager());
        header.addView(refresh, new LinearLayout.LayoutParams(dp(42), dp(42)));

        page.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1
        ));

        TextView intro = createText(
                "A clear overview of your phone, its resources and current system status.",
                13, WHITE, false
        );
        intro.setPadding(dp(4), dp(2), dp(4), dp(14));
        content.addView(intro);

        addDeviceManagerCard(content, "▣", "DEVICE IDENTITY",
                "Manufacturer: " + Build.MANUFACTURER
                        + "\nModel: " + Build.MODEL
                        + "\nDevice: " + Build.DEVICE
                        + "\nBuild: " + Build.DISPLAY);

        addDeviceManagerCard(content, "◈", "ANDROID SYSTEM",
                "Android version: " + Build.VERSION.RELEASE
                        + "\nAPI level: " + Build.VERSION.SDK_INT
                        + "\nSecurity patch: " + Build.VERSION.SECURITY_PATCH);

        String networkDetails = "Network information is currently unavailable.";
        try {
            android.net.ConnectivityManager connectivity =
                    (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.NetworkInfo activeNetwork = connectivity == null
                    ? null : connectivity.getActiveNetworkInfo();
            if (activeNetwork != null && activeNetwork.isConnected()) {
                String networkType;
                if (activeNetwork.getType() == android.net.ConnectivityManager.TYPE_WIFI) {
                    networkType = "Wi-Fi";
                } else if (activeNetwork.getType() == android.net.ConnectivityManager.TYPE_MOBILE) {
                    networkType = "Mobile data";
                } else {
                    networkType = activeNetwork.getTypeName();
                }
                networkDetails = "Connection: Connected"
                        + "\nNetwork type: " + networkType
                        + "\nInternet status: Network is active";
            } else {
                networkDetails = "Connection: Not connected"
                        + "\nNetwork type: None detected"
                        + "\nInternet status: No active network";
            }
        } catch (Exception ignored) {
            networkDetails = "Unable to read network status on this device.";
        }
        addDeviceManagerCard(content, "⌁", "NETWORK STATUS", networkDetails);

        ActivityManager manager = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(memory);
        long memoryUsed = memory.totalMem - memory.availMem;
        addDeviceManagerCard(content, "▤", "MEMORY",
                "Total RAM: " + formatStorage(memory.totalMem)
                        + "\nUsed RAM: " + formatStorage(memoryUsed)
                        + "\nAvailable RAM: " + formatStorage(memory.availMem));

        StatFs storage = new StatFs(Environment.getDataDirectory().getPath());
        long storageTotal = storage.getTotalBytes();
        long storageFree = storage.getAvailableBytes();
        addDeviceManagerCard(content, "▦", "INTERNAL STORAGE",
                "Total: " + formatStorage(storageTotal)
                        + "\nUsed: " + formatStorage(storageTotal - storageFree)
                        + "\nAvailable: " + formatStorage(storageFree));

        Intent batteryIntent = registerReceiver(null,
                new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        String batteryDetails = "Battery information is currently unavailable.";
        if (batteryIntent != null) {
            int level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int status = batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            int health = batteryIntent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1);
            int temperature = batteryIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
            int percent = (level >= 0 && scale > 0) ? (level * 100 / scale) : -1;
            String charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                    || status == BatteryManager.BATTERY_STATUS_FULL
                    ? "Charging or full" : "Not charging";
            String healthText = health == BatteryManager.BATTERY_HEALTH_GOOD
                    ? "Good" : health == BatteryManager.BATTERY_HEALTH_OVERHEAT
                    ? "Overheating warning" : health == BatteryManager.BATTERY_HEALTH_DEAD
                    ? "Battery health warning" : "Not reported";
            batteryDetails = "Battery level: "
                    + (percent >= 0 ? percent + "%" : "Unavailable")
                    + "\nPower status: " + charging
                    + "\nBattery health: " + healthText
                    + "\nTemperature: " + (temperature >= 0
                    ? String.format(java.util.Locale.US, "%.1f °C", temperature / 10.0)
                    : "Not reported");
        }
        addDeviceManagerCard(content, "ϟ", "BATTERY", batteryDetails);

        android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
        addDeviceManagerCard(content, "▧", "DISPLAY",
                "Resolution: " + metrics.widthPixels + " × " + metrics.heightPixels
                        + "\nDensity: " + metrics.densityDpi + " dpi");

        int ramUsedPercent = memory.totalMem > 0
                ? (int) (memoryUsed * 100 / memory.totalMem) : 0;
        int storageUsedPercent = storageTotal > 0
                ? (int) ((storageTotal - storageFree) * 100 / storageTotal) : 0;
        String diagnosticSummary = "RAM usage: " + ramUsedPercent + "%"
                + (ramUsedPercent >= 90 ? " (High usage)" : " (Normal)")
                + "\nStorage usage: " + storageUsedPercent + "%"
                + (storageUsedPercent >= 90 ? " (Low space warning)" : " (Available)")
                + "\nBattery reading: " + (batteryIntent != null ? "Available" : "Unavailable")
                + "\nNetwork reading: "
                + (!networkDetails.contains("unavailable")
                && !networkDetails.contains("Unable to read")
                ? "Available" : "Unavailable");
        addDeviceManagerCard(content, "✓", "DEVICE HEALTH CHECK", diagnosticSummary);

        TextView controlsTitle = createText("SYSTEM CONTROLS", 13, CYAN, true);
        LinearLayout.LayoutParams controlsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        controlsParams.topMargin = dp(8);
        controlsParams.bottomMargin = dp(10);
        content.addView(controlsTitle, controlsParams);

        addDeviceManagerAction(content, "Battery settings", Settings.ACTION_BATTERY_SAVER_SETTINGS);
        addDeviceManagerAction(content, "Display settings", Settings.ACTION_DISPLAY_SETTINGS);
        addDeviceManagerAction(content, "Sound settings", Settings.ACTION_SOUND_SETTINGS);
        addDeviceManagerAction(content, "Network and internet settings", Settings.ACTION_WIRELESS_SETTINGS);
        addDeviceManagerAction(content, "Storage settings", Settings.ACTION_INTERNAL_STORAGE_SETTINGS);

        setContentView(root);
    }

    private void addDeviceManagerCard(LinearLayout parent, String icon,
                                      String heading, String details) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(15), dp(14), dp(15), dp(14));
        card.setBackground(roundedBackground(PANEL, 14, CYAN));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(createIconTile(icon, CYAN, 36),
                new LinearLayout.LayoutParams(dp(36), dp(36)));
        TextView title = createText(heading, 13, CYAN, true);
        title.setLetterSpacing(0.04f);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1
        );
        titleParams.leftMargin = dp(12);
        top.addView(title, titleParams);
        card.addView(top);

        TextView body = createText(details, 12, WHITE, false);
        body.setLineSpacing(dp(3), 1.0f);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        bodyParams.topMargin = dp(12);
        card.addView(body, bodyParams);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        cardParams.bottomMargin = dp(12);
        parent.addView(card, cardParams);
    }

    private void addDeviceManagerAction(LinearLayout parent, String label, String action) {
        TextView button = createText("⚙   " + label + "     ›", 13, WHITE, true);
        button.setGravity(Gravity.CENTER_VERTICAL);
        button.setPadding(dp(15), 0, dp(12), 0);
        button.setBackground(roundedBackground(PANEL_LIGHT, 12, CYAN));
        button.setClickable(true);
        button.setFocusable(true);
        button.setOnClickListener(v -> {
            if ("PAI_INTERNAL_APP_MANAGER".equals(action)) {
                openAppManager();
                return;
            }
            if ("PAI_INTERNAL_DEVICE_MANAGER".equals(action)) {
                openDeviceManager();
                return;
            }
            try {
                startActivity(new Intent(action));
            } catch (Exception e) {
                showMessage("This system settings page is not available on this device.");
            }
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)
        );
        params.bottomMargin = dp(9);
        parent.addView(button, params);
    }

    private void returnToDashboard() {
        deviceManagerOpen = false;
        buildDashboard();
        updateDeviceInformation();
    }

    @Override
    public void onBackPressed() {
        if (deviceManagerOpen) {
            returnToDashboard();
        } else {
            super.onBackPressed();
        }
    }

    // =========================================================
    // VOICE ASSISTANT
    // =========================================================

    private void openTools() {

        deviceManagerOpen = true;

        FrameLayout root = new FrameLayout(this);
        root.setBackground(PAITheme.createTechBackground());

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        root.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(14), dp(16), dp(14));
        header.setBackground(PAITheme.createTechBarBackground());

        TextView back = createText("‹", 32, CYAN, true);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Back to dashboard");
        header.addView(back, new LinearLayout.LayoutParams(dp(42), dp(44)));
        back.setOnClickListener(v -> returnToDashboard());

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        TextView maintenanceHeading = createText("MAINTENANCE CENTRE", 17, WHITE, true);
        maintenanceHeading.setLetterSpacing(0.015f);
        heading.addView(maintenanceHeading);
        heading.addView(createText("Device care and system insights", 11, MUTED, false));
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        headingParams.leftMargin = dp(8);
        header.addView(heading, headingParams);

        TextView refresh = createText("↻", 25, CYAN, true);
        refresh.setGravity(Gravity.CENTER);
        refresh.setContentDescription("Refresh maintenance checks");
        refresh.setBackground(roundedBackground(PANEL_LIGHT, 12, CYAN));
        refresh.setClickable(true);
        refresh.setFocusable(true);
        refresh.setOnClickListener(v -> openTools());
        header.addView(refresh, new LinearLayout.LayoutParams(dp(42), dp(42)));
        page.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(26));
        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        TextView intro = createText(
                "Review device health, understand resource usage and use safe maintenance tools. P AI only reports readings Android makes available.",
                13, WHITE, false);
        intro.setLineSpacing(dp(3), 1.0f);
        intro.setPadding(dp(4), dp(2), dp(4), dp(14));
        content.addView(intro);

        int storagePercent = -1;
        long storageTotal = 0L;
        long storageFree = 0L;
        String storageDetails;
        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
            storageTotal = stat.getTotalBytes();
            storageFree = stat.getAvailableBytes();
            long used = Math.max(0L, storageTotal - storageFree);
            storagePercent = storageTotal > 0
                    ? (int) (used * 100L / storageTotal) : -1;
            storageDetails = "Total: " + formatStorage(storageTotal)
                    + " | Used: " + formatStorage(used)
                    + " | Available: " + formatStorage(storageFree)
                    + " | Usage: " + (storagePercent >= 0 ? storagePercent + "%" : "Unavailable")
                    + " | Status: " + (storagePercent >= 90
                    ? "Needs attention — review large files"
                    : storagePercent >= 80 ? "Space is getting low" : "Space available");
        } catch (Exception e) {
            storageDetails = "Storage readings are unavailable on this device.";
        }

        int ramPercent = -1;
        long ramTotal = 0L;
        long ramAvailable = 0L;
        boolean lowMemory = false;
        String memoryDetails;
        try {
            ActivityManager manager = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
            manager.getMemoryInfo(memory);
            ramTotal = memory.totalMem;
            ramAvailable = memory.availMem;
            lowMemory = memory.lowMemory;
            long used = Math.max(0L, ramTotal - ramAvailable);
            ramPercent = ramTotal > 0 ? (int) (used * 100L / ramTotal) : -1;
            memoryDetails = "Total RAM: " + formatStorage(ramTotal)
                    + " | In use: " + formatStorage(used)
                    + " | Available: " + formatStorage(ramAvailable)
                    + " | Usage: " + (ramPercent >= 0 ? ramPercent + "%" : "Unavailable")
                    + " | Android low-memory signal: " + (lowMemory ? "Active" : "Not active")
                    + " | Status: " + (lowMemory || ramPercent >= 90
                    ? "High memory pressure" : ramPercent >= 80
                    ? "Elevated memory use" : "Within normal range");
        } catch (Exception e) {
            memoryDetails = "Memory readings are unavailable on this device.";
        }

        boolean batteryAvailable = false;
        boolean batteryCharging = false;
        int batteryPercent = -1;
        int batteryTemperature = -1;
        int batteryHealth = -1;
        String batteryDetails = "Battery readings are unavailable.";
        try {
            Intent battery = registerReceiver(null,
                    new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (battery != null) {
                batteryAvailable = true;
                int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                batteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL;
                batteryHealth = battery.getIntExtra(BatteryManager.EXTRA_HEALTH, -1);
                batteryTemperature = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
                batteryPercent = level >= 0 && scale > 0 ? level * 100 / scale : -1;
                String power = status == BatteryManager.BATTERY_STATUS_CHARGING
                        ? "Charging" : status == BatteryManager.BATTERY_STATUS_FULL
                        ? "Fully charged" : "Not charging";
                String health = batteryHealth == BatteryManager.BATTERY_HEALTH_GOOD
                        ? "Good" : batteryHealth == BatteryManager.BATTERY_HEALTH_OVERHEAT
                        ? "Overheating reported" : batteryHealth == BatteryManager.BATTERY_HEALTH_DEAD
                        ? "Battery fault reported" : "Not reported";
                batteryDetails = "Charge: " + (batteryPercent >= 0 ? batteryPercent + "%" : "Unavailable")
                        + " | Power: " + power
                        + " | Reported health: " + health
                        + " | Temperature: " + (batteryTemperature >= 0
                        ? String.format(java.util.Locale.US, "%.1f °C", batteryTemperature / 10.0)
                        : "Not reported");
            }
        } catch (Exception ignored) {
            batteryDetails = "Unable to read battery information.";
        }

        String networkDetails = "Network reading unavailable.";
        boolean networkConnected = false;
        try {
            android.net.ConnectivityManager connectivity =
                    (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.NetworkInfo active = connectivity == null
                    ? null : connectivity.getActiveNetworkInfo();
            networkConnected = active != null && active.isConnected();
            if (networkConnected) {
                String type = active.getType() == android.net.ConnectivityManager.TYPE_WIFI
                        ? "Wi-Fi" : active.getType() == android.net.ConnectivityManager.TYPE_MOBILE
                        ? "Mobile data" : active.getTypeName();
                networkDetails = "Connection: Connected | Type: " + type
                        + " | Android reports an active network connection.";
            } else {
                networkDetails = "Connection: No active network detected. Connect to Wi-Fi or mobile data if internet access is needed.";
            }
        } catch (Exception ignored) {
            networkDetails = "Unable to read network status on this device.";
        }

        boolean powerSaveMode = false;
        int thermalStatus = -1;
        String powerDetails = "Power-management readings are unavailable.";
        try {
            android.os.PowerManager powerManager =
                    (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (powerManager != null) {
                powerSaveMode = powerManager.isPowerSaveMode();
                powerDetails = "Battery saver: " + (powerSaveMode ? "On" : "Off");
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    thermalStatus = powerManager.getCurrentThermalStatus();
                    String thermalLabel;
                    switch (thermalStatus) {
                        case android.os.PowerManager.THERMAL_STATUS_NONE:
                            thermalLabel = "Normal";
                            break;
                        case android.os.PowerManager.THERMAL_STATUS_LIGHT:
                            thermalLabel = "Light";
                            break;
                        case android.os.PowerManager.THERMAL_STATUS_MODERATE:
                            thermalLabel = "Moderate";
                            break;
                        case android.os.PowerManager.THERMAL_STATUS_SEVERE:
                            thermalLabel = "Severe";
                            break;
                        case android.os.PowerManager.THERMAL_STATUS_CRITICAL:
                            thermalLabel = "Critical";
                            break;
                        case android.os.PowerManager.THERMAL_STATUS_EMERGENCY:
                            thermalLabel = "Emergency";
                            break;
                        case android.os.PowerManager.THERMAL_STATUS_SHUTDOWN:
                            thermalLabel = "Shutdown";
                            break;
                        default:
                            thermalLabel = "Not reported";
                            break;
                    }
                    powerDetails += " | Android thermal status: " + thermalLabel;
                } else {
                    powerDetails += " | Thermal status: Not exposed by this Android version";
                }
            }
        } catch (Exception ignored) {
            powerDetails = "Power-management readings could not be retrieved.";
        }

        long cacheBytes = getDirectorySize(getCacheDir());
        if (getExternalCacheDir() != null) {
            cacheBytes += getDirectorySize(getExternalCacheDir());
        }

        int issueCount = 0;
        int assessedChecks = 0;
        int passedChecks = 0;
        int criticalIssues = 0;
        java.util.ArrayList<String> diagnosticLines = new java.util.ArrayList<>();

        // Score only checks with readings; unavailable readings are excluded.
        if (storagePercent >= 0) {
            assessedChecks++;
            if (storagePercent >= 80) {
                issueCount++;
                diagnosticLines.add(storagePercent >= 90
                        ? "ATTENTION — Storage is nearly full. Review large downloads and files you no longer need."
                        : "ATTENTION — Storage space is getting low. Review storage before installing large apps.");
            } else {
                passedChecks++;
                diagnosticLines.add("GOOD — Internal storage has usable free space.");
            }
        } else {
            diagnosticLines.add("NOT ASSESSED — Storage could not be checked.");
        }

        if (ramPercent >= 0 || lowMemory) {
            assessedChecks++;
            if (lowMemory || ramPercent >= 90) {
                issueCount++;
                diagnosticLines.add("ATTENTION — Android reports memory pressure or RAM use is high. Save your work and close apps you are not using if the phone feels slow.");
            } else {
                passedChecks++;
                diagnosticLines.add("GOOD — Android has not flagged low memory and the current RAM reading is below the attention threshold.");
            }
        } else {
            diagnosticLines.add("NOT ASSESSED — RAM could not be checked.");
        }

        boolean batteryCritical = batteryAvailable
                && (batteryHealth == BatteryManager.BATTERY_HEALTH_DEAD || batteryTemperature >= 500);
        boolean batteryAttention = batteryAvailable
                && ((batteryPercent >= 0 && batteryPercent <= 15 && !batteryCharging)
                || batteryTemperature >= 450
                || batteryHealth == BatteryManager.BATTERY_HEALTH_OVERHEAT
                || batteryHealth == BatteryManager.BATTERY_HEALTH_DEAD);
        if (batteryAvailable) {
            assessedChecks++;
            if (batteryCritical) {
                issueCount++;
                criticalIssues++;
                diagnosticLines.add("CRITICAL — Android reports a serious battery condition or very high battery temperature. Stop demanding activity and let the phone cool naturally.");
            } else if (batteryAttention) {
                issueCount++;
                diagnosticLines.add(batteryPercent >= 0 && batteryPercent <= 15 && !batteryCharging
                        ? "ATTENTION — Battery charge is low. Connect a charger soon if you need to keep using the phone."
                        : "ATTENTION — Android reports an elevated battery temperature or battery condition. Reduce demanding activity and check the phone.");
            } else {
                passedChecks++;
                diagnosticLines.add("GOOD — No monitored battery warning condition is currently reported. This is not a battery-capacity test.");
            }
        } else {
            diagnosticLines.add("NOT ASSESSED — Battery sensor reading is unavailable.");
        }

        if (thermalStatus >= 0) {
            assessedChecks++;
            if (thermalStatus >= android.os.PowerManager.THERMAL_STATUS_SEVERE) {
                issueCount++;
                criticalIssues++;
                diagnosticLines.add("CRITICAL — Android reports severe device thermal conditions. Pause demanding activity and allow the phone to cool naturally.");
            } else if (thermalStatus >= android.os.PowerManager.THERMAL_STATUS_MODERATE) {
                issueCount++;
                diagnosticLines.add("ATTENTION — Android reports elevated device temperature. Reduce demanding activity and monitor the phone.");
            } else {
                passedChecks++;
                diagnosticLines.add("GOOD — Android thermal status is normal or light.");
            }
        } else {
            diagnosticLines.add("NOT ASSESSED — Device thermal status is not available through this Android version or device.");
        }

        diagnosticLines.add(powerSaveMode
                ? "POWER — Battery Saver is enabled; background activity or performance may be limited."
                : "POWER — Battery Saver is currently off.");
        diagnosticLines.add(networkConnected
                ? "CONNECTED — Android reports an active network. This does not guarantee every website or service is reachable."
                : "NETWORK — No active connection detected. Connect when online services are required.");


        // Build recommendations only from readings that are actually available.
        // Critical actions are added first, followed by attention items.
        java.util.ArrayList<String> actionPlan = new java.util.ArrayList<>();
        if (batteryCritical) {
            actionPlan.add("CRITICAL — Stop demanding activity and let the phone cool naturally. If Android continues reporting a serious battery condition, stop using the device and seek qualified service.");
        }
        if (thermalStatus >= android.os.PowerManager.THERMAL_STATUS_SEVERE) {
            actionPlan.add("CRITICAL — Pause demanding tasks and allow the phone to cool naturally in a shaded, ventilated place. Do not use water or a refrigerator.");
        }
        if (storagePercent >= 90) {
            actionPlan.add("HIGH PRIORITY — Storage is nearly full. Review large videos, downloads and duplicate files; back up anything important before deleting it.");
        } else if (storagePercent >= 80) {
            actionPlan.add("ATTENTION — Review storage and remove files you no longer need before installing large apps or downloading more content.");
        }
        if (lowMemory || ramPercent >= 90) {
            actionPlan.add("ATTENTION — Android reports memory pressure. Save your work and close apps you are not using if the phone feels slow. P AI will not force-stop apps.");
        }
        if (batteryAvailable && !batteryCritical && batteryPercent >= 0
                && batteryPercent <= 15 && !batteryCharging) {
            actionPlan.add("ATTENTION — Battery charge is low. Connect a suitable charger soon, especially if you need to keep using the phone.");
        } else if (batteryAvailable && !batteryCritical
                && (batteryTemperature >= 450
                || batteryHealth == BatteryManager.BATTERY_HEALTH_OVERHEAT)) {
            actionPlan.add("ATTENTION — Battery temperature or reported condition is elevated. Reduce demanding activity and let the phone cool naturally.");
        }
        if (thermalStatus >= android.os.PowerManager.THERMAL_STATUS_MODERATE
                && thermalStatus < android.os.PowerManager.THERMAL_STATUS_SEVERE) {
            actionPlan.add("ATTENTION — Device temperature is elevated. Reduce demanding activity and monitor the phone until Android reports a lower thermal status.");
        }
        if (actionPlan.isEmpty() && assessedChecks > 0) {
            actionPlan.add("GOOD — No action is needed based on the readings currently available. Refresh the dashboard later or if the phone's behaviour changes.");
        } else if (assessedChecks == 0) {
            actionPlan.add("NOT ASSESSED — There are not enough supported readings to recommend a maintenance action. Check the live readings section or refresh later.");
        }
        if (assessedChecks < 4 && assessedChecks > 0) {
            actionPlan.add("INFO — Some device readings are unavailable. Recommendations above use only the checks P AI could assess; unavailable checks are not treated as failures.");
        }

        int maintenanceScore = assessedChecks > 0 ? passedChecks * 100 / assessedChecks : -1;
        String priorityLabel = criticalIssues > 0 ? "CRITICAL"
                : issueCount > 0 ? "ATTENTION"
                : assessedChecks > 0 ? "GOOD" : "NOT ASSESSED";
        int scoreAccent = criticalIssues > 0 ? PAITheme.DANGER
                : issueCount > 0 ? PAITheme.WARNING : CYAN;

        LinearLayout scorePanel = new LinearLayout(this);
        scorePanel.setOrientation(LinearLayout.VERTICAL);
        scorePanel.setPadding(dp(16), dp(15), dp(16), dp(15));
        scorePanel.setBackground(roundedBackground(PANEL_LIGHT, 16, scoreAccent));
        scorePanel.addView(createText("MAINTENANCE INTELLIGENCE SCORE", 13, CYAN, true));
        TextView scoreValue = createText(maintenanceScore >= 0 ? maintenanceScore + "/100" : "—", 30, WHITE, true);
        scoreValue.setPadding(0, dp(5), 0, dp(2));
        scorePanel.addView(scoreValue);
        scorePanel.addView(createText("PRIORITY: " + priorityLabel, 12, scoreAccent, true));
        TextView scoreExplanation = createText(
                assessedChecks > 0
                        ? passedChecks + " of " + assessedChecks + " assessed checks clear. "
                                + (4 - assessedChecks) + " check(s) not assessed. Score = clear checks divided by assessed checks."
                        : "No supported readings were available, so P AI cannot calculate a score.",
                11, MUTED, false);
        scoreExplanation.setLineSpacing(dp(2), 1.0f);
        LinearLayout.LayoutParams scoreExplanationParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scoreExplanationParams.topMargin = dp(7);
        scorePanel.addView(scoreExplanation, scoreExplanationParams);
        TextView scoreDisclaimer = createText(
                "Indicator based only on the readings shown below; not an official Android diagnosis or hardware certification.",
                10, MUTED, false);
        scoreDisclaimer.setPadding(0, dp(7), 0, 0);
        scorePanel.addView(scoreDisclaimer);
        content.addView(scorePanel);

        LinearLayout healthPanel = new LinearLayout(this);
        healthPanel.setOrientation(LinearLayout.VERTICAL);
        healthPanel.setPadding(dp(16), dp(15), dp(16), dp(15));
        healthPanel.setBackground(roundedBackground(PANEL_LIGHT, 16,
                issueCount > 0 ? Color.rgb(255, 190, 95) : CYAN));

        TextView healthTitle = createText(
                criticalIssues > 0 ? "CRITICAL CONDITION DETECTED"
                        : issueCount > 0 ? "SYSTEM NEEDS ATTENTION"
                        : assessedChecks > 0 ? "SYSTEM CHECK COMPLETE"
                        : "SYSTEM CHECK NOT AVAILABLE",
                15, WHITE, true);
        healthPanel.addView(healthTitle);

        TextView healthSubtitle = createText(
                criticalIssues > 0
                        ? criticalIssues + " critical condition(s) detected. Follow the urgent guidance below."
                        : issueCount > 0
                        ? issueCount + " monitored condition(s) may need your attention."
                        : assessedChecks > 0
                        ? "No monitored warning condition was detected in the available checks."
                        : "The available device readings could not be assessed.",
                12, MUTED, false);
        LinearLayout.LayoutParams healthSubtitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        healthSubtitleParams.topMargin = dp(6);
        healthPanel.addView(healthSubtitle, healthSubtitleParams);
        content.addView(healthPanel);

        // Record distinct maintenance observations to identify recurring conditions.
        String storageHistory = recordMaintenanceObservation("storage",
                storagePercent >= 80, storagePercent >= 90 ? 2 : storagePercent >= 80 ? 1 : 0);
        String memoryHistory = recordMaintenanceObservation("memory",
                lowMemory || ramPercent >= 90, lowMemory || ramPercent >= 90 ? 2 : ramPercent >= 80 ? 1 : 0);
        int batterySeverity = batteryCritical ? 3 : batteryAttention ? 2 : 0;
        String batteryHistory = recordMaintenanceObservation("battery",
                batteryAttention, batterySeverity);
        int thermalSeverity = thermalStatus >= android.os.PowerManager.THERMAL_STATUS_SEVERE ? 3
                : thermalStatus >= android.os.PowerManager.THERMAL_STATUS_MODERATE ? 2 : 0;
        String thermalHistory = recordMaintenanceObservation("thermal",
                thermalSeverity >= 2, thermalSeverity);

        LinearLayout actionPanel = new LinearLayout(this);
        actionPanel.setOrientation(LinearLayout.VERTICAL);
        actionPanel.setPadding(dp(16), dp(15), dp(16), dp(15));
        int actionAccent = criticalIssues > 0 ? Color.rgb(255, 105, 105)
                : issueCount > 0 ? Color.rgb(255, 190, 95) : CYAN;
        actionPanel.setBackground(roundedBackground(PANEL_LIGHT, 16, actionAccent));
        actionPanel.addView(createText("RECOMMENDED ACTION PLAN", 13, CYAN, true));
        TextView actionIntro = createText(
                "Prioritised steps based on the device readings above.",
                11, MUTED, false);
        LinearLayout.LayoutParams actionIntroParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionIntroParams.topMargin = dp(5);
        actionPanel.addView(actionIntro, actionIntroParams);

        for (String action : actionPlan) {
            TextView actionText = createText(action, 12, WHITE, false);
            actionText.setLineSpacing(dp(3), 1.0f);
            actionText.setPadding(dp(11), dp(10), dp(11), dp(10));
            actionText.setBackground(roundedBackground(PANEL, 11, PANEL_LIGHT));
            LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            actionParams.topMargin = dp(8);
            actionPanel.addView(actionText, actionParams);
        }
        LinearLayout.LayoutParams actionPanelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionPanelParams.topMargin = dp(12);
        content.addView(actionPanel, actionPanelParams);

        LinearLayout historyPanel = new LinearLayout(this);
        historyPanel.setOrientation(LinearLayout.VERTICAL);
        historyPanel.setPadding(dp(16), dp(15), dp(16), dp(15));
        historyPanel.setBackground(roundedBackground(PANEL_LIGHT, 16, BLUE));
        historyPanel.addView(createText("MAINTENANCE HISTORY", 13, CYAN, true));
        TextView historyIntro = createText(
                "Warning records stay on this device. Repeats are counted only when observations are at least six hours apart. You control manual clearing below.",
                11, MUTED, false);
        LinearLayout.LayoutParams historyIntroParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        historyIntroParams.topMargin = dp(5);
        historyPanel.addView(historyIntro, historyIntroParams);
        addMaintenanceHistoryRow(historyPanel, "STORAGE", storageHistory);
        addMaintenanceHistoryRow(historyPanel, "MEMORY", memoryHistory);
        addMaintenanceHistoryRow(historyPanel, "BATTERY", batteryHistory);
        addMaintenanceHistoryRow(historyPanel, "THERMAL", thermalHistory);

        TextView clearHistory = createText("CLEAR MAINTENANCE HISTORY", 11, CYAN, true);
        clearHistory.setGravity(Gravity.CENTER);
        clearHistory.setPadding(dp(14), dp(12), dp(14), dp(12));
        clearHistory.setBackground(roundedBackground(PANEL, 10, CYAN));
        clearHistory.setClickable(true);
        clearHistory.setFocusable(true);
        LinearLayout.LayoutParams clearHistoryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clearHistoryParams.topMargin = dp(10);
        historyPanel.addView(clearHistory, clearHistoryParams);
        clearHistory.setOnClickListener(v -> {
            AlertDialog confirm = new AlertDialog.Builder(this)
                    .setTitle("Clear maintenance history?")
                    .setMessage("This permanently clears P AI's locally stored maintenance warning records for storage, memory, battery and thermal status. It does not affect your account, settings, conversations, files or device data.")
                    .setPositiveButton("Clear history", (dialog, which) -> {
                        getSharedPreferences("pai_maintenance_history", MODE_PRIVATE)
                                .edit()
                                .clear()
                                .apply();
                        Toast.makeText(this, "Maintenance history cleared.", Toast.LENGTH_SHORT).show();
                        openTools();
                    })
                    .setNegativeButton("Cancel", null)
                    .create();
            confirm.show();
            PAITheme.styleDialog(confirm, false);
        });

        LinearLayout.LayoutParams historyPanelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        historyPanelParams.topMargin = dp(12);
        content.addView(historyPanel, historyPanelParams);

        TextView readingsTitle = createText("DEVICE STATUS", 13, CYAN, true);
        LinearLayout.LayoutParams sectionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sectionParams.topMargin = dp(20);
        sectionParams.bottomMargin = dp(10);
        content.addView(readingsTitle, sectionParams);

        addDeviceManagerCard(content, "▦", "STORAGE ANALYSIS", storageDetails);
        addDeviceManagerCard(content, "▤", "MEMORY MONITOR", memoryDetails);
        addDeviceManagerCard(content, "ϟ", "BATTERY MONITOR", batteryDetails);
        addFullChargeAlarmControls(content);
        addDeviceManagerCard(content, "⌁", "NETWORK STATUS", networkDetails);
        addDeviceManagerCard(content, "◉", "POWER & THERMAL", powerDetails);

        TextView diagnosticsTitle = createText("HEALTH INSIGHTS", 13, CYAN, true);
        LinearLayout.LayoutParams diagnosticsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        diagnosticsParams.topMargin = dp(8);
        diagnosticsParams.bottomMargin = dp(10);
        content.addView(diagnosticsTitle, diagnosticsParams);

        for (String line : diagnosticLines) {
            TextView diagnostic = createText(line, 12, WHITE, false);
            diagnostic.setLineSpacing(dp(3), 1.0f);
            diagnostic.setPadding(dp(12), dp(11), dp(12), dp(11));
            diagnostic.setBackground(roundedBackground(PANEL, 12, PANEL_LIGHT));
            LinearLayout.LayoutParams diagnosticParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            diagnosticParams.bottomMargin = dp(8);
            content.addView(diagnostic, diagnosticParams);
        }

        TextView maintenanceTitle = createText("P AI MAINTENANCE CENTRE", 15, WHITE, true);
        LinearLayout.LayoutParams maintenanceTitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        maintenanceTitleParams.topMargin = dp(8);
        maintenanceTitleParams.bottomMargin = dp(5);
        content.addView(maintenanceTitle, maintenanceTitleParams);
        content.addView(createText(
                "Smart device care  •  Safe cleanup  •  Live system checks", 11, MUTED, false));

        LinearLayout cleanerFeature = createMaintenanceFeatureCard(
                "🧹", "DEVICE JUNK CLEANER",
                "Scan user-approved folders and review temporary files before deletion.",
                "SCAN STORAGE", CYAN, view -> showJunkCleaner());
        LinearLayout.LayoutParams cleanerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cleanerParams.topMargin = dp(12);
        content.addView(cleanerFeature, cleanerParams);

        LinearLayout toolsRow = new LinearLayout(this);
        toolsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout boostFeature = createMaintenanceFeatureCard(
                "🚀", "SYSTEM BOOST",
                "Check RAM and run safe app-process maintenance.",
                "BOOST", PAITheme.ELECTRIC_BLUE, view -> showSystemBoost());
        LinearLayout coolerFeature = createMaintenanceFeatureCard(
                "🌀", "CPU COOLER",
                "Check thermal status and get safe cooling guidance.",
                "CHECK", CYAN, view -> showCpuCooler());
        LinearLayout.LayoutParams boostParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        boostParams.rightMargin = dp(6);
        toolsRow.addView(boostFeature, boostParams);
        LinearLayout.LayoutParams coolerParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        coolerParams.leftMargin = dp(6);
        toolsRow.addView(coolerFeature, coolerParams);
        LinearLayout.LayoutParams toolsRowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        toolsRowParams.topMargin = dp(10);
        content.addView(toolsRow, toolsRowParams);

        LinearLayout cachePanel = new LinearLayout(this);
        cachePanel.setOrientation(LinearLayout.HORIZONTAL);
        cachePanel.setGravity(Gravity.CENTER_VERTICAL);
        cachePanel.setPadding(dp(12), dp(10), dp(10), dp(10));
        cachePanel.setBackground(roundedBackground(PANEL, 12, CYAN));

        TextView cacheInfo = createText(
                "P AI temporary cache\nCurrent size: " + formatStorage(cacheBytes),
                12, WHITE, true);
        cachePanel.addView(cacheInfo, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView clearCache = createText("CLEAR", 11, CYAN, true);
        clearCache.setGravity(Gravity.CENTER);
        clearCache.setPadding(dp(12), dp(10), dp(12), dp(10));
        clearCache.setBackground(roundedBackground(PANEL_LIGHT, 10, CYAN));
        clearCache.setClickable(true);
        clearCache.setFocusable(true);
        clearCache.setOnClickListener(v -> {
            AlertDialog confirm = new AlertDialog.Builder(this)
                    .setTitle("Clear P AI temporary cache?")
                    .setMessage("Only P AI temporary cache files will be removed. Your account, settings and saved conversations are preserved.")
                    .setPositiveButton("Clear cache", (dialog, which) -> {
                        clearOwnApplicationCache();
                        openTools();
                    })
                    .setNegativeButton("Cancel", null)
                    .create();
            confirm.show();
            PAITheme.styleDialog(confirm, false);
        });
        cachePanel.addView(clearCache);
        LinearLayout.LayoutParams cacheParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cacheParams.bottomMargin = dp(10);
        content.addView(cachePanel, cacheParams);

        addDeviceManagerAction(content, "Open App Manager", "PAI_INTERNAL_APP_MANAGER");
        addDeviceManagerAction(content, "Open full Device Manager", "PAI_INTERNAL_DEVICE_MANAGER");
        addDeviceManagerAction(content, "Android storage settings", Settings.ACTION_INTERNAL_STORAGE_SETTINGS);
        addDeviceManagerAction(content, "Battery and power settings", Settings.ACTION_BATTERY_SAVER_SETTINGS);

        TextView limitation = createText(
                "P AI uses Android's available device readings. It cannot silently clear another app's cache, force-stop protected apps, or delete your personal files. Android remains in control of protected system operations.",
                11, MUTED, false);
        limitation.setLineSpacing(dp(3), 1.0f);
        limitation.setPadding(dp(12), dp(12), dp(12), dp(12));
        limitation.setBackground(roundedBackground(PANEL, 12, BLUE));
        LinearLayout.LayoutParams limitationParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        limitationParams.topMargin = dp(4);
        content.addView(limitation, limitationParams);

        setContentView(root);
    }

    private LinearLayout createMaintenanceFeatureCard(String iconText, String title,
                                                       String description, String action,
                                                       int accent, View.OnClickListener listener) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        card.setBackground(roundedBackground(PANEL, 16, accent));
        card.setClickable(true);
        card.setFocusable(true);
        TextView icon = createText(iconText, 34, accent, true);
        icon.setGravity(Gravity.CENTER);
        card.addView(icon, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        TextView name = createText(title, 12, WHITE, true);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = dp(7);
        card.addView(name, nameParams);
        TextView detail = createText(description, 10, MUTED, false);
        detail.setGravity(Gravity.CENTER);
        detail.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = dp(6);
        card.addView(detail, detailParams);
        TextView actionText = createText(action + "  ›", 10, accent, true);
        actionText.setGravity(Gravity.CENTER);
        actionText.setPadding(0, dp(12), 0, dp(1));
        card.addView(actionText);
        card.setOnClickListener(listener);
        return card;
    }

    // =========================================================
    // OFFLINE FULL-CHARGE ALARM CONTROLS
    // =========================================================

    private void addFullChargeAlarmControls(LinearLayout content) {
        android.content.SharedPreferences prefs = getSharedPreferences(
                "pai_full_charge_alarm", MODE_PRIVATE);
        boolean enabled = prefs.getBoolean("enabled", false);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(14), dp(14), dp(14));
        panel.setBackground(roundedBackground(PANEL, 14, CYAN));

        TextView title = createText("OFFLINE FULL-CHARGE ALARM", 13, CYAN, true);
        panel.addView(title);

        TextView description = createText(
                "P AI monitors charging locally and sounds an alarm when Android reports that the battery is fully charged. Internet is not required.",
                11, WHITE, false);
        description.setLineSpacing(dp(3), 1.0f);
        LinearLayout.LayoutParams descriptionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descriptionParams.topMargin = dp(7);
        panel.addView(description, descriptionParams);

        TextView status = createText(
                enabled ? "STATUS: MONITORING ENABLED" : "STATUS: MONITORING DISABLED",
                11, enabled ? GREEN : MUTED, true);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = dp(10);
        panel.addView(status, statusParams);

        TextView toggle = createText(
                enabled ? "DISABLE MONITORING" : "ENABLE FULL-CHARGE ALARM",
                12, WHITE, true);
        toggle.setGravity(Gravity.CENTER);
        toggle.setPadding(dp(12), dp(13), dp(12), dp(13));
        toggle.setBackground(roundedBackground(PANEL_LIGHT, 10, CYAN));
        toggle.setClickable(true);
        toggle.setFocusable(true);
        LinearLayout.LayoutParams toggleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        toggleParams.topMargin = dp(11);
        panel.addView(toggle, toggleParams);

        toggle.setOnClickListener(v -> {
            boolean currentlyEnabled = getSharedPreferences(
                    "pai_full_charge_alarm", MODE_PRIVATE)
                    .getBoolean("enabled", false);
            String action = currentlyEnabled
                    ? FullChargeAlarmService.ACTION_DISABLE
                    : FullChargeAlarmService.ACTION_ENABLE;
            if (!currentlyEnabled
                    && !requestFullChargeAlarmActionIfNeeded(action)) {
                return;
            }
            startFullChargeAlarmService(action);
            boolean newState = !currentlyEnabled;
            status.setText(newState
                    ? "STATUS: MONITORING ENABLED — RUNNING OFFLINE"
                    : "STATUS: MONITORING DISABLED");
            status.setTextColor(newState ? GREEN : MUTED);
            toggle.setText(newState
                    ? "DISABLE MONITORING" : "ENABLE FULL-CHARGE ALARM");
            Toast.makeText(this, newState
                    ? "P AI full-charge monitoring enabled."
                    : "P AI full-charge monitoring disabled.",
                    Toast.LENGTH_SHORT).show();
        });

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsParams.topMargin = dp(9);
        panel.addView(actions, actionsParams);

        TextView test = createText("TEST ALARM", 11, CYAN, true);
        test.setGravity(Gravity.CENTER);
        test.setPadding(dp(8), dp(12), dp(8), dp(12));
        test.setBackground(roundedBackground(PANEL, 9, PANEL_LIGHT));
        test.setClickable(true);
        test.setFocusable(true);
        actions.addView(test, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        test.setOnClickListener(v -> {
            if (!requestFullChargeAlarmActionIfNeeded(
                    FullChargeAlarmService.ACTION_TEST)) {
                return;
            }
            startFullChargeAlarmService(FullChargeAlarmService.ACTION_TEST);
            Toast.makeText(this, "Testing the offline alarm sound.", Toast.LENGTH_SHORT).show();
        });

        TextView stop = createText("STOP ALARM", 11, WHITE, true);
        stop.setGravity(Gravity.CENTER);
        stop.setPadding(dp(8), dp(12), dp(8), dp(12));
        stop.setBackground(roundedBackground(PANEL_LIGHT, 9, CYAN));
        stop.setClickable(true);
        stop.setFocusable(true);
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        stopParams.leftMargin = dp(8);
        actions.addView(stop, stopParams);
        stop.setOnClickListener(v ->
                startFullChargeAlarmService(FullChargeAlarmService.ACTION_DISMISS));

        TextView note = createText(
                "The alarm rings once per charging session and resets when the charger is unplugged. On Xiaomi/Redmi phones, allow Autostart and set P AI battery use to No restrictions where those options are available.",
                10, MUTED, false);
        note.setLineSpacing(dp(2), 1.0f);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noteParams.topMargin = dp(10);
        panel.addView(note, noteParams);

        TextView appSettings = createText("OPEN P AI BACKGROUND SETTINGS", 11, CYAN, true);
        appSettings.setGravity(Gravity.CENTER);
        appSettings.setPadding(dp(10), dp(12), dp(10), dp(12));
        appSettings.setBackground(roundedBackground(PANEL_LIGHT, 9, CYAN));
        appSettings.setClickable(true);
        appSettings.setFocusable(true);
        LinearLayout.LayoutParams settingsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        settingsParams.topMargin = dp(9);
        panel.addView(appSettings, settingsParams);
        appSettings.setOnClickListener(v -> openFullChargeBackgroundSettings());

        LinearLayout.LayoutParams panelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        panelParams.topMargin = dp(10);
        panelParams.bottomMargin = dp(8);
        content.addView(panel, panelParams);
    }

    private void openFullChargeBackgroundSettings() {
        try {
            Intent settingsIntent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            settingsIntent.setData(android.net.Uri.parse("package:" + getPackageName()));
            startActivity(settingsIntent);
        } catch (Exception exception) {
            Toast.makeText(this,
                    "Unable to open P AI app settings on this device.",
                    Toast.LENGTH_LONG).show();
            android.util.Log.e("PAI_CHARGE_ALARM",
                    "Could not open app background settings.", exception);
        }
    }

    private boolean requestFullChargeAlarmActionIfNeeded(String action) {
        if (Build.VERSION.SDK_INT < 33
                || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) {
            return true;
        }

        pendingFullChargeAlarmAction = action;
        requestPermissions(
                new String[]{Manifest.permission.POST_NOTIFICATIONS},
                REQUEST_FULL_CHARGE_NOTIFICATION_PERMISSION);
        return false;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode != REQUEST_FULL_CHARGE_NOTIFICATION_PERMISSION) {
            return;
        }

        String action = pendingFullChargeAlarmAction;
        pendingFullChargeAlarmAction = null;

        if (action == null) {
            return;
        }

        if (grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startFullChargeAlarmService(action);
            if (FullChargeAlarmService.ACTION_ENABLE.equals(action)) {
                buildDashboard();
                updateDeviceInformation();
                Toast.makeText(this,
                        "P AI full-charge monitoring enabled.",
                        Toast.LENGTH_SHORT).show();
            } else if (FullChargeAlarmService.ACTION_TEST.equals(action)) {
                Toast.makeText(this,
                        "Testing the offline alarm sound.",
                        Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this,
                    "Allow P AI notifications to use the full-charge monitor reliably.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void startFullChargeAlarmService(String action) {
        Intent serviceIntent = new Intent(this, FullChargeAlarmService.class);
        serviceIntent.setAction(action);
        try {
            if (FullChargeAlarmService.ACTION_DISABLE.equals(action)
                    || FullChargeAlarmService.ACTION_DISMISS.equals(action)) {
                startService(serviceIntent);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent);
            } else {
                startService(serviceIntent);
            }
        } catch (Exception exception) {
            Toast.makeText(this,
                    "Unable to start battery monitoring. Check P AI background permissions.",
                    Toast.LENGTH_LONG).show();
            android.util.Log.e("PAI_CHARGE_ALARM",
                    "Could not start full-charge alarm service.", exception);
        }
    }

    // =========================================================
    // PREFERENCES
    // =========================================================

    private void openPreferences() {
        deviceManagerOpen = true;

        FrameLayout root = new FrameLayout(this);
        root.setBackground(PAITheme.createTechBackground());

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        root.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(12), dp(16), dp(12));
        header.setBackground(PAITheme.createTechBarBackground());

        TextView back = createText("‹", 32, CYAN, true);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Back to dashboard");
        header.addView(back, new LinearLayout.LayoutParams(dp(42), dp(46)));
        back.setOnClickListener(v -> returnToDashboard());

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        heading.addView(createText("Settings", 21, WHITE, true));
        heading.addView(createText("Personalise and manage P AI", 11, MUTED, false));
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        headingParams.leftMargin = dp(10);
        header.addView(heading, headingParams);
        page.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(28));
        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout identity = new LinearLayout(this);
        identity.setOrientation(LinearLayout.HORIZONTAL);
        identity.setGravity(Gravity.CENTER_VERTICAL);
        identity.setPadding(dp(14), dp(15), dp(14), dp(15));
        identity.setBackground(roundedBackground(PANEL, 16, PANEL_LIGHT));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.p_ai_launcher);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        identity.addView(logo, new LinearLayout.LayoutParams(dp(54), dp(54)));
        LinearLayout identityText = new LinearLayout(this);
        identityText.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams identityTextParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        identityTextParams.leftMargin = dp(12);
        identity.addView(identityText, identityTextParams);
        identityText.addView(createText("P AI System Manager", 16, WHITE, true));
        identityText.addView(createText("Your smart assistant and device manager", 11, MUTED, false));
        LinearLayout.LayoutParams identityParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        identityParams.bottomMargin = dp(18);
        content.addView(identity, identityParams);

        LinearLayout appearance = addSettingsSection(content, "APPEARANCE");
        addSettingsRow(appearance, "◐", "Chat theme and appearance",
                "Choose dark, light or system appearance", this::showChatThemeSettings, true);

        LinearLayout assistant = addSettingsSection(content, "VOICE & ASSISTANCE");
        addSettingsRow(assistant, "♫", "Voice settings",
                "Microphone access and speech input", this::showVoiceSettingsDialog, true);

        LinearLayout device = addSettingsSection(content, "DEVICE MANAGEMENT");
        addSettingsRow(device, "⚙", "Maintenance Centre",
                "Scan, boost and safely maintain your device", this::openTools, false);
        addSettingsRow(device, "▦", "Storage Manager",
                "Analyse storage and manage safe cleanup", this::openAdvancedStorageManagement, false);
        addSettingsRow(device, "▤", "Device Manager",
                "View memory, battery and device information", this::openDeviceManager, false);
        addSettingsRow(device, "▣", "App Management",
                "View and launch installed applications", this::openAppManager, true);

        LinearLayout account = addSettingsSection(content, "ACCOUNT & PRIVACY");
        addSettingsRow(account, "●", "Account",
                "View your signed-in account", this::openAccountSettings, false);
        addSettingsRow(account, "◆", "Privacy and security",
                "Your account and personal data protections",
                this::showPrivacyInformation, true);

        LinearLayout loginSecurity = addSettingsSection(content, "LOGIN SECURITY");
        addSettingsRow(loginSecurity, "◎", "Biometric unlock",
                "Use fingerprint or supported face recognition when opening P AI",
                this::manageBiometricUnlock, true);

        LinearLayout about = addSettingsSection(content, "ABOUT");
        addSettingsRow(about, "ⓘ", "About P AI",
                "Application information and version", this::showHelpAndAbout, true);

        setContentView(root);
    }

    private void manageBiometricUnlock() {
        if (sessionManager == null) {
            sessionManager = AuthSessionManager.getInstance(this);
        }

        sessionManager.getSavedAccount(result -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;

            if (result == null || !result.success
                    || result.userId == null || result.userId.trim().isEmpty()) {
                showMessage("Unable to verify the signed-in account.");
                return;
            }

            String userId = result.userId;
            boolean enabled = BiometricLoginManager.isEnabledForUser(
                    MainActivity.this, userId);

            if (!BiometricLoginManager.isAvailable(MainActivity.this)) {
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Biometric authentication unavailable")
                        .setMessage("Set up fingerprint or face recognition in your Android phone's security settings, then try again. Automatic session sign-in remains available.")
                        .setPositiveButton("Open security settings", (dialog, which) -> {
                            try {
                                startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
                            } catch (Exception exception) {
                                showMessage("Android security settings could not be opened.");
                            }
                        })
                        .setNegativeButton("Close", null)
                        .show();
                return;
            }

            String title = enabled
                    ? "Disable biometric unlock?"
                    : "Enable biometric unlock?";
            String message = enabled
                    ? "P AI will stop asking for biometric verification and restore your saved session automatically."
                    : "Use your fingerprint or supported face recognition to unlock P AI on this device.";

            new AlertDialog.Builder(MainActivity.this)
                    .setTitle(title)
                    .setMessage(message)
                    .setPositiveButton(enabled ? "Disable" : "Enable",
                            (dialog, which) -> BiometricLoginManager.authenticate(
                                    MainActivity.this,
                                    enabled ? "Confirm biometric change" : "Enable P AI biometric unlock",
                                    "Verify your identity to continue.",
                                    "Cancel",
                                    (success, errorMessage) -> runOnUiThread(() -> {
                                        if (isFinishing() || isDestroyed()) return;
                                        if (success) {
                                            BiometricLoginManager.setEnabledForUser(
                                                    MainActivity.this, userId, !enabled);
                                            showMessage(enabled
                                                    ? "Biometric unlock disabled."
                                                    : "Biometric unlock enabled.");
                                        } else {
                                            showMessage("No changes were made to biometric settings.");
                                        }
                                    })))
                    .setNegativeButton("Cancel", null)
                    .show();
        }));
    }

    private void showVoiceSettingsDialog() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("VOICE & MICROPHONE")
                .setMessage(
                        "Voice input is available from the Chat tab. Open Chat and tap the microphone button. "
                                + "Android may ask for microphone permission when you use speech input. "
                                + "You can deny permission and continue typing. "
                                + "This setting does not start background wake-word listening.")
                .setPositiveButton("CLOSE", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, false);
    }

    private void showPrivacyInformation() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("PRIVACY & SECURITY")
                .setMessage(
                        "ACCOUNT & MEMORY\\nSaved P AI memories are associated with your signed-in account. "
                                + "Sign out when you do not want this device to keep an active account session.\\n\\n"
                                + "CONTACTS\\nContact lookup and nickname preferences are handled on this device "
                                + "for the contact features you choose to use.\\n\\n"
                                + "DEVICE ACCESS\\nAndroid controls microphone, contacts and storage permissions. "
                                + "You can review or change app permissions in Android Settings. "
                                + "P AI does not silently clear other apps' data or cache.")
                .setPositiveButton("ANDROID APP SETTINGS", (created, which) -> {
                    try {
                        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + getPackageName()));
                        startActivity(intent);
                    } catch (Exception exception) {
                        showMessage("Android app settings could not be opened.");
                    }
                })
                .setNegativeButton("CLOSE", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, false);
    }

    private void showChatThemeSettings() {
        android.content.SharedPreferences preferences =
                getSharedPreferences("pai_preferences", MODE_PRIVATE);
        String currentMode = preferences.getString("theme_mode", "dark");
        int selected = "light".equalsIgnoreCase(currentMode) ? 1
                : ("system".equalsIgnoreCase(currentMode) ? 2 : 0);
        String[] options = {"Dark", "Light", "Use device setting"};

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("CHAT APPEARANCE")
                .setSingleChoiceItems(options, selected, (created, which) -> {
                    String mode = which == 1 ? "light" : (which == 2 ? "system" : "dark");
                    preferences.edit().putString("theme_mode", mode).apply();
                    created.dismiss();
                    openChat();
                    Toast.makeText(this, "Chat appearance updated.",
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("CANCEL", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, false);
    }

    private LinearLayout addSettingsSection(LinearLayout content, String heading) {
        TextView title = createText(heading, 12, CYAN, true);
        title.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.topMargin = dp(14);
        titleParams.bottomMargin = dp(8);
        content.addView(title, titleParams);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(2), dp(12), dp(2));
        card.setBackground(roundedBackground(PANEL, 15, PANEL_LIGHT));
        content.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    private void addSettingsRow(LinearLayout card, String icon, String title,
                                String description, Runnable action, boolean last) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(5), dp(12), dp(3), dp(12));
        row.setClickable(true);
        row.setFocusable(true);

        TextView iconView = createText(icon, 21, CYAN, true);
        iconView.setGravity(Gravity.CENTER);
        iconView.setBackground(roundedBackground(PANEL_LIGHT, 11,
                PAITheme.CARD_ACCENT));
        row.addView(iconView, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams labelsParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        labelsParams.leftMargin = dp(10);
        row.addView(labels, labelsParams);
        labels.addView(createText(title, 14, WHITE, true));
        TextView detail = createText(description, 11, MUTED, false);
        detail.setMaxLines(2);
        labels.addView(detail);

        TextView arrow = createText("›", 27, MUTED, false);
        arrow.setGravity(Gravity.CENTER);
        row.addView(arrow, new LinearLayout.LayoutParams(dp(28), dp(42)));
        row.setOnClickListener(v -> action.run());
        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (!last) {
            View divider = new View(this);
            divider.setBackgroundColor(Color.rgb(43, 66, 91));
            LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
            dividerParams.leftMargin = dp(48);
            card.addView(divider, dividerParams);
        }
    }

    // =========================================================
    // ACCOUNT SETTINGS
    // =========================================================

    private void openAccountSettings() {

        if (sessionManager == null) {
            sessionManager = AuthSessionManager.getInstance(this);
        }

        Toast.makeText(this, "Loading account details...", Toast.LENGTH_SHORT).show();

        sessionManager.getSavedAccount(result -> {
            if (isFinishing() || isDestroyed()) return;

            if (result == null || !result.success) {
                showInformationDialog(
                        "Account Settings",
                        result == null || result.message == null
                                ? "Unable to load account details. Please sign in again."
                                : result.message
                );
                return;
            }

            String displayName = result.fullName == null || result.fullName.trim().isEmpty()
                    ? "Not provided" : result.fullName.trim();
            String displayEmail = result.email == null || result.email.trim().isEmpty()
                    ? "Not available" : result.email.trim();

            LinearLayout accountContent = new LinearLayout(this);
            accountContent.setOrientation(LinearLayout.VERTICAL);
            accountContent.setPadding(dp(20), dp(12), dp(20), dp(8));

            LinearLayout identityCard = new LinearLayout(this);
            identityCard.setOrientation(LinearLayout.HORIZONTAL);
            identityCard.setGravity(Gravity.CENTER_VERTICAL);
            identityCard.setPadding(dp(16), dp(16), dp(16), dp(16));
            GradientDrawable identityBackground = new GradientDrawable();
            identityBackground.setColor(PANEL);
            identityBackground.setCornerRadius(dp(18));
            identityBackground.setStroke(dp(1), Color.argb(75, Color.red(CYAN), Color.green(CYAN), Color.blue(CYAN)));
            identityCard.setBackground(identityBackground);

            TextView avatar = new TextView(this);
            String initial = "Not provided".equals(displayName)
                    ? "P" : displayName.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
            avatar.setText(initial);
            avatar.setTextColor(WHITE);
            avatar.setTextSize(22);
            avatar.setTypeface(null, android.graphics.Typeface.BOLD);
            avatar.setGravity(Gravity.CENTER);
            GradientDrawable avatarBackground = new GradientDrawable();
            avatarBackground.setColor(PAITheme.AVATAR);
            avatarBackground.setShape(GradientDrawable.OVAL);
            avatar.setBackground(avatarBackground);
            identityCard.addView(avatar, new LinearLayout.LayoutParams(dp(52), dp(52)));

            LinearLayout identityText = new LinearLayout(this);
            identityText.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams identityTextParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            identityTextParams.leftMargin = dp(14);
            identityCard.addView(identityText, identityTextParams);

            TextView nameView = new TextView(this);
            nameView.setText(displayName);
            nameView.setTextColor(WHITE);
            nameView.setTextSize(17);
            nameView.setTypeface(null, android.graphics.Typeface.BOLD);
            identityText.addView(nameView);

            TextView signedInView = new TextView(this);
            signedInView.setText("SIGNED IN");
            signedInView.setTextColor(CYAN);
            signedInView.setTextSize(11);
            signedInView.setLetterSpacing(0.08f);
            LinearLayout.LayoutParams signedInParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            signedInParams.topMargin = dp(5);
            identityText.addView(signedInView, signedInParams);

            accountContent.addView(identityCard);

            TextView detailsHeading = new TextView(this);
            detailsHeading.setText("ACCOUNT DETAILS");
            detailsHeading.setTextColor(MUTED);
            detailsHeading.setTextSize(11);
            detailsHeading.setLetterSpacing(0.09f);
            LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            headingParams.topMargin = dp(22);
            headingParams.bottomMargin = dp(8);
            accountContent.addView(detailsHeading, headingParams);

            addAccountDetailRow(accountContent, "Full name", displayName);
            addAccountDetailRow(accountContent, "Email address", displayEmail);
            addAccountDetailRow(accountContent, "Session status", "Active on this device");

            TextView securityNote = new TextView(this);
            securityNote.setText("Your sign-in session is stored using P AI's encrypted session storage. You can sign out at any time.");
            securityNote.setTextColor(MUTED);
            securityNote.setTextSize(12);
            securityNote.setLineSpacing(dp(3), 1f);
            LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            noteParams.topMargin = dp(14);
            accountContent.addView(securityNote, noteParams);

            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("Account")
                    .setView(accountContent)
                    .setNegativeButton("Close", null)
                    .setPositiveButton("Log out", (clickedDialog, which) -> showLogoutNotice())
                    .create();
            dialog.show();
            PAITheme.styleDialog(dialog, false);
        });
    }

    private void addAccountDetailRow(LinearLayout parent, String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(9), 0, dp(9));

        TextView labelView = new TextView(this);
        labelView.setText(label);
        labelView.setTextColor(MUTED);
        labelView.setTextSize(11);
        row.addView(labelView);

        TextView valueView = new TextView(this);
        valueView.setText(value);
        valueView.setTextColor(WHITE);
        valueView.setTextSize(14);
        valueView.setTextIsSelectable(true);
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        valueParams.topMargin = dp(3);
        row.addView(valueView, valueParams);

        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    // =========================================================
    // LOGOUT
    // =========================================================

    private void showLogoutNotice() {

        if (signingOut) return;

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Log Out")
                .setMessage(
                        "Are you sure you want to sign out of P AI on this device?"
                )
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Log Out", (clickedDialog, which) ->
                        performSecureLogout())
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, false);

    }

    private void performSecureLogout() {

        if (signingOut) return;

        signingOut = true;
        showMessage("Signing out securely...");

        if (sessionManager == null) {
            sessionManager = AuthSessionManager.getInstance(this);
        }

        sessionManager.signOut(result -> {
            if (isFinishing() || isDestroyed()) return;

            String message = result != null && result.success
                    ? "You have been signed out."
                    : "Your local session has been cleared. Please sign in again.";

            Toast.makeText(
                    MainActivity.this,
                    message,
                    Toast.LENGTH_LONG
            ).show();

            Intent intent = new Intent(
                    MainActivity.this,
                    AuthActivity.class
            );
            intent.setFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TASK
            );
            startActivity(intent);
            finish();
        });
    }

    // =========================================================
    // HELP AND ABOUT
    // =========================================================

    private void showHelpAndAbout() {
        String versionName = "Not available";
        try {
            android.content.pm.PackageInfo packageInfo =
                    getPackageManager().getPackageInfo(getPackageName(), 0);
            if (packageInfo.versionName != null && !packageInfo.versionName.trim().isEmpty()) {
                versionName = packageInfo.versionName;
            }
        } catch (Exception exception) {
            android.util.Log.w("PAI_ABOUT", "Unable to read application version.", exception);
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("ABOUT P AI SYSTEM MANAGER")
                .setMessage(
                        "P AI System Manager\\n\\n"
                                + "Your intelligent personal assistant and device manager.\\n\\n"
                                + "Installed version: " + versionName + "\\n\\n"
                                + "Developed by P Graphics."
                )
                .setPositiveButton("CLOSE", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, false);
    }

    // =========================================================
    // DEVICE INFORMATION
    // =========================================================

    private void updateDeviceInformation() {

        updateStorageInformation();

        updateRamInformation();

        updateBatteryInformation();

        updateAndroidInformation();
    }

    // =========================================================
    // STORAGE
    // =========================================================

    private void updateStorageInformation() {

        try {

            StatFs stat = new StatFs(
                    Environment.getDataDirectory().getPath()
            );

            long available =
                    stat.getAvailableBytes();

            storageValue.setText(
                    formatStorage(available)
            );

        } catch (Exception e) {

            storageValue.setText("--");
        }
    }

    private void showStorageInformation() {
        openAdvancedStorageManagement();
    }

    // =========================================================
    // ADVANCED STORAGE MANAGEMENT
    // =========================================================

    private void openAdvancedStorageManagement() {
        deviceManagerOpen = true;
        long total = 0L;
        long available = 0L;
        long used = 0L;
        int usagePercent = -1;
        String storageStatus = "Storage readings are unavailable.";
        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
            total = stat.getTotalBytes();
            available = stat.getAvailableBytes();
            used = Math.max(0L, total - available);
            usagePercent = total > 0L ? (int) (used * 100L / total) : -1;
            storageStatus = usagePercent >= 90
                    ? "Critical space pressure — review files soon."
                    : usagePercent >= 80
                    ? "Storage is getting low — review large files."
                    : "Storage space is currently available.";
        } catch (Exception exception) {
            android.util.Log.e("PAI_STORAGE", "Unable to read storage statistics.", exception);
        }

        // Measure separate directory groups so cache is never counted twice.
        // These are estimates of accessible P AI directories, not Android's full app-size figure.
        long appDataBytes = 0L;
        long appCacheBytes = 0L;
        long appExternalBytes = 0L;
        try {
            appDataBytes += getDirectorySize(getFilesDir());
            appDataBytes += getDirectorySize(getNoBackupFilesDir());
            java.io.File dataDirectory = getDataDir();
            appDataBytes += getDirectorySize(new java.io.File(dataDirectory, "databases"));
            appDataBytes += getDirectorySize(new java.io.File(dataDirectory, "shared_prefs"));

            appCacheBytes += getDirectorySize(getCacheDir());
            appCacheBytes += getDirectorySize(getCodeCacheDir());
            java.io.File[] externalCacheDirectories = getExternalCacheDirs();
            if (externalCacheDirectories != null) {
                for (java.io.File directory : externalCacheDirectories) {
                    appCacheBytes += getDirectorySize(directory);
                }
            }

            java.io.File[] externalFileDirectories = getExternalFilesDirs(null);
            if (externalFileDirectories != null) {
                for (java.io.File directory : externalFileDirectories) {
                    appExternalBytes += getDirectorySize(directory);
                }
            }
        } catch (Exception exception) {
            android.util.Log.w("PAI_STORAGE", "Unable to calculate all P AI storage usage.", exception);
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackground(PAITheme.createTechBackground());
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        root.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(14), dp(16), dp(14));
        header.setBackground(PAITheme.createTechBarBackground());

        TextView back = createText("‹", 32, CYAN, true);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Back to dashboard");
        header.addView(back, new LinearLayout.LayoutParams(dp(42), dp(44)));
        back.setOnClickListener(v -> returnToDashboard());

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        heading.addView(createText("STORAGE MANAGER", 17, WHITE, true));
        heading.addView(createText("Storage overview and safe cleanup", 11, MUTED, false));
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        headingParams.leftMargin = dp(8);
        header.addView(heading, headingParams);

        TextView refresh = createText("↻", 25, CYAN, true);
        refresh.setGravity(Gravity.CENTER);
        refresh.setBackground(roundedBackground(PANEL_LIGHT, 12, CYAN));
        refresh.setClickable(true);
        refresh.setFocusable(true);
        refresh.setOnClickListener(v -> openAdvancedStorageManagement());
        header.addView(refresh, new LinearLayout.LayoutParams(dp(42), dp(42)));
        page.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(26));
        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        TextView intro = createText(
                "See available space, review P AI's measured storage use and open Android tools for your personal files.",
                13, WHITE, false);
        intro.setLineSpacing(dp(3), 1.0f);
        intro.setPadding(dp(4), dp(2), dp(4), dp(12));
        content.addView(intro);

        addDeviceManagerCard(content, "▦", "INTERNAL STORAGE",
                "Total capacity: " + formatStorage(total)
                        + "\nUsed space: " + formatStorage(used)
                        + "\nAvailable space: " + formatStorage(available)
                        + "\nUsage: " + (usagePercent >= 0 ? usagePercent + "%" : "Unavailable")
                        + "\nStatus: " + storageStatus);

        addDeviceManagerCard(content, "◈", "P AI STORAGE FOOTPRINT",
                "Private app files (excluding cache): " + formatStorage(appDataBytes)
                        + "\nTemporary cache (internal + external): " + formatStorage(appCacheBytes)
                        + "\nExternal app files: " + formatStorage(appExternalBytes)
                        + "\nThese are separate measured directory groups; cache is not included in private app files. Some Android-managed data may not be included. External app files are separate from internal private files.");

        TextView overviewTitle = createText("STORAGE OVERVIEW", 13, CYAN, true);
        overviewTitle.setLetterSpacing(0.04f);
        LinearLayout.LayoutParams overviewTitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        overviewTitleParams.topMargin = dp(4);
        overviewTitleParams.bottomMargin = dp(9);
        content.addView(overviewTitle, overviewTitleParams);

        LinearLayout overviewCard = new LinearLayout(this);
        overviewCard.setOrientation(LinearLayout.VERTICAL);
        overviewCard.setPadding(dp(14), dp(13), dp(14), dp(13));
        overviewCard.setBackground(roundedBackground(PANEL, 13, PANEL_LIGHT));

        TextView usageLabel = createText(
                usagePercent >= 0 ? "INTERNAL STORAGE USED  •  " + usagePercent + "%"
                        : "INTERNAL STORAGE USAGE UNAVAILABLE",
                11, WHITE, true);
        overviewCard.addView(usageLabel);

        android.widget.ProgressBar usageBar = new android.widget.ProgressBar(
                this, null, android.R.attr.progressBarStyleHorizontal);
        usageBar.setMax(100);
        usageBar.setProgress(usagePercent >= 0 ? Math.min(100, Math.max(0, usagePercent)) : 0);
        usageBar.setProgressTintList(android.content.res.ColorStateList.valueOf(CYAN));
        usageBar.setIndeterminate(false);
        LinearLayout.LayoutParams usageBarParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(9));
        usageBarParams.topMargin = dp(10);
        usageBarParams.bottomMargin = dp(10);
        overviewCard.addView(usageBar, usageBarParams);

        TextView capacityLabel = createText(
                formatStorage(used) + " used  •  " + formatStorage(available) + " available",
                10, MUTED, false);
        overviewCard.addView(capacityLabel);

        LinearLayout.LayoutParams overviewCardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        overviewCardParams.bottomMargin = dp(12);
        content.addView(overviewCard, overviewCardParams);

        TextView actionsTitle = createText("CLEANUP & FILE TOOLS", 13, CYAN, true);
        LinearLayout.LayoutParams actionsTitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsTitleParams.topMargin = dp(18);
        actionsTitleParams.bottomMargin = dp(9);
        content.addView(actionsTitle, actionsTitleParams);

        addStorageActionButton(content, "OPEN ANDROID STORAGE",
                "Let Android show device-wide storage categories and its recommended cleanup options.",
                v -> openAndroidStorageSettings());
        addStorageActionButton(content, "FIND LARGE FILES IN A FOLDER",
                "Choose a folder using Android's secure folder picker. P AI reads file names and sizes only, then lists the largest items. Nothing is deleted.",
                v -> openStorageFileBrowser());
        addStorageActionButton(content, "CLEAR P AI CACHE",
                "Remove only P AI's temporary cache files. Chat history, account data and personal files are not targeted.",
                v -> new AlertDialog.Builder(this)
                        .setTitle("Clear P AI temporary cache?")
                        .setMessage("This removes temporary files created by P AI. It does not clear other apps' caches or delete your personal documents.")
                        .setPositiveButton("Clear cache", (dialog, which) -> {
                            clearOwnApplicationCache();
                            new android.os.Handler(getMainLooper()).postDelayed(
                                    () -> openAdvancedStorageManagement(), 350L);
                        })
                        .setNegativeButton("Cancel", null)
                        .show());

        TextView limitation = createText(
                "YOUR FILES STAY IN YOUR CONTROL\nP AI only clears its own temporary cache after your confirmation. Folder analysis does not delete anything. Android controls cleanup for other apps and protected system storage.",
                11, MUTED, false);
        limitation.setLineSpacing(dp(3), 1.0f);
        limitation.setPadding(dp(12), dp(12), dp(12), dp(12));
        limitation.setBackground(roundedBackground(PANEL, 12, PANEL_LIGHT));
        LinearLayout.LayoutParams limitationParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        limitationParams.topMargin = dp(14);
        content.addView(limitation, limitationParams);

        setContentView(root);
    }

    private void addStorageActionButton(LinearLayout parent, String title,
                                        String description,
                                        View.OnClickListener listener) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(13), dp(12), dp(13), dp(12));
        card.setBackground(roundedBackground(PANEL, 12, CYAN));
        card.setClickable(true);
        card.setFocusable(true);
        card.addView(createText(title, 12, CYAN, true));
        TextView detail = createText(description, 10, MUTED, false);
        detail.setLineSpacing(dp(2), 1.0f);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = dp(5);
        card.addView(detail, detailParams);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(8);
        parent.addView(card, params);
        card.setOnClickListener(listener);
    }

    private void openAndroidStorageSettings() {
        try {
            Intent intent = new Intent("android.settings.INTERNAL_STORAGE_SETTINGS");
            if (intent.resolveActivity(getPackageManager()) == null) {
                intent = new Intent(Settings.ACTION_SETTINGS);
            }
            startActivity(intent);
        } catch (Exception exception) {
            showMessage("Android storage settings could not be opened on this device.");
            android.util.Log.e("PAI_STORAGE", "Unable to open storage settings.", exception);
        }
    }

    private void openStorageFileBrowser() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(intent, REQUEST_STORAGE_TREE);
        } catch (Exception exception) {
            showMessage("Android's folder picker could not be opened.");
            android.util.Log.e("PAI_STORAGE", "Unable to open folder picker.", exception);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQUEST_APK_INSPECTION) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                inspectSelectedApk(data.getData());
            }
            return;
        }

        if (requestCode == REQUEST_DEVICE_FILE_SCAN) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                startDeviceFileScan(data);
            }
            return;
        }

        if (requestCode == REQUEST_JUNK_CLEANER_TREE) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                startJunkScan(data);
            }
            return;
        }

        if (requestCode != REQUEST_STORAGE_TREE || resultCode != RESULT_OK
                || data == null || data.getData() == null) {
            return;
        }

        Uri treeUri = data.getData();
        int grantedFlags = data.getFlags()
                & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try {
            getContentResolver().takePersistableUriPermission(treeUri, grantedFlags);
        } catch (Exception exception) {
            android.util.Log.w("PAI_STORAGE",
                    "Folder permission could not be persisted; scanning with the temporary grant.",
                    exception);
        }

        Toast.makeText(this, "Analysing the selected folder. Please wait.",
                Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            StorageScanResult result = scanSelectedStorageTree(treeUri);
            runOnUiThread(() -> showStorageScanResults(result));
        }, "PAI-Storage-Scanner").start();
    }


    /**
     * Starts a read-only content scan inside a folder explicitly selected by the user.
     * This computes file fingerprints and coverage; it does not claim malware detection
     * until trusted threat definitions are integrated.
     */
    private void showAntivirusScanOptions() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(16), dp(18), dp(20));
        root.setBackground(PAITheme.createTechBackground());
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = createText("‹", 34, CYAN, true);
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(48)));
        back.setOnClickListener(v -> showSecurityCenter());
        header.addView(createText("P AI ANTIVIRUS", 17, WHITE, true));
        root.addView(header);
        TextView intro = createText("Choose the scan depth. Android's folder screen is used only to grant P AI access to shared storage. The scan and all results run inside P AI.", 12, MUTED, false);
        LinearLayout.LayoutParams introParams = new LinearLayout.LayoutParams(-1, -2);
        introParams.topMargin = dp(14);
        root.addView(intro, introParams);
        addAntivirusModeCard(root, "⚡ QUICK SCAN",
                "Checks common folders: Downloads, Documents, DCIM, Pictures, Movies and Music.",
                "QUICK");
        addAntivirusModeCard(root, "🔎 DEEP SCAN",
                "Checks all files and folders available under the shared-storage folder you select. Android-protected locations remain inaccessible.",
                "DEEP");
        setContentView(root);
    }

    private void addAntivirusModeCard(LinearLayout parent, String title,
                                      String description, String mode) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(15), dp(16), dp(15));
        card.setBackground(roundedBackground(Color.rgb(8, 43, 78), 17, CYAN));
        card.addView(createText(title, 15, WHITE, true));
        TextView detail = createText(description, 11, MUTED, false);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
        detailParams.topMargin = dp(7);
        card.addView(detail, detailParams);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(14);
        parent.addView(card, params);
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> {
            pendingDeviceScanMode = mode;
            openDeviceFileScanPicker();
        });
    }

    private void openDeviceFileScanPicker() {
        openDeviceFileScanPicker(false);
    }

    private void openDeviceFileScanPicker(boolean forceNewLocation) {
        String saved = forceNewLocation ? null : getSharedPreferences("pai_antivirus", MODE_PRIVATE)
                .getString("shared_storage_tree_uri", null);
        if (saved != null) {
            Uri savedUri = Uri.parse(saved);
            boolean permissionValid = false;
            for (android.content.UriPermission permission
                    : getContentResolver().getPersistedUriPermissions()) {
                if (savedUri.equals(permission.getUri())
                        && permission.isReadPermission()
                        && permission.isWritePermission()) {
                    permissionValid = true;
                    break;
                }
            }
            if (permissionValid) {
                startDeviceFileScan(savedUri);
                return;
            }
            getSharedPreferences("pai_antivirus", MODE_PRIVATE).edit()
                    .remove("shared_storage_tree_uri").apply();
        }
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(picker, REQUEST_DEVICE_FILE_SCAN);
        } catch (Exception exception) {
            showMessage("Android could not open the folder access screen.");
        }
    }

    private void startDeviceFileScan(Intent data) {
        Uri treeUri = data.getData();
        if (treeUri == null) {
            showMessage("No folder was selected. Please choose a folder and try again.");
            return;
        }
        int grantedFlags = data.getFlags()
                & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        if ((grantedFlags & Intent.FLAG_GRANT_READ_URI_PERMISSION) == 0) {
            showMessage("P AI did not receive permission to read this folder. Please select it again.");
            return;
        }
        boolean writeGranted = (grantedFlags & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0;
        try {
            getContentResolver().takePersistableUriPermission(treeUri, grantedFlags);
            getSharedPreferences("pai_antivirus", MODE_PRIVATE).edit()
                    .putString("shared_storage_tree_uri", treeUri.toString()).apply();
        } catch (Exception exception) {
            android.util.Log.w("PAI_DEVICE_SCAN",
                    "Could not persist folder access; using the temporary permission.", exception);
        }
        if (!writeGranted) {
            showMessage("Folder access is read-only. Scanning is available, but quarantine and deletion may require granting write access.");
        }
        startDeviceFileScan(treeUri);
    }

    private void startDeviceFileScan(Uri treeUri) {
        String scanMode = pendingDeviceScanMode;
        pendingDeviceScanMode = "DEEP";
        antivirusScanCancellationRequested = false;
        showAntivirusScanningDialog();
        new Thread(() -> {
            DeviceFileScanResult result;
            try {
                result = scanSelectedDeviceFolder(treeUri, scanMode,
                        (files, folders, bytes) -> {
                            if (files % 10 == 0 || files == 1) {
                                runOnUiThread(() -> updateAntivirusScanProgress(
                                        files, folders, bytes));
                            }
                        });
            } catch (Exception scanError) {
                android.util.Log.e("PAI_DEVICE_SCAN", "Selected-folder antivirus scan failed.",
                        scanError);
                result = new DeviceFileScanResult();
                result.scanMode = "QUICK".equals(scanMode) ? "Quick scan" : "Deep scan";
                result.inaccessibleFolders++;
            }
            result.cancelled = result.cancelled || antivirusScanCancellationRequested;
            DeviceFileScanResult completed = result;
            runOnUiThread(() -> {
                dismissAntivirusScanningDialog();
                showDeviceFileScanReport(completed);
            });
        }, "PAI-Device-File-Scan").start();
    }

    private void updateAntivirusScanProgress(int files, int folders, long bytes) {
        if (activeAntivirusScanStatus == null || isFinishing() || isDestroyed()) return;
        activeAntivirusScanStatus.setText(
                "Files fingerprinted: " + files
                        + "\nFolders discovered: " + folders
                        + "\nData read: " + formatStorage(bytes)
                        + "\n\nScanning accessible files. Keep P AI open.");
    }

    private DeviceFileScanResult scanSelectedDeviceFolder(
            Uri treeUri, String scanMode, DeviceScanProgressListener progressListener) {
        DeviceFileScanResult result = new DeviceFileScanResult();
        result.scanMode = "QUICK".equals(scanMode) ? "Quick scan" : "Deep scan";
        ArrayDeque<StorageScanNode> pending = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        boolean quickScanRootIsCommonFolder = false;
        try {
            String rootId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId);
            if ("QUICK".equals(scanMode)) {
                try (Cursor rootCursor = getContentResolver().query(
                        rootUri,
                        new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                        null, null, null)) {
                    if (rootCursor != null && rootCursor.moveToFirst()) {
                        int rootNameColumn = rootCursor.getColumnIndex(
                                DocumentsContract.Document.COLUMN_DISPLAY_NAME);
                        if (rootNameColumn >= 0) {
                            quickScanRootIsCommonFolder = isQuickScanFolder(
                                    rootCursor.getString(rootNameColumn));
                        }
                    }
                } catch (Exception metadataError) {
                    android.util.Log.w("PAI_DEVICE_SCAN",
                            "Could not identify the selected folder name for quick-scan scope.",
                            metadataError);
                }
            }
            pending.add(new StorageScanNode(rootUri, 0));
            visited.add(rootId);
        } catch (Exception exception) {
            result.inaccessibleFolders++;
            return result;
        }

        String[] projection = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
        };
        int documents = 0;
        while (!pending.isEmpty() && !antivirusScanCancellationRequested) {
            StorageScanNode node = pending.removeFirst();
            if (node.depth > MAX_STORAGE_SCAN_DEPTH) {
                result.documentLimitReached = true;
                continue;
            }
            try {
                String parentId = DocumentsContract.getDocumentId(node.documentUri);
                Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                        treeUri, parentId);
                try (Cursor cursor = getContentResolver().query(
                        childrenUri, projection, null, null, null)) {
                    if (cursor == null) {
                        result.inaccessibleFolders++;
                        continue;
                    }
                    int idCol = cursor.getColumnIndex(
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID);
                    int mimeCol = cursor.getColumnIndex(
                            DocumentsContract.Document.COLUMN_MIME_TYPE);
                    int nameCol = cursor.getColumnIndex(
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME);
                    int sizeCol = cursor.getColumnIndex(
                            DocumentsContract.Document.COLUMN_SIZE);
                    while (cursor.moveToNext() && !antivirusScanCancellationRequested) {
                        documents++;
                        if (documents > MAX_DEVICE_SCAN_DOCUMENTS) {
                            result.documentLimitReached = true;
                            pending.clear();
                            break;
                        }
                        String childId = idCol >= 0 ? cursor.getString(idCol) : null;
                        String mime = mimeCol >= 0 ? cursor.getString(mimeCol) : null;
                        String name = nameCol >= 0 ? cursor.getString(nameCol) : "Unnamed file";
                        long reportedSize = sizeCol >= 0 && !cursor.isNull(sizeCol)
                                ? Math.max(0L, cursor.getLong(sizeCol)) : -1L;
                        if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                            if (node.depth == 0 && "QUICK".equals(scanMode)
                                    && !quickScanRootIsCommonFolder
                                    && !isQuickScanFolder(name)) {
                                continue;
                            }
                            result.foldersFound++;
                            if (progressListener != null && result.foldersFound % 5 == 0) {
                                progressListener.onProgress(result.filesHashed,
                                        result.foldersFound, result.bytesHashed);
                            }
                            if (childId != null && visited.add(childId)) {
                                Uri childUri = DocumentsContract.buildDocumentUriUsingTree(
                                        treeUri, childId);
                                pending.addLast(new StorageScanNode(childUri, node.depth + 1));
                            }
                            continue;
                        }
                        result.filesFound++;
                        if (reportedSize > MAX_DEVICE_SCAN_FILE_BYTES) {
                            result.oversizedFiles++;
                            continue;
                        }
                        if (result.bytesHashed >= MAX_DEVICE_SCAN_BYTES) {
                            result.byteLimitReached = true;
                            pending.clear();
                            break;
                        }
                        if (childId == null) {
                            result.unreadableFiles++;
                            continue;
                        }
                        Uri fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId);
                        try (InputStream input = getContentResolver().openInputStream(fileUri)) {
                            if (input == null) {
                                result.unreadableFiles++;
                                continue;
                            }
                            MessageDigest digest = MessageDigest.getInstance("SHA-256");
                            byte[] buffer = new byte[32768];
                            long fileBytes = 0L;
                            int read;
                            boolean fileSizeLimitExceeded = false;
                            while (!antivirusScanCancellationRequested
                                    && (read = input.read(buffer)) != -1) {
                                fileBytes += read;
                                if (fileBytes > MAX_DEVICE_SCAN_FILE_BYTES) {
                                    fileSizeLimitExceeded = true;
                                    break;
                                }
                                if (result.bytesHashed + fileBytes > MAX_DEVICE_SCAN_BYTES) {
                                    result.byteLimitReached = true;
                                    break;
                                }
                                digest.update(buffer, 0, read);
                            }
                            if (antivirusScanCancellationRequested) {
                                result.cancelled = true;
                                break;
                            }
                            if (fileSizeLimitExceeded) {
                                result.oversizedFiles++;
                                // Stop when a provider reports no size and the stream exceeds
                                // the per-file cap, without misreporting the total scan cap.
                                pending.clear();
                                break;
                            }
                            if (result.byteLimitReached) {
                                result.unreadableFiles++;
                                pending.clear();
                                break;
                            }
                            result.bytesHashed += fileBytes;
                            result.filesHashed++;
                            StringBuilder hex = new StringBuilder();
                            for (byte value : digest.digest()) {
                                hex.append(String.format(java.util.Locale.US, "%02x",
                                        value & 0xff));
                            }
                            String sha256 = hex.toString();
                            MalwareSignatureDatabase.Signature signature =
                                    MalwareSignatureDatabase.findBySha256(sha256);
                            if (signature != null) {
                                if (signature.isMalware()) {
                                    result.malwareSignatureMatches++;
                                    result.threats.add(new DeviceFileThreat(
                                            new DeviceFileFingerprint(name, sha256, fileUri,
                                                    DocumentsContract.buildDocumentUriUsingTree(
                                                            treeUri, parentId), treeUri),
                                            "Local malware signature"));
                                } else {
                                    result.testPatternMatches++;
                                }
                                if (result.detections.size() < 30) {
                                    result.detections.add(name + " — "
                                            + signature.getClassification() + ": "
                                            + signature.getName() + "\nSHA-256: " + sha256
                                            + "\n" + signature.getDescription());
                                }
                            }
                            if (result.sampleFingerprints.size() < 12) {
                                result.sampleFingerprints.add(name + "\nSHA-256: " + sha256);
                            }
                            if (result.onlineCandidates.size() < MAX_ONLINE_LOOKUPS_PER_SCAN) {
                                result.onlineCandidates.add(new DeviceFileFingerprint(name, sha256,
                                        fileUri, DocumentsContract.buildDocumentUriUsingTree(
                                                treeUri, parentId), treeUri));
                            }
                            if (progressListener != null) {
                                progressListener.onProgress(result.filesHashed,
                                        result.foldersFound, result.bytesHashed);
                            }
                        } catch (Exception fileException) {
                            result.unreadableFiles++;
                            android.util.Log.w("PAI_DEVICE_SCAN",
                                    "A selected file could not be fingerprinted.", fileException);
                        }
                    }
                }
            } catch (Exception folderException) {
                result.inaccessibleFolders++;
                android.util.Log.w("PAI_DEVICE_SCAN",
                        "A selected folder could not be read.", folderException);
            }
        }
        result.cancelled = antivirusScanCancellationRequested;
        if (progressListener != null) {
            progressListener.onProgress(result.filesHashed,
                    result.foldersFound, result.bytesHashed);
        }
        return result;
    }

    private boolean isQuickScanFolder(String name) {
        if (name == null) return false;
        String normalized = name.trim().toLowerCase(java.util.Locale.US);
        return normalized.equals("download") || normalized.equals("downloads")
                || normalized.equals("documents") || normalized.equals("dcim")
                || normalized.equals("pictures") || normalized.equals("movies")
                || normalized.equals("music");
    }

    private void showDeviceFileScanReport(DeviceFileScanResult result) {
        if (isFinishing() || isDestroyed()) return;
        StringBuilder report = new StringBuilder();
        report.append(result.scanMode.toUpperCase(java.util.Locale.US)).append("\n\n")
                .append("Files discovered: ").append(result.filesFound).append("\n")
                .append("Files fingerprinted: ").append(result.filesHashed).append("\n")
                .append("Folders discovered: ").append(result.foldersFound).append("\n")
                .append("Data read: ").append(formatStorage(result.bytesHashed)).append("\n")
                .append("Files not read: ").append(result.unreadableFiles).append("\n")
                .append("Oversized files skipped: ").append(result.oversizedFiles).append("\n")
                .append("Folders inaccessible: ").append(result.inaccessibleFolders)
                .append("\n\nLOCAL SIGNATURE DATABASE: ")
                .append(MalwareSignatureDatabase.VERSION)
                .append("\nConfirmed malware signatures: ")
                .append(MalwareSignatureDatabase.getConfirmedMalwareCount())
                .append("\nKnown malware matches: ").append(result.malwareSignatureMatches)
                .append("\nAntivirus test-pattern matches: ").append(result.testPatternMatches);
        if (!result.detections.isEmpty()) {
            report.append("\n\nSIGNATURE MATCH DETAILS");
            for (String detection : result.detections) {
                report.append("\n\n").append(detection);
            }
        }
        if (result.documentLimitReached) {
            report.append("\nDocument/depth safety limit reached.");
        }
        if (result.byteLimitReached) {
            report.append("\nTotal scan data limit reached (512 MB). Remaining files were not scanned.");
        }
        if (result.oversizedFiles > 0) {
            report.append("\nPer-file size limit reached (100 MB). Oversized files were skipped.");
        }
        if (!result.sampleFingerprints.isEmpty()) {
            report.append("\n\nSAMPLE SHA-256 FINGERPRINTS");
            for (String fingerprint : result.sampleFingerprints) {
                report.append("\n\n").append(fingerprint);
            }
        }
        if (result.onlineLookups > 0 || result.onlineErrors > 0) {
            report.append("\n\nONLINE THREAT INTELLIGENCE (MalwareBazaar)")
                    .append("\nFingerprints checked: ").append(result.onlineLookups)
                    .append("\nKnown malware matches: ").append(result.onlineKnownMalware)
                    .append("\nNo provider record: ").append(result.onlineNoMatch)
                    .append("\nLookup errors: ").append(result.onlineErrors);
            for (String detection : result.onlineDetections) {
                report.append("\n\n").append(detection);
            }
            report.append("\nA no-match result is not proof that a file is safe.");
        }
        if (result.cancelled) {
            report.append("\n\nSCAN CANCELLED BY USER. The figures above are partial results only.");
        }
        report.append("\n\nDETECTION LIMITS: The local catalogue currently contains the harmless EICAR test pattern only. Online checking is optional and checks at most ")
                .append(MAX_ONLINE_LOOKUPS_PER_SCAN)
                .append(" selected file fingerprints per scan. Only SHA-256 hashes are sent; file contents and file names are not uploaded. A no-match result is UNKNOWN, not certified clean. No files were changed, deleted, installed or uploaded. Android-protected app data and system areas are outside this scan.");
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(18));
        root.setBackground(PAITheme.createTechBackground());
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = createText("‹", 34, CYAN, true);
        top.addView(back, new LinearLayout.LayoutParams(dp(44), dp(48)));
        back.setOnClickListener(v -> showSecurityCenter());
        top.addView(createText("P AI SCAN REPORT", 16, WHITE, true));
        root.addView(top);
        boolean incomplete = result.cancelled || result.filesHashed == 0
                || result.unreadableFiles > 0 || result.oversizedFiles > 0
                || result.inaccessibleFolders > 0 || result.documentLimitReached
                || result.byteLimitReached;
        String verdictText = result.cancelled
                ? "SCAN CANCELLED — PARTIAL RESULTS"
                : (!result.threats.isEmpty()
                    ? "SECURITY ALERT — THREAT MATCH FOUND"
                    : (incomplete ? "NO KNOWN MATCHES — INCOMPLETE SCAN"
                        : "NO KNOWN MATCHES IN SCANNED FILES"));
        int verdictColor = result.cancelled ? MUTED
                : (!result.threats.isEmpty() ? Color.rgb(255, 110, 100) : CYAN);
        TextView verdict = createText(verdictText, 13, verdictColor, true);
        verdict.setPadding(dp(12), dp(12), dp(12), dp(12));
        verdict.setBackground(roundedBackground(PANEL, 14, result.threats.isEmpty() ? CYAN : Color.rgb(255, 110, 100)));
        LinearLayout.LayoutParams verdictParams = new LinearLayout.LayoutParams(-1, -2);
        verdictParams.topMargin = dp(10);
        root.addView(verdict, verdictParams);
        ScrollView reportScroll = new ScrollView(this);
        TextView reportText = createText(report.toString(), 11, WHITE, false);
        reportText.setPadding(dp(12), dp(14), dp(12), dp(14));
        reportText.setBackground(roundedBackground(PANEL, 14, Color.rgb(30, 65, 92)));
        reportScroll.addView(reportText);
        LinearLayout.LayoutParams reportParams = new LinearLayout.LayoutParams(-1, 0, 1f);
        reportParams.topMargin = dp(12);
        root.addView(reportScroll, reportParams);
        if (!result.threats.isEmpty()) {
            addAntivirusReportAction(root, "REVIEW DETECTED THREATS (" + result.threats.size() + ")",
                    () -> showThreatActions(result));
        }
        if (!result.onlineCandidates.isEmpty() && !result.onlineLookupStarted) {
            addAntivirusReportAction(root, "CHECK ONLINE (MAX 5 HASHES)",
                    () -> confirmOnlineThreatLookup(result));
        } else if (result.onlineCandidates.isEmpty()) {
            TextView noOnlineCheck = createText(
                    "ONLINE CHECK UNAVAILABLE — No files were fingerprinted in this scan.",
                    10, MUTED, false);
            noOnlineCheck.setPadding(dp(10), dp(9), dp(10), dp(9));
            root.addView(noOnlineCheck);
        }
        addAntivirusReportAction(root, "SCAN ANOTHER LOCATION", () -> {
            pendingDeviceScanMode = result.scanMode.startsWith("Quick") ? "QUICK" : "DEEP";
            openDeviceFileScanPicker(true);
        });
        setContentView(root);
    }

    private void addAntivirusReportAction(LinearLayout parent, String label, Runnable action) {
        TextView button = createText(label, 12, WHITE, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), dp(13), dp(12), dp(13));
        button.setBackground(roundedBackground(Color.rgb(8, 43, 78), 13, CYAN));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(9);
        parent.addView(button, params);
        button.setClickable(true);
        button.setFocusable(true);
        button.setOnClickListener(v -> action.run());
    }

    private void showThreatActions(DeviceFileScanResult result) {
        if (result == null || result.threats.isEmpty()) {
            if (result != null) showDeviceFileScanReport(result);
            return;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(18));
        root.setBackground(PAITheme.createTechBackground());

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = createText("‹", 34, CYAN, true);
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(48)));
        back.setOnClickListener(v -> showDeviceFileScanReport(result));
        header.addView(createText("THREAT REVIEW", 16, WHITE, true));
        root.addView(header);

        TextView intro = createText(
                "Review each detected file. P AI will not change, quarantine or delete anything unless you choose an action.",
                11, MUTED, false);
        LinearLayout.LayoutParams introParams = new LinearLayout.LayoutParams(-1, -2);
        introParams.topMargin = dp(8);
        root.addView(intro, introParams);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < result.threats.size(); i++) {
            DeviceFileThreat threat = result.threats.get(i);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(13), dp(12), dp(13), dp(12));
            card.setBackground(roundedBackground(PANEL, 13, Color.rgb(220, 82, 78)));
            TextView name = createText("⚠ " + threat.name, 12, WHITE, true);
            card.addView(name);
            TextView source = createText(threat.source + "\nTap to review available actions.",
                    10, MUTED, false);
            LinearLayout.LayoutParams sourceParams = new LinearLayout.LayoutParams(-1, -2);
            sourceParams.topMargin = dp(6);
            card.addView(source, sourceParams);
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
            cardParams.topMargin = dp(8);
            list.addView(card, cardParams);
            card.setClickable(true);
            card.setFocusable(true);
            card.setOnClickListener(v -> showThreatFileActions(result, threat));
        }
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        addAntivirusReportAction(root, "BACK TO SCAN REPORT",
                () -> showDeviceFileScanReport(result));
        setContentView(root);
    }

    private void showThreatFileActions(DeviceFileScanResult result,
                                          DeviceFileThreat threat) {
        if (threat == null) return;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(18));
        root.setBackground(PAITheme.createTechBackground());

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = createText("‹", 34, CYAN, true);
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(48)));
        back.setOnClickListener(v -> showThreatActions(result));
        header.addView(createText("DETECTED FILE", 16, WHITE, true));
        root.addView(header);

        TextView details = createText(
                "FILE: " + threat.name + "\n\nDETECTION SOURCE: " + threat.source
                        + "\n\nChoose what P AI should do. Quarantine attempts to move only this file into a PAI_Quarantine folder in the selected storage location. If the storage provider does not support moving files, the file will remain untouched.",
                12, WHITE, false);
        details.setPadding(dp(14), dp(16), dp(14), dp(16));
        details.setBackground(roundedBackground(PANEL, 14, Color.rgb(220, 82, 78)));
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
        detailParams.topMargin = dp(16);
        root.addView(details, detailParams);

        addAntivirusReportAction(root, "QUARANTINE FILE",
                () -> confirmThreatQuarantine(result, threat));
        addAntivirusReportAction(root, "DELETE FILE",
                () -> confirmThreatDeletion(result, threat));
        addAntivirusReportAction(root, "KEEP FILE UNCHANGED",
                () -> showThreatActions(result));
        setContentView(root);
    }

    private void confirmThreatQuarantine(DeviceFileScanResult result,
                                         DeviceFileThreat threat) {
        if (result == null || threat == null) return;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(18));
        root.setBackground(PAITheme.createTechBackground());

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = createText("‹", 34, CYAN, true);
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(48)));
        back.setOnClickListener(v -> showThreatFileActions(result, threat));
        header.addView(createText("CONFIRM QUARANTINE", 16, WHITE, true));
        root.addView(header);

        TextView warning = createText(
                "P AI is about to move this file into a PAI_Quarantine folder in the selected storage location. The file will be moved only after you confirm. If Android or the storage provider refuses the move, P AI will report the failure and will not intentionally delete the original file.\n\n"
                        + threat.name,
                12, WHITE, false);
        warning.setPadding(dp(14), dp(16), dp(14), dp(16));
        warning.setBackground(roundedBackground(PANEL, 14, CYAN));
        LinearLayout.LayoutParams warningParams = new LinearLayout.LayoutParams(-1, -2);
        warningParams.topMargin = dp(16);
        root.addView(warning, warningParams);

        addAntivirusReportAction(root, "CONFIRM — MOVE TO QUARANTINE",
                () -> quarantineThreatFile(result, threat));
        addAntivirusReportAction(root, "CANCEL — KEEP FILE",
                () -> showThreatFileActions(result, threat));
        setContentView(root);
    }

    private void quarantineThreatFile(DeviceFileScanResult result,
                                     DeviceFileThreat threat) {
        new Thread(() -> {
            String outcome;
            boolean quarantined = false;
            try {
                Uri quarantineFolder = DocumentsContract.createDocument(
                        getContentResolver(), threat.parentUri,
                        DocumentsContract.Document.MIME_TYPE_DIR, "PAI_Quarantine");
                if (quarantineFolder == null) {
                    throw new java.io.IOException("Storage provider refused to create quarantine folder.");
                }
                Uri moved = DocumentsContract.moveDocument(getContentResolver(),
                        threat.fileUri, threat.parentUri, quarantineFolder);
                quarantined = moved != null;
                outcome = !quarantined
                        ? "QUARANTINE NOT COMPLETED\n\nP AI could not move the file. It has been left in its original location."
                        : "QUARANTINED\n\n" + threat.name
                        + "\n\nThe file was moved into PAI_Quarantine.";
            } catch (Exception exception) {
                Log.w("PAI_ANTIVIRUS", "Quarantine operation was not supported or failed.", exception);
                outcome = "QUARANTINE NOT COMPLETED\n\nThe file has not been intentionally deleted. "
                        + "Your storage provider may not support secure file moves. You can try Delete "
                        + "or leave the file untouched.";
            }
            final String message = outcome;
            final boolean success = quarantined;
            runOnUiThread(() -> {
                if (success && result != null) result.threats.remove(threat);
                showAntivirusOperationResult(result, "P AI QUARANTINE RESULT", message);
            });
        }, "PAI-Threat-Quarantine").start();
    }

    private void showAntivirusOperationResult(DeviceFileScanResult result,
                                              String title, String message) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(18));
        root.setBackground(PAITheme.createTechBackground());

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = createText("‹", 34, CYAN, true);
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(48)));
        back.setOnClickListener(v -> showDeviceFileScanReport(result));
        header.addView(createText(title, 15, WHITE, true));
        root.addView(header);

        TextView outcome = createText(message, 12, WHITE, false);
        outcome.setPadding(dp(14), dp(16), dp(14), dp(16));
        outcome.setBackground(roundedBackground(PANEL, 14, CYAN));
        LinearLayout.LayoutParams outcomeParams = new LinearLayout.LayoutParams(-1, -2);
        outcomeParams.topMargin = dp(16);
        root.addView(outcome, outcomeParams);
        addAntivirusReportAction(root, "RETURN TO SCAN REPORT",
                () -> showDeviceFileScanReport(result));
        if (result != null && !result.threats.isEmpty()) {
            addAntivirusReportAction(root, "REVIEW REMAINING THREATS",
                    () -> showThreatActions(result));
        }
        setContentView(root);
    }

    private void confirmThreatDeletion(DeviceFileScanResult result,
                                       DeviceFileThreat threat) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(18));
        root.setBackground(PAITheme.createTechBackground());

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = createText("‹", 34, CYAN, true);
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(48)));
        back.setOnClickListener(v -> showThreatFileActions(result, threat));
        header.addView(createText("CONFIRM DELETION", 16, WHITE, true));
        root.addView(header);

        TextView warning = createText(
                "You are about to permanently delete this detected file. This action may not be reversible.\n\n"
                        + threat.name + "\n\nP AI will delete only this selected file after you confirm.",
                12, WHITE, false);
        warning.setPadding(dp(14), dp(16), dp(14), dp(16));
        warning.setBackground(roundedBackground(PANEL, 14, Color.rgb(220, 82, 78)));
        LinearLayout.LayoutParams warningParams = new LinearLayout.LayoutParams(-1, -2);
        warningParams.topMargin = dp(16);
        root.addView(warning, warningParams);

        addAntivirusReportAction(root, "CONFIRM — DELETE THIS FILE",
                () -> deleteThreatFile(result, threat));
        addAntivirusReportAction(root, "CANCEL — KEEP FILE",
                () -> showThreatFileActions(result, threat));
        setContentView(root);
    }

    private void deleteThreatFile(DeviceFileScanResult result,
                                 DeviceFileThreat threat) {
        new Thread(() -> {
            boolean deleted = false;
            try {
                deleted = DocumentsContract.deleteDocument(
                        getContentResolver(), threat.fileUri);
            } catch (Exception exception) {
                Log.w("PAI_ANTIVIRUS", "User-approved threat deletion failed.", exception);
            }
            final boolean success = deleted;
            runOnUiThread(() -> {
                if (success && result != null) result.threats.remove(threat);
                showAntivirusOperationResult(result,
                        "P AI THREAT REMOVAL",
                        success ? "THREAT FILE DELETED\n\n" + threat.name
                                : "P AI could not delete this file. It remains in its original location.");
            });
        }, "PAI-Threat-Delete").start();
    }

    private void confirmOnlineThreatLookup(DeviceFileScanResult result) {
        if (result == null || result.onlineCandidates.isEmpty()) {
            showMessage("No file fingerprints are available for online checking.");
            return;
        }
        if (result.onlineLookupStarted) {
            showMessage("Online checking has already been used for this scan.");
            return;
        }

        int count = result.onlineCandidates.size();
        AlertDialog consent = new AlertDialog.Builder(this)
                .setTitle("Online threat-intelligence check")
                .setMessage("With your permission, P AI will send up to " + count
                        + " SHA-256 fingerprints from this scan to the P AI security backend, "
                        + "which will query MalwareBazaar. File contents and file names are not sent. "
                        + "A hash can still identify a file, so this is an optional privacy-sensitive "
                        + "lookup. No file will be changed or deleted. Continue?")
                .setPositiveButton("Allow hash-only check",
                        (dialog, which) -> runOnlineThreatLookup(result))
                .setNegativeButton("Cancel", null)
                .create();
        consent.show();
        PAITheme.styleDialog(consent, false);
    }

    private void runOnlineThreatLookup(DeviceFileScanResult result) {
        if (result == null || result.onlineLookupStarted) return;
        // Enforce the five-hash limit across the entire scan, not per button tap.
        result.onlineLookupStarted = true;
        showMessage("P AI is checking selected fingerprints online. Please wait.");
        new Thread(() -> {
            try {
                String accessToken = sessionManager.getValidAccessTokenForRequest();
                for (DeviceFileFingerprint fingerprint : result.onlineCandidates) {
                    try {
                        result.onlineLookups++;
                        org.json.JSONObject response = MalwareIntelligenceClient.lookup(
                                fingerprint.sha256, accessToken);
                        String verdict = response.optString("verdict", "");
                        if ("KNOWN_MALWARE".equals(verdict)) {
                            result.onlineKnownMalware++;
                            String signature = response.optString("signature", "");
                            String fileType = response.optString("fileType", "");
                            StringBuilder detail = new StringBuilder();
                            detail.append("CONFIRMED HASH MATCH: ").append(fingerprint.name)
                                    .append("\nSHA-256: ").append(fingerprint.sha256);
                            if (!signature.isEmpty()) detail.append("\nSignature: ").append(signature);
                            if (!fileType.isEmpty()) detail.append("\nFile type: ").append(fileType);
                            result.onlineDetections.add(detail.toString());
                            for (DeviceFileFingerprint candidate : result.onlineCandidates) {
                                if (candidate.sha256.equals(fingerprint.sha256)) {
                                    result.threats.add(new DeviceFileThreat(candidate,
                                            "MalwareBazaar confirmed hash match"));
                                    break;
                                }
                            }
                        } else if ("NO_MATCH".equals(verdict)) {
                            result.onlineNoMatch++;
                        } else {
                            result.onlineErrors++;
                        }
                    } catch (Exception lookupError) {
                        result.onlineErrors++;
                        android.util.Log.w("PAI_THREAT_INTEL",
                                "A hash-only threat-intelligence lookup failed.",
                                lookupError);
                    }
                }
            } catch (Exception sessionError) {
                result.onlineErrors += result.onlineCandidates.size();
                result.onlineDetections.add(
                        "Online checking could not start. Please sign in again and retry.");
                android.util.Log.w("PAI_THREAT_INTEL",
                        "Secure session unavailable for threat-intelligence lookup.",
                        sessionError);
            }

            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    showDeviceFileScanReport(result);
                }
            });
        }, "PAI-Online-Threat-Lookup").start();
    }

    private void openApkInspectionPicker() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.setType("application/vnd.android.package-archive");
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(picker, REQUEST_APK_INSPECTION);
        } catch (Exception exception) {
            showMessage("The Android file picker could not be opened.");
        }
    }

    /**
     * Reads an APK selected by the user. The file is never installed or uploaded.
     * Findings are permission/signature metadata, not a definitive malware verdict.
     */
    private void inspectSelectedApk(Uri apkUri) {
        Toast.makeText(this, "Inspecting selected APK…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String report;
            String temporaryApkPath = null;
            try {
                android.content.pm.PackageInfo packageInfo;
                int packageFlags = Build.VERSION.SDK_INT >= 28
                        ? PackageManager.GET_PERMISSIONS | PackageManager.GET_SIGNING_CERTIFICATES
                        : PackageManager.GET_PERMISSIONS | PackageManager.GET_SIGNATURES;
                temporaryApkPath = copyUriToDisplayPathNotRequired(apkUri);
                packageInfo = getPackageManager().getPackageArchiveInfo(
                        temporaryApkPath, packageFlags);
                if (packageInfo == null || packageInfo.applicationInfo == null) {
                    report = "P AI could not read this file as a valid Android APK.\n\n"
                            + "Choose an APK file, not a ZIP, XAPK or application bundle.";
                } else {
                    String packageName = packageInfo.packageName == null
                            ? "Not available" : packageInfo.packageName;
                    String appName;
                    try {
                        CharSequence archiveLabel =
                                packageInfo.applicationInfo.loadLabel(getPackageManager());
                        appName = archiveLabel == null ? packageName : archiveLabel.toString();
                    } catch (RuntimeException labelException) {
                        appName = packageName;
                    }
                    String version = packageInfo.versionName == null
                            ? "Not provided" : packageInfo.versionName;
                    StringBuilder details = new StringBuilder();
                    details.append("APK METADATA INSPECTION\n\n")
                            .append("App name: ").append(appName).append("\n")
                            .append("Package: ").append(packageName).append("\n")
                            .append("Version: ").append(version).append("\n")
                            .append("Target SDK: ").append(packageInfo.applicationInfo.targetSdkVersion)
                            .append("\n");

                    String[] requested = packageInfo.requestedPermissions;
                    ArrayList<String> sensitive = new ArrayList<>();
                    Set<String> requestedSensitiveNames = new HashSet<>();
                    if (requested != null) {
                        for (String permission : requested) {
                            if (isSensitiveRuntimePermission(permission)) {
                                sensitive.add(permissionLabel(permission));
                                requestedSensitiveNames.add(permission);
                            }
                        }
                    }
                    details.append("Sensitive permissions requested: ")
                            .append(sensitive.size()).append("\n");
                    if (sensitive.isEmpty()) {
                        details.append("No permissions from P AI's sensitive-permission review list were found.\n");
                    } else {
                        details.append("\nREQUESTED SENSITIVE PERMISSIONS\n");
                        for (String permission : sensitive) {
                            details.append("• ").append(permission).append("\n");
                        }
                    }
                    details.append("\nPERMISSION RISK INDICATORS\n")
                            .append(buildPermissionRiskAssessment(requestedSensitiveNames))
                            .append("\n");

                    java.io.File inspectedApk = new java.io.File(temporaryApkPath);
                    String certificateReport = getApkSigningCertificateReport(packageInfo);
                    details.append("\nAPK file size: ")
                            .append(inspectedApk.length()).append(" bytes\n")
                            .append(certificateReport).append("\n")
                            .append("APK file SHA-256: ")
                            .append(getFileSha256(inspectedApk)).append("\n\n")
                            .append("The file size and SHA-256 above refer to the exact temporary APK copy parsed by P AI. A certificate fingerprint identifies the signer; it does not by itself prove the signer is trustworthy. Compare it with a fingerprint published by the app's official developer if available.")
                            .append("\n\nThis is a static metadata and permission inspection, not a full malware scan. P AI does not execute, install or upload the APK.");
                    report = details.toString();
                }
            } catch (Exception exception) {
                android.util.Log.e("PAI_APK_INSPECT", "APK inspection failed.", exception);
                report = "P AI could not complete this APK inspection. The file may be unreadable, incomplete or unsupported.";
            } finally {
                // The selected APK is copied only for parsing; remove it immediately
                // after inspection so files do not accumulate in app cache.
                if (temporaryApkPath != null) {
                    java.io.File temporaryApk = new java.io.File(temporaryApkPath);
                    if (temporaryApk.exists() && !temporaryApk.delete()) {
                        android.util.Log.w("PAI_APK_INSPECT",
                                "Temporary APK could not be deleted from app cache.");
                    }
                }
            }
            final String finalReport = report;
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    showInformationDialog("P AI APK SECURITY INSPECTOR", finalReport);
                }
            });
        }, "PAI-Apk-Inspector").start();
    }

    /**
     * Android's PackageManager archive parser requires a filesystem path on
     * supported versions. Copy only the user-selected APK into this app's cache.
     */
    private String copyUriToDisplayPathNotRequired(Uri apkUri) throws Exception {
        java.io.File apkCopy = new java.io.File(getCacheDir(),
                "pai-inspect-" + System.currentTimeMillis() + ".apk");
        try (InputStream input = getContentResolver().openInputStream(apkUri);
             java.io.FileOutputStream output = new java.io.FileOutputStream(apkCopy)) {
            if (input == null) throw new java.io.IOException("Unable to open selected APK.");
            byte[] buffer = new byte[8192];
            int read;
            long total = 0L;
            final long maximumBytes = 250L * 1024L * 1024L;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > maximumBytes) {
                    throw new java.io.IOException("APK exceeds the 250 MB inspection limit.");
                }
                output.write(buffer, 0, read);
            }
        } catch (Exception exception) {
            // Do not leave a partial copy in the app cache.
            if (apkCopy.exists()) apkCopy.delete();
            throw exception;
        }
        return apkCopy.getAbsolutePath();
    }

    private String getApkSigningCertificateReport(
            android.content.pm.PackageInfo packageInfo) throws Exception {
        StringBuilder report = new StringBuilder();
        android.content.pm.Signature[] currentSigners = null;

        if (Build.VERSION.SDK_INT >= 28 && packageInfo.signingInfo != null) {
            android.content.pm.SigningInfo signingInfo = packageInfo.signingInfo;
            currentSigners = signingInfo.getApkContentsSigners();
            report.append("Current APK signer fingerprint(s): ")
                    .append(formatCertificateFingerprints(currentSigners));

            if (!signingInfo.hasMultipleSigners()
                    && signingInfo.hasPastSigningCertificates()) {
                android.content.pm.Signature[] history =
                        signingInfo.getSigningCertificateHistory();
                report.append("\\nSigning certificate history (includes current signer): ")
                        .append(formatCertificateFingerprints(history));
            } else if (signingInfo.hasMultipleSigners()) {
                report.append("\\nSigning certificate history: Not reported for multiple current signers.");
            } else {
                report.append("\\nSigning certificate history: No prior signing certificate reported.");
            }
        } else {
            currentSigners = packageInfo.signatures;
            report.append("Current APK signer fingerprint(s): ")
                    .append(formatCertificateFingerprints(currentSigners))
                    .append("\\nSigning certificate history: Not available on this Android version.");
        }
        return report.toString();
    }

    private String formatCertificateFingerprints(
            android.content.pm.Signature[] signatures) throws Exception {
        if (signatures == null || signatures.length == 0) {
            return "Not available";
        }
        ArrayList<String> fingerprints = new ArrayList<>();
        for (android.content.pm.Signature signature : signatures) {
            if (signature == null) continue;
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            fingerprints.add(bytesToHex(digest.digest(signature.toByteArray())));
        }
        if (fingerprints.isEmpty()) return "Not available";
        return fingerprints.size() + " certificate(s)\\n  "
                + android.text.TextUtils.join("\\n  ", fingerprints);
    }

    private String getFileSha256(java.io.File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new java.io.FileInputStream(file)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return bytesToHex(digest.digest());
    }

    private String bytesToHex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            result.append(String.format(java.util.Locale.US, "%02X", value & 0xFF));
        }
        return result.toString();
    }

    private StorageScanResult scanSelectedStorageTree(Uri treeUri) {
        StorageScanResult result = new StorageScanResult();
        ArrayDeque<StorageScanNode> pending = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        try {
            String rootDocumentId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri rootDocumentUri = DocumentsContract.buildDocumentUriUsingTree(
                    treeUri, rootDocumentId);
            pending.add(new StorageScanNode(rootDocumentUri, 0));
            visited.add(rootDocumentId);
        } catch (Exception exception) {
            result.inaccessibleFolders++;
            return result;
        }

        String[] projection = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
        };

        int scannedDocuments = 0;
        while (!pending.isEmpty()) {
            StorageScanNode node = pending.removeFirst();
            if (node.depth > MAX_STORAGE_SCAN_DEPTH) {
                result.limitReached = true;
                continue;
            }

            Uri childrenUri;
            try {
                String documentId = DocumentsContract.getDocumentId(node.documentUri);
                childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                        treeUri, documentId);
            } catch (Exception exception) {
                result.inaccessibleFolders++;
                continue;
            }

            Cursor cursor = null;
            try {
                cursor = getContentResolver().query(
                        childrenUri, projection, null, null, null);
                if (cursor == null) {
                    result.inaccessibleFolders++;
                    continue;
                }

                int idColumn = cursor.getColumnIndex(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID);
                int nameColumn = cursor.getColumnIndex(
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME);
                int mimeColumn = cursor.getColumnIndex(
                        DocumentsContract.Document.COLUMN_MIME_TYPE);
                int sizeColumn = cursor.getColumnIndex(
                        DocumentsContract.Document.COLUMN_SIZE);

                while (cursor.moveToNext()) {
                    scannedDocuments++;
                    if (scannedDocuments > MAX_STORAGE_SCAN_DOCUMENTS) {
                        result.limitReached = true;
                        pending.clear();
                        break;
                    }

                    String childId = idColumn >= 0 ? cursor.getString(idColumn) : null;
                    String name = nameColumn >= 0 ? cursor.getString(nameColumn) : null;
                    String mime = mimeColumn >= 0 ? cursor.getString(mimeColumn) : null;
                    long size = sizeColumn >= 0 && !cursor.isNull(sizeColumn)
                            ? Math.max(0L, cursor.getLong(sizeColumn)) : 0L;

                    if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                        result.folders++;
                        if (childId != null && visited.add(childId)) {
                            Uri childUri = DocumentsContract.buildDocumentUriUsingTree(
                                    treeUri, childId);
                            pending.addLast(new StorageScanNode(childUri, node.depth + 1));
                        }
                    } else {
                        result.files++;
                        result.measuredBytes += size;
                        if (size > 0L) {
                            result.largestFiles.add(new StorageScanEntry(
                                    name == null || name.trim().isEmpty()
                                            ? "Unnamed file" : name, size));
                        }
                    }
                }
            } catch (Exception exception) {
                result.inaccessibleFolders++;
                android.util.Log.w("PAI_STORAGE",
                        "A selected folder could not be fully inspected.", exception);
            } finally {
                if (cursor != null) {
                    cursor.close();
                }
            }
        }

        Collections.sort(result.largestFiles,
                (first, second) -> Long.compare(second.size, first.size));
        if (result.largestFiles.size() > 15) {
            result.largestFiles.subList(15, result.largestFiles.size()).clear();
        }
        return result;
    }

    private static class StorageScanNode {
        final Uri documentUri;
        final int depth;

        StorageScanNode(Uri documentUri, int depth) {
            this.documentUri = documentUri;
            this.depth = depth;
        }
    }

    private void showStorageScanResults(StorageScanResult result) {
        if (isFinishing() || isDestroyed()) {
            return;
        }

        StringBuilder report = new StringBuilder();
        report.append("FILES FOUND: ").append(result.files)
                .append("\\nFOLDERS FOUND: ").append(result.folders)
                .append("\\nMEASURED FILE SIZE: ").append(formatStorage(result.measuredBytes))
                .append("\\n\\nLARGEST FILES");

        if (result.largestFiles.isEmpty()) {
            report.append("\\nNo file sizes were reported by the selected folder provider.");
        } else {
            for (int i = 0; i < result.largestFiles.size(); i++) {
                StorageScanEntry entry = result.largestFiles.get(i);
                report.append("\\n").append(i + 1).append(". ")
                        .append(entry.name).append(" — ")
                        .append(formatStorage(entry.size));
            }
        }

        if (result.inaccessibleFolders > 0) {
            report.append("\\n\\nSome folders could not be read: ")
                    .append(result.inaccessibleFolders);
        }
        if (result.limitReached) {
            report.append("\\n\\nScan safety limit reached. Choose a smaller folder for a more complete report.");
        }
        report.append("\\n\\nThis is a report for the folder you selected, not a complete scan of the phone. P AI has not changed or deleted any files.");

        new AlertDialog.Builder(this)
                .setTitle("Folder Storage Analysis")
                .setMessage(report.toString())
                .setPositiveButton("Done", null)
                .setNeutralButton("Choose another folder",
                        (dialog, which) -> openStorageFileBrowser())
                .show();
    }

    // =========================================================
    // RAM
    // =========================================================

    private void updateRamInformation() {

        try {

            ActivityManager manager =
                    (ActivityManager) getSystemService(
                            ACTIVITY_SERVICE
                    );

            ActivityManager.MemoryInfo info =
                    new ActivityManager.MemoryInfo();

            manager.getMemoryInfo(info);

            long total = info.totalMem;

            long available = info.availMem;

            long used = total - available;

            int percentage = total > 0
                    ? (int) ((used * 100L) / total)
                    : 0;

            if (ramValue != null) ramValue.setText(percentage + "%");
            if (ramGauge != null) ramGauge.setPercentage(percentage);
            if (availableRamValue != null) availableRamValue.setText(formatStorage(available));

        } catch (Exception e) {

            if (ramValue != null) ramValue.setText("--");
            if (ramGauge != null) ramGauge.setPercentage(-1);
            if (availableRamValue != null) availableRamValue.setText("--");
        }
    }

    // =========================================================
    // BATTERY
    // =========================================================

    private void updateBatteryInformation() {

        try {

            Intent batteryIntent = registerReceiver(
                    null,
                    new android.content.IntentFilter(
                            Intent.ACTION_BATTERY_CHANGED
                    )
            );

            if (batteryIntent == null) {

                batteryValue.setText("--");

                return;
            }

            int level = batteryIntent.getIntExtra(
                    BatteryManager.EXTRA_LEVEL,
                    -1
            );

            int scale = batteryIntent.getIntExtra(
                    BatteryManager.EXTRA_SCALE,
                    -1
            );

            if (level >= 0 && scale > 0) {

                int percentage =
                        (level * 100) / scale;

                batteryValue.setText(
                        percentage + "%"
                );

            } else {

                batteryValue.setText("--");
            }

        } catch (Exception e) {

            batteryValue.setText("--");
        }
    }

    // =========================================================
    // ANDROID VERSION
    // =========================================================

    private void updateAndroidInformation() {

        androidValue.setText(
                "Android " + Build.VERSION.RELEASE
        );
    }

    private void showMemoryInformation() {

        try {
            ActivityManager manager = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            manager.getMemoryInfo(info);

            long total = info.totalMem;
            long available = info.availMem;
            long used = total - available;

            String message = "Total RAM: " + formatStorage(total)
                    + "\nUsed RAM: " + formatStorage(used)
                    + "\nAvailable RAM: " + formatStorage(available)
                    + "\nMemory usage: " + (ramValue != null ? ramValue.getText().toString() : "--");

            showInformationDialog("Memory Information", message);
        } catch (Exception e) {
            showMessage("Unable to read memory information.");
        }
    }

    private void showBatteryInformation() {

        showInformationDialog(
                "Battery Information",
                "Current battery level: "
                        + batteryValue.getText().toString()
        );
    }

    private void showAndroidInformation() {

        showInformationDialog(
                "Android Information",
                "Android version: "
                        + Build.VERSION.RELEASE
                        + "\nAPI level: "
                        + Build.VERSION.SDK_INT
                        + "\nDevice manufacturer: "
                        + Build.MANUFACTURER
                        + "\nDevice model: "
                        + Build.MODEL
        );
    }

    // =========================================================
    // GENERAL INFORMATION DIALOG
    // =========================================================

    private void showInformationDialog(
            String title,
            String message
    ) {

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Close", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, false);

    }

    // =========================================================
    // FEATURE NOTICE
    // =========================================================

    private void showFeatureNotice(
            String title,
            String message
    ) {

        showInformationDialog(
                title,
                message
        );
    }

    // =========================================================
    // SECTION TITLE
    // =========================================================

    private void addSectionTitle(
            String title,
            String subtitle
    ) {

        TextView titleView = createText(
                title,
                18,
                WHITE,
                true
        );

        LinearLayout.LayoutParams titleParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        titleParams.topMargin = dp(24);

        contentContainer.addView(
                titleView,
                titleParams
        );

        TextView subtitleView = createText(
                subtitle,
                11,
                MUTED,
                false
        );

        LinearLayout.LayoutParams subtitleParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        subtitleParams.topMargin = dp(5);

        subtitleParams.bottomMargin = dp(12);

        contentContainer.addView(
                subtitleView,
                subtitleParams
        );
    }

    // =========================================================
    // TEXT VIEW FACTORY
    // =========================================================

    private TextView createText(
            String text,
            int size,
            int color,
            boolean bold
    ) {

        TextView view = new TextView(this);

        view.setText(text);

        view.setTextSize(size);

        view.setTextColor(color);

        view.setGravity(Gravity.CENTER_VERTICAL);

        if (bold) {

            view.setTypeface(
                    Typeface.DEFAULT,
                    Typeface.BOLD
            );
        }

        return view;
    }

    // =========================================================
    // BACKGROUND FACTORY
    // =========================================================

    private GradientDrawable roundedBackground(
            int backgroundColor,
            int radius,
            int strokeColor
    ) {

        GradientDrawable drawable =
                new GradientDrawable();

        // Rounded navy surfaces use a visible electric-blue outline.
        drawable.setColor(backgroundColor);

        drawable.setCornerRadius(
                dp(radius)
        );

        // Keep the accent outline visible against the deep-blue panels.
        int softStroke = Color.argb(
                105,
                Color.red(strokeColor),
                Color.green(strokeColor),
                Color.blue(strokeColor)
        );
        drawable.setStroke(
                dp(1),
                softStroke
        );

        return drawable;
    }

    // =========================================================
    // WEIGHTED LAYOUT PARAMETERS
    // =========================================================

    private LinearLayout.LayoutParams weightedParams() {

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1
                );

        params.setMargins(
                dp(4),
                0,
                dp(4),
                0
        );

        return params;
    }

    // =========================================================
    // STORAGE FORMATTER
    // =========================================================

    private String formatStorage(long bytes) {

        double gb = bytes / (1024.0 * 1024.0 * 1024.0);

        DecimalFormat format =
                new DecimalFormat("0.0");

        return format.format(gb) + " GB";
    }

    // =========================================================
    // DISPLAY DIMENSIONS
    // =========================================================

    private int dp(int value) {

        return (int) (
                value * getResources()
                        .getDisplayMetrics()
                        .density + 0.5f
        );
    }

    // =========================================================
    // USER MESSAGE
    // =========================================================

    private void showMessage(String message) {

        Toast.makeText(
                this,
                message,
                Toast.LENGTH_LONG
        ).show();
    }

    // =========================================================
    // LOCAL MAINTENANCE HISTORY
    // =========================================================

    private String recordMaintenanceObservation(String key, boolean active, int severity) {
        android.content.SharedPreferences history = getSharedPreferences(
                "pai_maintenance_history", MODE_PRIVATE);
        String prefix = key + "_";
        long now = System.currentTimeMillis();
        long lastObserved = history.getLong(prefix + "last_observed", 0L);
        long firstObserved = history.getLong(prefix + "first_observed", 0L);
        int occurrences = history.getInt(prefix + "occurrences", 0);
        int previousSeverity = history.getInt(prefix + "last_severity", severity);
        String trend = history.getString(prefix + "last_trend",
                "TREND — Not enough separate readings to determine a change.");

        if (!active) {
            history.edit()
                    .putLong(prefix + "last_observed", 0L)
                    .putLong(prefix + "first_observed", 0L)
                    .putInt(prefix + "occurrences", 0)
                    .putInt(prefix + "last_severity", 0)
                    .putInt(prefix + "previous_severity", 0)
                    .putString(prefix + "last_trend", "")
                    .apply();
            return "CLEAR — No active warning in the latest check.";
        }

        // Compare severity only on distinct observations at least six hours apart.
        if (lastObserved == 0L || now - lastObserved >= 6L * 60L * 60L * 1000L) {
            boolean expiredStreak = lastObserved > 0L
                    && now - lastObserved > 48L * 60L * 60L * 1000L;
            if (lastObserved == 0L || expiredStreak) {
                firstObserved = now;
                occurrences = 1;
                previousSeverity = severity;
                trend = "TREND — Baseline recorded; another check is needed.";
            } else {
                occurrences++;
                previousSeverity = history.getInt(prefix + "last_severity", severity);
                if (severity < previousSeverity) {
                    trend = "TREND — Improving compared with the previous recorded reading.";
                } else if (severity > previousSeverity) {
                    trend = "TREND — Worsening compared with the previous recorded reading.";
                } else {
                    trend = "TREND — No severity change since the previous recorded reading.";
                }
            }
            history.edit()
                    .putLong(prefix + "first_observed", firstObserved)
                    .putLong(prefix + "last_observed", now)
                    .putInt(prefix + "occurrences", occurrences)
                    .putInt(prefix + "previous_severity", previousSeverity)
                    .putInt(prefix + "last_severity", severity)
                    .putString(prefix + "last_trend", trend)
                    .apply();
        } else if (firstObserved == 0L) {
            // Migrate observations created by the previous history version.
            firstObserved = lastObserved;
            history.edit().putLong(prefix + "first_observed", firstObserved).apply();
        }

        long durationMillis = Math.max(0L, now - firstObserved);
        long durationHours = durationMillis / (60L * 60L * 1000L);
        String duration = durationHours >= 24L
                ? (durationHours / 24L) + " day(s)"
                : Math.max(1L, durationHours) + " hour(s)";
        String firstSeen = android.text.format.DateFormat.format(
                "dd MMM yyyy, HH:mm", firstObserved).toString();
        String lastSeen = android.text.format.DateFormat.format(
                "dd MMM yyyy, HH:mm", lastObserved > 0L ? lastObserved : now).toString();
        String[] levels = {"Normal", "Elevated", "High", "Critical"};
        String previousLevel = levels[Math.max(0, Math.min(3, previousSeverity))];
        String currentLevel = levels[Math.max(0, Math.min(3, severity))];
        String recurrence = occurrences >= 2
                ? "RECURRING — " + occurrences + " separate observations over " + duration + ". "
                : "NEW — First recorded observation. ";
        return recurrence
                + "FIRST SEEN — " + firstSeen + ". LAST CHECKED — " + lastSeen + ". "
                + "SEVERITY — " + previousLevel + " to " + currentLevel + ". "
                + trend;
    }

    private void addMaintenanceHistoryRow(LinearLayout parent, String label, String detail) {
        TextView row = createText(label + "\n" + detail, 11, WHITE, false);
        row.setLineSpacing(dp(2), 1.0f);
        row.setPadding(dp(11), dp(9), dp(11), dp(9));
        row.setBackground(roundedBackground(PANEL, 10, PANEL_LIGHT));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(7);
        parent.addView(row, params);
    }

    // =========================================================
    // END OF MAINACTIVITY.JAVA
    // =========================================================
}
