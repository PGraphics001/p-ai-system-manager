package com.pgraphics.paisystemmanager;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import java.util.concurrent.Executor;

/**
 * Device-local biometric unlock for an already authenticated P AI account.
 * No fingerprint or face data is accessed or stored by P AI.
 */
public final class BiometricLoginManager {

    private static final String PREFS_NAME = "pai_biometric_login";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_USER_ID = "user_id";

    public interface AuthenticationCallback {
        void onResult(boolean success, String message);
    }

    private BiometricLoginManager() {
    }

    private static int allowedAuthenticators() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return BiometricManager.Authenticators.BIOMETRIC_WEAK
                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
        }
        return BiometricManager.Authenticators.BIOMETRIC_WEAK;
    }

    public static boolean isAvailable(Context context) {
        try {
            return BiometricManager.from(context)
                    .canAuthenticate(allowedAuthenticators())
                    == BiometricManager.BIOMETRIC_SUCCESS;
        } catch (Exception exception) {
            return false;
        }
    }

    public static boolean isEnabledForUser(Context context, String userId) {
        if (userId == null || userId.trim().isEmpty()) return false;

        SharedPreferences preferences = context.getSharedPreferences(
                PREFS_NAME, Context.MODE_PRIVATE);

        return preferences.getBoolean(KEY_ENABLED, false)
                && userId.equals(preferences.getString(KEY_USER_ID, ""));
    }

    public static void setEnabledForUser(
            Context context,
            String userId,
            boolean enabled
    ) {
        SharedPreferences preferences = context.getSharedPreferences(
                PREFS_NAME, Context.MODE_PRIVATE);

        if (enabled && userId != null && !userId.trim().isEmpty()) {
            preferences.edit()
                    .putBoolean(KEY_ENABLED, true)
                    .putString(KEY_USER_ID, userId)
                    .apply();
        } else {
            preferences.edit()
                    .putBoolean(KEY_ENABLED, false)
                    .remove(KEY_USER_ID)
                    .apply();
        }
    }

    public static void authenticate(
            FragmentActivity activity,
            String title,
            String subtitle,
            String negativeButtonText,
            AuthenticationCallback callback
    ) {
        int authenticators = allowedAuthenticators();
        BiometricManager manager = BiometricManager.from(activity);
        int availability = manager.canAuthenticate(authenticators);

        if (availability != BiometricManager.BIOMETRIC_SUCCESS) {
            if (callback != null) {
                callback.onResult(false,
                        "Fingerprint or face authentication is not available on this device.");
            }
            return;
        }

        Executor executor = ContextCompat.getMainExecutor(activity);

        BiometricPrompt prompt = new BiometricPrompt(
                activity,
                executor,
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(
                            BiometricPrompt.AuthenticationResult result
                    ) {
                        super.onAuthenticationSucceeded(result);
                        if (callback != null) callback.onResult(true, null);
                    }

                    @Override
                    public void onAuthenticationError(
                            int errorCode,
                            CharSequence errString
                    ) {
                        super.onAuthenticationError(errorCode, errString);
                        if (callback != null) {
                            callback.onResult(false,
                                    errString == null ? "Authentication was cancelled."
                                            : errString.toString());
                        }
                    }
                });

        BiometricPrompt.PromptInfo.Builder builder =
                new BiometricPrompt.PromptInfo.Builder()
                        .setTitle(title)
                        .setSubtitle(subtitle)
                        .setAllowedAuthenticators(authenticators);

        // Android 10 and earlier require an explicit negative button when
        // device credentials cannot be combined with biometrics.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            builder.setNegativeButtonText(
                    negativeButtonText == null || negativeButtonText.trim().isEmpty()
                            ? "Cancel" : negativeButtonText);
        }

        prompt.authenticate(builder.build());
    }
}
