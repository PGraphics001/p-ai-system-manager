package com.pgraphics.paisystemmanager;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/**
 * First-run, replayable in-app introduction to P AI System Manager.
 * A user's Skip or Finish choice is stored locally and never blocks app access.
 */
public class PAIMasterGuideActivity extends Activity {

    public static final String PREFS_NAME = "pai_master_guide";
    public static final String KEY_DECIDED = "guide_decided";
    private static final int TOTAL_STEPS = 7;

    private int step = 0;
    private LinearLayout root;
    private TextView stepLabel;
    private TextView title;
    private TextView description;
    private TextView tip;
    private ProgressBar progress;
    private TextView backButton;
    private TextView nextButton;

    private static final String[] TITLES = {
            "Welcome to PAI",
            "Your Home Dashboard",
            "Talk to PAI",
            "Explore Device Tools",
            "Protect Your Phone",
            "Keep Your Private Files Safe",
            "Make PAI Work Your Way"
    };

    private static final String[] DESCRIPTIONS = {
            "Welcome to P AI System Manager. This short tour will show you where to find the main tools and how to use them. You can skip now or return to Learn PAI whenever you need help.",
            "The Home screen is your control centre. It brings together device information, useful shortcuts and your main management tools. Tap a card to open the feature it describes.",
            "Open Chat from the bottom navigation to ask PAI questions and get help. Describe what you want in clear, simple words. You can return to Home whenever you are finished.",
            "Device Tools help you review and manage your phone. Storage Manager helps you inspect storage, System Monitor shows device readings, and App Manager lets you browse installed apps.",
            "Use Intruder Alert / Anti Theft to review protection options and configure the available detection features. Read each permission explanation carefully and enable only the protection you want.",
            "Open PAI File Vault to protect files you choose. Follow the in-app prompts when selecting files, setting your vault password and restoring items. Keep your password somewhere safe.",
            "Use the settings button and More menu to find preferences, account options, updates and help. You can replay this tour at any time using Learn PAI on the Home screen."
    };

    private static final String[] TIPS = {
            "You are always in control. Choose Skip Guide to go straight to PAI.",
            "Device readings are information about your phone; tap available cards for more details.",
            "Avoid sharing passwords, PINs or other private information in chat.",
            "Some actions may open Android settings because Android controls those system permissions.",
            "Anti Theft protection depends on Android permissions and device support. Check its status inside the feature.",
            "Only files you select are added to the vault. Do not uninstall PAI before safely restoring files you need.",
            "That is the tour. Select Finish to save your choice, or use Learn PAI to review these lessons again."
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(5, 13, 34));
        getWindow().setNavigationBarColor(Color.rgb(5, 13, 34));
        buildScreen();
        renderStep();
    }

    private void buildScreen() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(24), dp(22), dp(20));
        root.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(5, 13, 34), Color.rgb(8, 35, 76), Color.rgb(4, 16, 39)}));

        TextView brand = text("P AI  •  MASTER GUIDE", 13, Color.rgb(72, 220, 255), true);
        brand.setLetterSpacing(0.08f);
        root.addView(brand, matchWrap());

        TextView subtitle = text("Learn the essentials, one step at a time.", 13,
                Color.rgb(180, 202, 225), false);
        LinearLayout.LayoutParams subtitleParams = matchWrap();
        subtitleParams.topMargin = dp(8);
        root.addView(subtitle, subtitleParams);

        LinearLayout progressRow = new LinearLayout(this);
        progressRow.setGravity(Gravity.CENTER_VERTICAL);
        progressRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams progressRowParams = matchWrap();
        progressRowParams.topMargin = dp(28);
        root.addView(progressRow, progressRowParams);

        stepLabel = text("", 11, Color.rgb(72, 220, 255), true);
        progressRow.addView(stepLabel, new LinearLayout.LayoutParams(
                dp(86), ViewGroup.LayoutParams.WRAP_CONTENT));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(TOTAL_STEPS);
        progress.setProgress(1);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(
                Color.rgb(48, 190, 255)));
        progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(
                Color.rgb(35, 61, 91)));
        progressRow.addView(progress, new LinearLayout.LayoutParams(
                0, dp(6), 1));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(24), dp(20), dp(22));
        GradientDrawable cardBackground = new GradientDrawable();
        cardBackground.setColor(Color.argb(238, 12, 31, 59));
        cardBackground.setCornerRadius(dp(22));
        cardBackground.setStroke(dp(1), Color.argb(150, 43, 168, 235));
        card.setBackground(cardBackground);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        cardParams.topMargin = dp(22);
        cardParams.bottomMargin = dp(18);
        root.addView(card, cardParams);

        TextView assistant = text("✦", 34, Color.rgb(72, 220, 255), true);
        assistant.setGravity(Gravity.CENTER);
        card.addView(assistant, matchWrap());

        title = text("", 23, Color.WHITE, true);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleParams = matchWrap();
        titleParams.topMargin = dp(20);
        card.addView(title, titleParams);

        description = text("", 15, Color.rgb(218, 231, 245), false);
        description.setGravity(Gravity.CENTER);
        description.setLineSpacing(dp(5), 1.0f);
        LinearLayout.LayoutParams descriptionParams = matchWrap();
        descriptionParams.topMargin = dp(16);
        card.addView(description, descriptionParams);

        tip = text("", 12, Color.rgb(102, 218, 250), false);
        tip.setGravity(Gravity.CENTER);
        tip.setPadding(dp(12), dp(13), dp(12), dp(13));
        GradientDrawable tipBackground = new GradientDrawable();
        tipBackground.setColor(Color.argb(100, 22, 91, 132));
        tipBackground.setCornerRadius(dp(12));
        tip.setBackground(tipBackground);
        LinearLayout.LayoutParams tipParams = matchWrap();
        tipParams.topMargin = dp(24);
        card.addView(tip, tipParams);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(actions, matchWrap());

        TextView skipButton = button("SKIP GUIDE", false);
        actions.addView(skipButton, new LinearLayout.LayoutParams(
                0, dp(52), 1));
        skipButton.setOnClickListener(v -> finishGuide());

        backButton = button("BACK", false);
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(
                0, dp(52), 1);
        backParams.leftMargin = dp(8);
        actions.addView(backButton, backParams);
        backButton.setOnClickListener(v -> {
            if (step > 0) {
                step--;
                renderStep();
            }
        });

        nextButton = button("NEXT", true);
        LinearLayout.LayoutParams nextParams = new LinearLayout.LayoutParams(
                0, dp(52), 1);
        nextParams.leftMargin = dp(8);
        actions.addView(nextButton, nextParams);
        nextButton.setOnClickListener(v -> {
            if (step < TOTAL_STEPS - 1) {
                step++;
                renderStep();
            } else {
                finishGuide();
            }
        });

        setContentView(root);
    }

    private void renderStep() {
        stepLabel.setText("STEP " + (step + 1) + " OF " + TOTAL_STEPS);
        progress.setProgress(step + 1);
        title.setText(TITLES[step]);
        description.setText(DESCRIPTIONS[step]);
        tip.setText(TIPS[step]);
        backButton.setVisibility(step == 0 ? View.INVISIBLE : View.VISIBLE);
        nextButton.setText(step == TOTAL_STEPS - 1 ? "FINISH" : "NEXT");
    }

    private void finishGuide() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit().putBoolean(KEY_DECIDED, true).apply();
        finish();
    }

    private TextView button(String label, boolean primary) {
        TextView view = text(label, 12, primary
                ? Color.rgb(4, 20, 42) : Color.WHITE, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(5), dp(12), dp(5), dp(12));
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(13));
        background.setColor(primary ? Color.rgb(72, 220, 255)
                : Color.rgb(24, 51, 82));
        background.setStroke(dp(1), Color.argb(150, 72, 190, 235));
        view.setBackground(background);
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
