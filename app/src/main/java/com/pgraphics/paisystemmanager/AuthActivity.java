package com.pgraphics.paisystemmanager;

import androidx.fragment.app.FragmentActivity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.content.Intent;
import android.util.Log;

public class AuthActivity extends FragmentActivity {

    private static final String TAG = "PAI_AUTH";

    private static final int BLUE = PAITheme.ELECTRIC_BLUE;
    private static final int CYAN = PAITheme.CYAN;
    private static final int BACKGROUND = PAITheme.BACKGROUND;
    private static final int WHITE = PAITheme.ICE_WHITE;
    private static final int MUTED = PAITheme.MUTED;

    private static final long STARTUP_ANIMATION_DURATION_MS = 2200L;
    private static final long NO_SESSION_SPLASH_DELAY_MS =
            STARTUP_ANIMATION_DURATION_MS;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private LinearLayout root;
    private LinearLayout form;

    private EditText nameInput;
    private EditText emailInput;
    private EditText passwordInput;
    private EditText confirmPasswordInput;

    private TextView title;
    private TextView subtitle;
    private TextView switchMode;
    private TextView startupStatus;

    private Button actionButton;
    private TextView forgotPassword;

    private boolean registrationMode = false;
    private boolean passwordResetMode = false;
    private boolean busy = false;
    private boolean callbackProcessing = false;
    private boolean navigationStarted = false;
    private boolean authInterfaceBuilt = false;
    private boolean startupScreenVisible = false;
    private boolean navigationScheduled = false;
    private long startupStartedAt = 0L;

    private final Runnable completeStartupNavigation = () -> {
        navigationScheduled = false;
        openMainActivityNow();
    };

    private AuthSessionManager sessionManager;

    private final Runnable revealAuthAfterDelay = () -> {
        if (!isFinishing() && !isDestroyed()
                && !navigationStarted && !callbackProcessing) {
            showAuthenticationInterface();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(BACKGROUND);

        sessionManager = AuthSessionManager.getInstance(this);

        // Always show the branded startup screen first. The login form is
        // deliberately not constructed until session restoration is resolved.
        showStartupScreen();

        if (!processAuthenticationIntent(getIntent())) {
            restoreSavedSession();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);

        if (isAuthenticationCallback(intent)) {
            mainHandler.removeCallbacks(revealAuthAfterDelay);
            showStartupScreen();
            processAuthenticationIntent(intent);
        }
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacks(revealAuthAfterDelay);
        mainHandler.removeCallbacks(completeStartupNavigation);
        super.onDestroy();
    }

    // =========================================================
    // BRANDED STARTUP SCREEN
    // =========================================================

    private void showStartupScreen() {
        startupScreenVisible = true;
        startupStartedAt = SystemClock.uptimeMillis();
        navigationScheduled = false;
        mainHandler.removeCallbacks(completeStartupNavigation);

        LinearLayout splash = new LinearLayout(this);
        splash.setOrientation(LinearLayout.VERTICAL);
        splash.setGravity(Gravity.CENTER);
        splash.setPadding(dp(24), dp(24), dp(24), dp(24));
        splash.setBackground(PAITheme.createTechBackground());

        // This custom view reveals the approved PNG in stages. It does not
        // redraw, recolour, crop permanently, or remove the official TM mark.
        StartupLogoView logo = new StartupLogoView(this);
        LinearLayout.LayoutParams logoParams =
                new LinearLayout.LayoutParams(dp(260), dp(260));
        logoParams.gravity = Gravity.CENTER;
        splash.addView(logo, logoParams);

        TextView tagline = new TextView(this);
        tagline.setText("Your intelligent personal assistant");
        tagline.setTextColor(MUTED);
        tagline.setTextSize(13);
        tagline.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams taglineParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        taglineParams.topMargin = dp(15);
        splash.addView(tagline, taglineParams);

        ProgressBar progress = new ProgressBar(this);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(
                android.content.res.ColorStateList.valueOf(CYAN));

        LinearLayout.LayoutParams progressParams =
                new LinearLayout.LayoutParams(dp(30), dp(30));
        progressParams.gravity = Gravity.CENTER;
        progressParams.topMargin = dp(24);
        splash.addView(progress, progressParams);

        startupStatus = new TextView(this);
        startupStatus.setText("Preparing your workspace...");
        startupStatus.setTextColor(MUTED);
        startupStatus.setTextSize(12);
        startupStatus.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams statusParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = dp(12);
        splash.addView(startupStatus, statusParams);

        setContentView(splash);
        splash.setAlpha(0f);
        splash.animate()
                .alpha(1f)
                .setDuration(260L)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    private void updateStartupStatus(String message) {
        if (startupStatus != null && startupScreenVisible) {
            startupStatus.setText(message);
        }
    }

    private void showAuthenticationInterface() {
        if (isFinishing() || isDestroyed() || navigationStarted) return;

        mainHandler.removeCallbacks(revealAuthAfterDelay);
        startupScreenVisible = false;

        if (!authInterfaceBuilt) {
            buildInterface();
            authInterfaceBuilt = true;
        } else {
            setContentView(root);
            updateAuthenticationMode();
        }
    }

    // =========================================================
    // SUPABASE DEEP LINK HANDLING
    // =========================================================

    private boolean isAuthenticationCallback(Intent intent) {
        if (intent == null) return false;

        Uri uri = intent.getData();
        if (uri == null) return false;

        return "com.pgraphics.paisystemmanager".equals(uri.getScheme())
                && "auth".equals(uri.getHost())
                && "/callback".equals(uri.getPath());
    }

    private boolean isPasswordRecoveryLink(Uri uri) {
        if (uri == null) return false;

        String type = uri.getQueryParameter("type");
        if (type == null || type.isEmpty()) {
            String fragment = uri.getFragment();
            if (fragment != null && !fragment.isEmpty()) {
                Uri fragmentUri = Uri.parse("https://local.invalid/?" + fragment);
                type = fragmentUri.getQueryParameter("type");
            }
        }

        return "recovery".equalsIgnoreCase(type);
    }

    private boolean processAuthenticationIntent(Intent intent) {
        if (!isAuthenticationCallback(intent)) return false;

        final boolean passwordRecovery =
                isPasswordRecoveryLink(intent.getData());

        if (callbackProcessing) return true;

        callbackProcessing = true;
        updateStartupStatus(passwordRecovery
                ? "Verifying your password reset link..."
                : "Verifying your email confirmation...");

        try {
            sessionManager.handleAuthCallback(
                    intent.getData(),
                    new AuthSessionManager.AuthCallback() {
                        @Override
                        public void onComplete(
                                AuthSessionManager.AuthResult result) {

                            runOnUiThread(() -> {
                                callbackProcessing = false;

                                if (isFinishing() || isDestroyed()
                                        || navigationStarted) {
                                    return;
                                }

                                if (result != null && result.success) {
                                    if (passwordRecovery) {
                                        passwordResetMode = true;
                                        registrationMode = false;
                                        showAuthenticationInterface();
                                        showMessage(
                                                "Reset link verified. Enter and confirm your new password.");
                                    } else {
                                        openMainActivity();
                                    }
                                } else {
                                    String message = result == null
                                            ? passwordRecovery
                                                    ? "Password reset link verification failed."
                                                    : "Email confirmation failed."
                                            : result.message;

                                    showAuthenticationInterface();
                                    showMessage(message == null
                                            || message.trim().isEmpty()
                                            ? "Unable to confirm your email."
                                            : message);
                                }
                            });
                        }
                    });
        } catch (Exception e) {
            callbackProcessing = false;
            Log.e(TAG, "Authentication callback failed", e);

            showAuthenticationInterface();
            showMessage("Unable to process email confirmation.");
        }

        return true;
    }

    // =========================================================
    // AUTHENTICATION INTERFACE
    // =========================================================

    private void buildInterface() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(30), dp(24), dp(25));
        root.setBackground(PAITheme.createTechBackground());

        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.setVerticalScrollBarEnabled(false);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setGravity(Gravity.CENTER_HORIZONTAL);

        // The login and registration screens use the same official artwork.
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.p_ai_launcher);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);

        LinearLayout.LayoutParams logoParams =
                new LinearLayout.LayoutParams(dp(112), dp(112));
        logoParams.gravity = Gravity.CENTER;
        logoParams.bottomMargin = dp(16);
        container.addView(logo, logoParams);

        TextView brand = new TextView(this);
        brand.setText("P AI SYSTEM MANAGER");
        brand.setTextColor(WHITE);
        brand.setTextSize(22);
        brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        brand.setGravity(Gravity.CENTER);
        container.addView(brand);

        subtitle = new TextView(this);
        subtitle.setText("Your intelligent personal assistant");
        subtitle.setTextColor(MUTED);
        subtitle.setTextSize(14);
        subtitle.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams subtitleParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleParams.topMargin = dp(8);
        subtitleParams.bottomMargin = dp(35);
        container.addView(subtitle, subtitleParams);

        form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(25), dp(20), dp(25));
        form.setBackground(background(PAITheme.PANEL, 20));

        title = new TextView(this);
        title.setTextColor(WHITE);
        title.setTextSize(23);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        form.addView(title);

        TextView description = new TextView(this);
        description.setText("Enter your details to continue.");
        description.setTextColor(MUTED);
        description.setTextSize(13);

        LinearLayout.LayoutParams descriptionParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        descriptionParams.topMargin = dp(7);
        descriptionParams.bottomMargin = dp(20);
        form.addView(description, descriptionParams);

        nameInput = createInput("Full name");
        emailInput = createInput("Email address");
        passwordInput = createInput("Password");
        confirmPasswordInput = createInput("Confirm password");

        form.addView(nameInput);
        form.addView(emailInput);
        form.addView(passwordInput);
        form.addView(confirmPasswordInput);

        forgotPassword = new TextView(this);
        forgotPassword.setText("Forgot password?");
        forgotPassword.setTextColor(CYAN);
        forgotPassword.setTextSize(14);
        forgotPassword.setGravity(Gravity.END);
        forgotPassword.setPadding(0, dp(12), 0, dp(18));
        forgotPassword.setOnClickListener(v -> resetPassword());
        form.addView(forgotPassword);

        actionButton = new Button(this);
        actionButton.setTextColor(WHITE);
        actionButton.setTextSize(15);
        actionButton.setAllCaps(false);
        actionButton.setBackground(background(BLUE, 12));

        form.addView(
                actionButton,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(52)));

        switchMode = new TextView(this);
        switchMode.setTextColor(MUTED);
        switchMode.setTextSize(14);
        switchMode.setGravity(Gravity.CENTER);
        switchMode.setPadding(0, dp(22), 0, dp(5));
        switchMode.setOnClickListener(v -> {
            if (busy) return;
            registrationMode = !registrationMode;
            updateAuthenticationMode();
        });
        form.addView(switchMode);

        container.addView(form);

        TextView footer = new TextView(this);
        footer.setText("POWERED BY P GRAPHICS");
        footer.setTextColor(PAITheme.MUTED);
        footer.setTextSize(11);
        footer.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams footerParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        footerParams.topMargin = dp(30);
        container.addView(footer, footerParams);

        scrollView.addView(container);

        root.addView(
                scrollView,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        0,
                        1));

        updateAuthenticationMode();
        setContentView(root);
    }

    // =========================================================
    // INPUT CREATION
    // =========================================================

    private EditText createInput(String hint) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setHintTextColor(MUTED);
        input.setTextColor(WHITE);
        input.setTextSize(15);
        input.setSingleLine(true);
        input.setPadding(dp(15), 0, dp(15), 0);
        input.setBackground(background(PAITheme.PANEL_LIGHT, 10));

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(53));
        params.bottomMargin = dp(13);
        input.setLayoutParams(params);

        if (hint.toLowerCase().contains("password")) {
            input.setInputType(
                    android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        } else if (hint.toLowerCase().contains("email")) {
            input.setInputType(
                    android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        } else {
            input.setInputType(
                    android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        }

        return input;
    }

    private GradientDrawable background(int color, int radius) {
        int topColor = Color.rgb(
                Math.min(255, Color.red(color) + 7),
                Math.min(255, Color.green(color) + 9),
                Math.min(255, Color.blue(color) + 28)
        );

        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {topColor, color}
        );
        drawable.setCornerRadius(dp(radius));
        drawable.setStroke(dp(1), Color.argb(125, 95, 238, 255));
        return drawable;
    }

    // =========================================================
    // LOGIN / REGISTRATION MODE
    // =========================================================

    private void updateAuthenticationMode() {
        if (passwordResetMode) {
            title.setText("Create New Password");
            actionButton.setText("Update Password");
            nameInput.setVisibility(View.GONE);
            emailInput.setVisibility(View.GONE);
            passwordInput.setVisibility(View.VISIBLE);
            confirmPasswordInput.setVisibility(View.VISIBLE);
            passwordInput.setHint("New password");
            confirmPasswordInput.setHint("Confirm new password");
            forgotPassword.setVisibility(View.GONE);
            switchMode.setVisibility(View.GONE);
            actionButton.setOnClickListener(v -> updatePassword());
            return;
        }

        emailInput.setVisibility(View.VISIBLE);
        passwordInput.setHint("Password");
        confirmPasswordInput.setHint("Confirm password");
        switchMode.setVisibility(View.VISIBLE);

        if (registrationMode) {
            title.setText("Create Account");
            actionButton.setText("Create Account");
            nameInput.setVisibility(View.VISIBLE);
            confirmPasswordInput.setVisibility(View.VISIBLE);
            forgotPassword.setVisibility(View.GONE);
            switchMode.setText("Already have an account? Sign in");
        } else {
            title.setText("Welcome Back");
            actionButton.setText("Sign In");
            nameInput.setVisibility(View.GONE);
            confirmPasswordInput.setVisibility(View.GONE);
            forgotPassword.setVisibility(View.VISIBLE);
            switchMode.setText("New to P AI? Create an account");
        }

        actionButton.setOnClickListener(v -> authenticate());
    }

    // =========================================================
    // AUTHENTICATION VALIDATION
    // =========================================================

    private void authenticate() {
        if (busy) return;

        String email = emailInput.getText().toString().trim();
        String password = passwordInput.getText().toString();

        if (email.isEmpty() || password.isEmpty()) {
            showMessage("Please enter your email and password.");
            return;
        }

        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showMessage("Enter a valid email address.");
            return;
        }

        if (password.length() < 6) {
            showMessage("Password must contain at least 6 characters.");
            return;
        }

        if (registrationMode) {
            String name = nameInput.getText().toString().trim();
            String confirmation =
                    confirmPasswordInput.getText().toString();

            if (name.isEmpty()) {
                showMessage("Please enter your full name.");
                return;
            }

            if (!password.equals(confirmation)) {
                showMessage("Passwords do not match.");
                return;
            }

            performSignUp(name, email, password);
        } else {
            performSignIn(email, password);
        }
    }

    // =========================================================
    // SIGN UP
    // =========================================================

    private void performSignUp(String name, String email, String password) {
        setBusy(true);

        try {
            sessionManager.signUp(
                    name,
                    email,
                    password,
                    new AuthSessionManager.AuthCallback() {
                        @Override
                        public void onComplete(
                                AuthSessionManager.AuthResult result) {
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) return;

                                setBusy(false);

                                if (result == null) {
                                    showMessage("Registration failed.");
                                    return;
                                }

                                if (result.success) {
                                    if (result.requiresEmailConfirmation) {
                                        showMessage(
                                                "Account created! Please check your email and confirm your account.");
                                    } else {
                                        showMessage(
                                                "Account created successfully!");
                                        openMainActivity();
                                    }
                                } else {
                                    showMessage(result.message == null
                                            ? "Registration failed."
                                            : result.message);
                                }
                            });
                        }
                    });
        } catch (Exception e) {
            setBusy(false);
            Log.e(TAG, "Registration error", e);
            showMessage("Unable to create your account.");
        }
    }

    // =========================================================
    // SIGN IN
    // =========================================================

    private void performSignIn(String email, String password) {
        setBusy(true);

        try {
            sessionManager.signIn(
                    email,
                    password,
                    new AuthSessionManager.AuthCallback() {
                        @Override
                        public void onComplete(
                                AuthSessionManager.AuthResult result) {
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) return;

                                setBusy(false);

                                if (result != null && result.success) {
                                    showMessage("Welcome back!");
                                    offerBiometricSetup(result.userId);
                                } else {
                                    showMessage(result == null
                                            || result.message == null
                                            ? "Sign in failed."
                                            : result.message);
                                }
                            });
                        }
                    });
        } catch (Exception e) {
            setBusy(false);
            Log.e(TAG, "Login error", e);
            showMessage("Unable to sign in.");
        }
    }

    private void offerBiometricSetup(String userId) {
        if (userId == null || userId.trim().isEmpty()
                || BiometricLoginManager.isEnabledForUser(this, userId)
                || !BiometricLoginManager.isAvailable(this)) {
            openMainActivity();
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("Enable biometric unlock?")
                .setMessage("Use your fingerprint or supported face recognition to open P AI next time. Your Supabase password remains protected and is never replaced by biometric data.")
                .setPositiveButton("Enable", (dialog, which) ->
                        BiometricLoginManager.authenticate(
                                AuthActivity.this,
                                "Enable P AI biometric unlock",
                                "Verify your identity to enable quick sign-in.",
                                "Cancel",
                                (success, errorMessage) -> runOnUiThread(() -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    if (success) {
                                        BiometricLoginManager.setEnabledForUser(
                                                AuthActivity.this, userId, true);
                                        showMessage("Biometric unlock enabled.");
                                    } else {
                                        showMessage("Biometric unlock was not enabled.");
                                    }
                                    openMainActivity();
                                })
                        ))
                .setNegativeButton("Not now", (dialog, which) -> openMainActivity())
                .setOnCancelListener(dialog -> openMainActivity())
                .show();
    }

    // =========================================================
    // PASSWORD RECOVERY
    // =========================================================

    private void resetPassword() {
        if (busy) return;

        String email = emailInput.getText().toString().trim();

        if (email.isEmpty()) {
            showMessage("Enter your email address first.");
            return;
        }

        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showMessage("Enter a valid email address.");
            return;
        }

        setBusy(true);

        try {
            sessionManager.sendPasswordReset(
                    email,
                    new AuthSessionManager.AuthCallback() {
                        @Override
                        public void onComplete(
                                AuthSessionManager.AuthResult result) {
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) return;

                                setBusy(false);

                                if (result != null) {
                                    showMessage(result.message == null
                                            ? "Password reset request processed."
                                            : result.message);
                                } else {
                                    showMessage("Password reset failed.");
                                }
                            });
                        }
                    });
        } catch (Exception e) {
            setBusy(false);
            Log.e(TAG, "Password recovery error", e);
            showMessage("Unable to process password reset.");
        }
    }

    private void updatePassword() {
        if (busy) return;

        String newPassword = passwordInput.getText().toString();
        String confirmation = confirmPasswordInput.getText().toString();

        if (newPassword.length() < 8) {
            showMessage("Your new password must contain at least 8 characters.");
            return;
        }

        if (!newPassword.equals(confirmation)) {
            showMessage("The passwords do not match.");
            return;
        }

        setBusy(true);

        try {
            sessionManager.updatePassword(
                    newPassword,
                    result -> runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;

                        setBusy(false);

                        if (result != null && result.success) {
                            passwordInput.setText("");
                            confirmPasswordInput.setText("");
                            passwordResetMode = false;
                            showMessage("Password updated successfully. Welcome to P AI!");
                            openMainActivity();
                        } else {
                            showMessage(result == null || result.message == null
                                    ? "Unable to update your password. Please request a new reset link."
                                    : result.message);
                        }
                    })
            );
        } catch (Exception e) {
            setBusy(false);
            Log.e(TAG, "Password update error", e);
            showMessage("Unable to update your password.");
        }
    }

    // =========================================================
    // RESTORE SAVED SESSION — AUTH FLASH FIX
    // =========================================================

    private void restoreSavedSession() {
        try {
            if (!sessionManager.hasSavedSession()) {
                updateStartupStatus("Preparing sign in...");

                // A short branded transition avoids showing a half-built form
                // while the startup screen is being replaced.
                mainHandler.postDelayed(
                        revealAuthAfterDelay,
                        NO_SESSION_SPLASH_DELAY_MS);
                return;
            }

            updateStartupStatus("Restoring your secure session...");

            sessionManager.restoreSession(
                    new AuthSessionManager.AuthCallback() {
                        @Override
                        public void onComplete(
                                AuthSessionManager.AuthResult result) {
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()
                                        || navigationStarted) {
                                    return;
                                }

                                if (result != null && result.success) {
                                    if (BiometricLoginManager.isEnabledForUser(
                                            AuthActivity.this, result.userId)) {
                                        if (!BiometricLoginManager.isAvailable(
                                                AuthActivity.this)) {
                                            BiometricLoginManager.setEnabledForUser(
                                                    AuthActivity.this, result.userId, false);
                                            showAuthenticationInterface();
                                            showMessage("Biometric unlock is unavailable. Please sign in with your password.");
                                        } else {
                                            BiometricLoginManager.authenticate(
                                                    AuthActivity.this,
                                                    "Unlock P AI",
                                                    "Verify your identity to continue.",
                                                    "Use password",
                                                    (success, errorMessage) -> runOnUiThread(() -> {
                                                        if (isFinishing() || isDestroyed()) return;
                                                        if (success) {
                                                            openMainActivity();
                                                        } else {
                                                            showAuthenticationInterface();
                                                            showMessage("Biometric verification was not completed. Sign in with your password.");
                                                        }
                                                    })
                                            );
                                        }
                                    } else {
                                        openMainActivity();
                                    }
                                } else {
                                    String reason = result == null
                                            || result.message == null
                                            || result.message.trim().isEmpty()
                                            ? "Unknown session restoration error."
                                            : result.message;
                                    Log.e(TAG, "Saved session restoration failed: " + reason);
                                    handleSessionRestoreFailure(reason);
                                }
                            });
                        }
                    });
        } catch (Exception e) {
            Log.e(TAG, "Session restoration failed", e);

            if (!isFinishing() && !isDestroyed()) {
                showAuthenticationInterface();
                showMessage(
                        "Your saved session could not be restored. Please sign in again.");
            }
        }
    }

    /**
     * A temporary network failure while refreshing Supabase must not
     * immediately discard an otherwise readable, encrypted local session.
     * If this account has biometric unlock enabled, allow its owner to verify
     * locally and enter the app. Authenticated API calls will still refresh
     * and validate the session with Supabase when connectivity returns.
     */
    private void handleSessionRestoreFailure(String reason) {
        String normalizedReason = reason == null
                ? "" : reason.toLowerCase(java.util.Locale.US);

        boolean temporaryNetworkFailure =
                normalizedReason.contains("unable to resolve host")
                || normalizedReason.contains("failed to connect")
                || normalizedReason.contains("connection reset")
                || normalizedReason.contains("connection refused")
                || normalizedReason.contains("network is unreachable")
                || normalizedReason.contains("timed out")
                || normalizedReason.contains("timeout")
                || normalizedReason.contains("socket")
                || normalizedReason.contains("no address associated with hostname")
                || normalizedReason.contains("software caused connection abort");

        if (!temporaryNetworkFailure) {
            showAuthenticationInterface();
            showMessage("Your saved session could not be restored. Please sign in again. " + reason);
            return;
        }

        sessionManager.getSavedAccount(localAccount -> {
            if (isFinishing() || isDestroyed() || navigationStarted) return;

            if (localAccount == null || !localAccount.success
                    || !BiometricLoginManager.isEnabledForUser(
                            AuthActivity.this, localAccount.userId)) {
                showAuthenticationInterface();
                showMessage("Your saved session could not be restored. Please sign in again. " + reason);
                return;
            }

            if (!BiometricLoginManager.isAvailable(AuthActivity.this)) {
                BiometricLoginManager.setEnabledForUser(
                        AuthActivity.this, localAccount.userId, false);
                showAuthenticationInterface();
                showMessage("Biometric unlock is unavailable. Please sign in with your password.");
                return;
            }

            updateStartupStatus("Verify your identity to unlock P AI...");

            BiometricLoginManager.authenticate(
                    AuthActivity.this,
                    "Unlock P AI",
                    "Verify your identity to continue.",
                    "Use password",
                    (success, errorMessage) -> runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed() || navigationStarted) return;

                        if (success) {
                            openMainActivity();
                        } else {
                            showAuthenticationInterface();
                            showMessage("Biometric verification was not completed. Sign in with your password.");
                        }
                    })
            );
        });
    }

    // =========================================================
    // MAIN ACTIVITY NAVIGATION
    // =========================================================

    private void openMainActivity() {
        if (isFinishing() || isDestroyed() || navigationStarted) return;

        // If session restoration finishes quickly, let the full brand animation
        // complete before opening the dashboard.
        if (startupScreenVisible) {
            long elapsed = SystemClock.uptimeMillis() - startupStartedAt;
            long remaining = STARTUP_ANIMATION_DURATION_MS - elapsed;
            if (remaining > 0L) {
                if (!navigationScheduled) {
                    navigationScheduled = true;
                    mainHandler.postDelayed(completeStartupNavigation, remaining);
                }
                return;
            }
        }

        openMainActivityNow();
    }

    private void openMainActivityNow() {
        if (isFinishing() || isDestroyed() || navigationStarted) return;

        navigationStarted = true;
        startupScreenVisible = false;
        mainHandler.removeCallbacks(revealAuthAfterDelay);
        mainHandler.removeCallbacks(completeStartupNavigation);

        Intent intent = new Intent(AuthActivity.this, MainActivity.class);
        intent.setFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TASK);

        startActivity(intent);
        finish();
    }

    // =========================================================
    // LOADING STATE
    // =========================================================

    private void setBusy(boolean value) {
        busy = value;

        if (actionButton == null) return;

        actionButton.setEnabled(!value);
        actionButton.setAlpha(value ? 0.6f : 1f);
        actionButton.setText(
                value
                        ? "Please wait..."
                        : passwordResetMode
                                ? "Update Password"
                                : registrationMode
                                        ? "Create Account"
                                        : "Sign In");
    }

    // =========================================================
    // USER MESSAGES
    // =========================================================

    private void showMessage(String message) {
        if (message == null || message.trim().isEmpty()) {
            message = "Something went wrong. Please try again.";
        }

        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    // =========================================================
    // DISPLAY DIMENSIONS
    // =========================================================

    private int dp(int value) {
        return (int) (
                value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
