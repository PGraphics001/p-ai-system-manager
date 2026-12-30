package com.pgraphics.paisystemmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * Checks the latest published GitHub release and installs its APK through
 * Android's normal package installer. Android always asks the user to approve.
 */
public final class UpdateManager {

    private static final String RELEASES_API =
            "https://api.github.com/repos/PGraphics001/p-ai-system-manager/releases/latest";

    private static final String APK_ASSET_NAME = "app-release.apk";
    private static final String APK_MIME_TYPE = "application/vnd.android.package-archive";

    private UpdateManager() {
    }

    public static void checkForUpdates(Activity activity) {
        if (activity == null || activity.isFinishing()) {
            return;
        }

        PAIToast.makeText(activity, "Checking for P AI updates...", Toast.LENGTH_SHORT).show();

        Thread thread = new Thread(() -> {
            HttpURLConnection connection = null;

            try {
                URL url = new URL(RELEASES_API);
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(15000);
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");

                int responseCode = connection.getResponseCode();

                if (responseCode != HttpURLConnection.HTTP_OK) {
                    throw new IllegalStateException(
                            "GitHub returned HTTP " + responseCode
                    );
                }

                StringBuilder response = new StringBuilder();

                try (InputStream input = connection.getInputStream();
                     BufferedReader reader = new BufferedReader(
                             new InputStreamReader(input, "UTF-8"))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        response.append(line);
                    }
                }

                JSONObject release = new JSONObject(response.toString());
                String tagName = release.optString("tag_name", "");
                String releaseName = release.optString("name", tagName);
                JSONArray assets = release.optJSONArray("assets");

                String apkUrl = null;

                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject asset = assets.optJSONObject(i);

                        if (asset != null
                                && APK_ASSET_NAME.equals(asset.optString("name"))) {
                            apkUrl = asset.optString("browser_download_url", null);
                            break;
                        }
                    }
                }

                final String latestVersion = normalizeVersion(tagName);
                final String latestName = releaseName;
                final String downloadUrl = apkUrl;

                PackageInfo packageInfo = activity.getPackageManager()
                        .getPackageInfo(activity.getPackageName(), 0);

                String installedVersion = packageInfo.versionName == null
                        ? "0.0.0" : packageInfo.versionName;

                boolean updateAvailable =
                        compareVersions(latestVersion, installedVersion) > 0;

                activity.runOnUiThread(() -> {
                    if (activity.isFinishing()) {
                        return;
                    }

                    if (!updateAvailable) {
                        AlertDialog dialog = new AlertDialog.Builder(activity)
                                .setTitle("P AI is up to date")
                                .setMessage("Installed version: " + installedVersion
                                        + "\nLatest version: " + latestVersion)
                                .setPositiveButton("OK", null).create();
                        dialog.show();
                        PAITheme.styleDialog(dialog, false);
                        return;
                    }

                    if (downloadUrl == null || downloadUrl.trim().isEmpty()) {
                        showError(activity,
                                "A new version (" + latestVersion
                                        + ") is available, but its APK release asset was not found.");
                        return;
                    }

                    AlertDialog dialog = new AlertDialog.Builder(activity)
                            .setTitle("P AI update available")
                            .setMessage("Version " + latestVersion
                                    + " is available.\n\n"
                                    + latestName
                                    + "\n\nDownload and install the update?")
                            .setNegativeButton("Later", null)
                             .setPositiveButton("Download", (actionDialog, which) ->
                                    downloadAndInstall(activity, downloadUrl))
                            .create();
                    dialog.show();
                    PAITheme.styleDialog(dialog, false);
                });

            } catch (Exception error) {
                String message = error.getMessage() == null
                        ? "Unable to check for updates." : error.getMessage();

                activity.runOnUiThread(() -> {
                    if (!activity.isFinishing()) {
                        showError(activity, message);
                    }
                });
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        }, "PAI-Update-Check");

        thread.start();
    }

    private static void downloadAndInstall(Activity activity, String apkUrl) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !activity.getPackageManager().canRequestPackageInstalls()) {

            AlertDialog permissionDialog = new AlertDialog.Builder(activity)
                    .setTitle("Allow P AI to install updates")
                    .setMessage("Android requires your permission to install APK updates. "
                            + "On the next screen, allow P AI System Manager to install apps, "
                            + "then return to P AI and check for updates again.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Open Settings", (dialog, which) -> {
                        Intent settingsIntent = new Intent(
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + activity.getPackageName())
                        );
                        activity.startActivity(settingsIntent);
                    }).create();
            permissionDialog.show();
            PAITheme.styleDialog(permissionDialog, false);
            return;
        }

        try {
            DownloadManager downloadManager =
                    (DownloadManager) activity.getSystemService(Context.DOWNLOAD_SERVICE);

            if (downloadManager == null) {
                throw new IllegalStateException("Android download service is unavailable.");
            }

            DownloadManager.Request request =
                    new DownloadManager.Request(Uri.parse(apkUrl));

            request.setTitle("P AI System Manager update");
            request.setDescription("Downloading the latest signed P AI release");
            request.setMimeType(APK_MIME_TYPE);
            request.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
            );
            request.setDestinationInExternalFilesDir(
                    activity,
                    Environment.DIRECTORY_DOWNLOADS,
                    "PAI-System-Manager-update.apk"
            );

            long downloadId = downloadManager.enqueue(request);

            BroadcastReceiver receiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    long completedId = intent.getLongExtra(
                            DownloadManager.EXTRA_DOWNLOAD_ID, -1
                    );

                    if (completedId != downloadId) {
                        return;
                    }

                    try {
                        activity.unregisterReceiver(this);
                    } catch (IllegalArgumentException ignored) {
                        // Receiver was already unregistered.
                    }

                    DownloadManager.Query query = new DownloadManager.Query();
                    query.setFilterById(downloadId);

                    try (android.database.Cursor cursor =
                                 downloadManager.query(query)) {
                        if (cursor == null || !cursor.moveToFirst()) {
                            showError(activity, "The downloaded update could not be found.");
                            return;
                        }

                        int statusIndex = cursor.getColumnIndex(
                                DownloadManager.COLUMN_STATUS
                        );

                        int status = statusIndex >= 0
                                ? cursor.getInt(statusIndex) : -1;

                        if (status != DownloadManager.STATUS_SUCCESSFUL) {
                            showError(activity, "P AI update download failed. Please try again.");
                            return;
                        }
                    }

                    Uri apkUri = downloadManager.getUriForDownloadedFile(downloadId);

                    if (apkUri == null) {
                        showError(activity, "Android could not open the downloaded APK.");
                        return;
                    }

                    Intent installIntent = new Intent(Intent.ACTION_VIEW);
                    installIntent.setDataAndType(apkUri, APK_MIME_TYPE);
                    installIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    installIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

                    try {
                        activity.startActivity(installIntent);
                    } catch (Exception installError) {
                        showError(activity,
                                "Android could not start the package installer. "
                                        + "Please open the downloaded APK from your notifications.");
                    }
                }
            };

            IntentFilter filter =
                    new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.registerReceiver(
                        receiver, filter, Context.RECEIVER_EXPORTED
                );
            } else {
                activity.registerReceiver(receiver, filter);
            }

            PAIToast.makeText(
                    activity,
                    "P AI update download started.",
                    Toast.LENGTH_LONG
            ).show();

        } catch (Exception error) {
            showError(activity, error.getMessage() == null
                    ? "Unable to download the update." : error.getMessage());
        }
    }

    private static void showError(Activity activity, String message) {
        if (activity == null || activity.isFinishing()) {
            return;
        }

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("P AI Update Manager")
                .setMessage(message)
                .setPositiveButton("OK", null).create();
        dialog.show();
        PAITheme.styleDialog(dialog, false);
    }

    private static String normalizeVersion(String version) {
        if (version == null) {
            return "0.0.0";
        }

        String normalized = version.trim().toLowerCase(Locale.US);
        if (normalized.startsWith("v")) {
            normalized = normalized.substring(1);
        }

        int suffix = normalized.indexOf('-');
        if (suffix >= 0) {
            normalized = normalized.substring(0, suffix);
        }

        return normalized;
    }

    private static int compareVersions(String first, String second) {
        String[] left = normalizeVersion(first).split("\\.");
        String[] right = normalizeVersion(second).split("\\.");

        int length = Math.max(left.length, right.length);

        for (int i = 0; i < length; i++) {
            long a = i < left.length ? parseVersionPart(left[i]) : 0;
            long b = i < right.length ? parseVersionPart(right[i]) : 0;

            if (a < b) {
                return -1;
            }

            if (a > b) {
                return 1;
            }
        }

        return 0;
    }

    private static long parseVersionPart(String part) {
        String digits = part.replaceAll("[^0-9].*$", "");
        if (digits.isEmpty()) {
            return 0;
        }

        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
