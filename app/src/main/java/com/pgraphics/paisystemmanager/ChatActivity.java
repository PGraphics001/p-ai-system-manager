package com.pgraphics.paisystemmanager;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.provider.ContactsContract;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * P AI SYSTEM MANAGER
 *
 * Dedicated AI chat screen.
 *
 * Current responsibilities:
 * - Online AI chat through the P AI Vercel API.
 * - Manual online speech input through Android's speech interface.
 * - User-controlled text-to-speech for individual AI messages.
 * - Local launching of installed applications.
 *
 * Offline recognition and the Vosk background service are deliberately
 * not started from this screen while that feature is being stabilised.
 */
public class ChatActivity extends Activity {

    // ---------------------------------------------------------------------
    // Configuration
    // ---------------------------------------------------------------------

    private static final String API_URL =
            "https://p-ai-system-manager-api.vercel.app/api/chat";

    private static final int AUDIO_PERMISSION_REQUEST = 1001;
    private static final int SPEECH_REQUEST = 1002;
    private static final int CONTACT_CALL_PERMISSION_REQUEST = 1003;
    private static final int CONTACT_NICKNAME_PICKER_REQUEST = 1004;
    private static final int NICKNAME_CONTACT_PERMISSION_REQUEST = 1005;
    private static final String CONTACT_NICKNAMES_PREFS = "pai_contact_nicknames";
    private static final String CONTACT_NICKNAMES_KEY = "aliases";
    private static final String CONTACT_PREFERENCES_PREFS = "pai_contact_preferences";
    private static final String CONTACT_PREFERENCES_KEY = "preferred_contacts";

    private static final int CONNECT_TIMEOUT_MS = 20000;
    private static final int READ_TIMEOUT_MS = 45000;
    private static final int MAX_TTS_CHUNK_LENGTH = 3000;

    // Base names are retained only for one-time, verified legacy migration.
    // Active chat storage appends the authenticated Supabase user ID.
    private static final String HISTORY_PREFS = "pai_conversation_history";
    private static final String HISTORY_KEY = "messages";
    private static final String CONVERSATIONS_PREFS = "pai_conversations";
    private static final String CONVERSATIONS_KEY = "sessions";
    private static final String ACTIVE_CONVERSATION_KEY = "active_id";
    private static final int MAX_CONVERSATIONS = 100;
    private static final int MAX_SAVED_MESSAGES = 500;
    private static final int MAX_CONTEXT_HISTORY_MESSAGES = 20;
    private static final int MAX_CONTEXT_ITEM_LENGTH = 4000;
    private static final int MAX_CONTEXT_TOTAL_LENGTH = 16000;

    private int BACKGROUND_COLOR =
            PAITheme.BACKGROUND;

    private int ACCENT_COLOR =
            PAITheme.CYAN;

    private int PANEL_COLOR =
            PAITheme.PANEL;

    private int USER_BUBBLE_COLOR =
            PAITheme.PANEL_LIGHT;

    // ---------------------------------------------------------------------
    // User interface
    // ---------------------------------------------------------------------

    private LinearLayout rootLayout;
    private LinearLayout chatContainer;
    private ScrollView chatScroll;
    private EditText messageInput;
    private TextView statusText;
    private android.widget.ProgressBar statusProgress;
    private Button retryButton;
    private String lastFailedQuestion;
    private Button sendButton;
    private Button voiceButton;
    private Button newChatButton;
    private Button chatHistoryButton;

    // ---------------------------------------------------------------------
    // System components
    // ---------------------------------------------------------------------

    private TextToSpeech textToSpeech;

    private final ExecutorService aiExecutor =
            Executors.newSingleThreadExecutor();

    // ---------------------------------------------------------------------
    // Application state
    // ---------------------------------------------------------------------

    private volatile boolean isActivityDestroyed = false;
    private boolean requestInProgress = false;
    private boolean textToSpeechReady = false;

    private SharedPreferences historyPreferences;
    private SharedPreferences conversationsPreferences;
    private JSONArray conversations;
    private JSONArray conversationHistory;
    private String activeConversationId;

    private SharedPreferences themePreferences;
    private String themeMode = "dark";
    private boolean lightTheme = false;
    private boolean signingOutFromDrawer = false;
    private int primaryTextColor = Color.WHITE;
    private int secondaryTextColor = PAITheme.MUTED;

    private Button activeSpeechButton;
    private String activeSpeechRequestId;
    private String activeSpeechFinalUtteranceId;
    private String pendingContactCallQuery;
    private ContactMatch pendingContactCallMatch;

    private static final String CONTACT_USAGE_PREFS = "pai_contact_usage";
    private static final String CONTACT_USAGE_KEY = "initiated_calls";

    private static final class ContactMatch {
        final long contactId;
        final String displayName;
        final String phoneNumber;

        ContactMatch(long contactId, String displayName, String phoneNumber) {
            this.contactId = contactId;
            this.displayName = displayName == null ? "Unknown contact" : displayName;
            this.phoneNumber = phoneNumber == null ? "" : phoneNumber;
        }

        String getPhoneNumberSuffix() {
            String digits = phoneNumber.replaceAll("\\D", "");
            return digits.length() > 4 ? digits.substring(digits.length() - 4) : digits;
        }

        String getChooserLabel() {
            return displayName + "  •  ending " + getPhoneNumberSuffix();
        }
    }

    private void applyThemeColors() {
        boolean systemDark = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        lightTheme = "light".equalsIgnoreCase(themeMode)
                || ("system".equalsIgnoreCase(themeMode) && !systemDark);
        if (lightTheme) {
            BACKGROUND_COLOR = Color.rgb(246, 249, 253);
            ACCENT_COLOR = Color.rgb(0, 119, 210);
            PANEL_COLOR = Color.rgb(255, 255, 255);
            USER_BUBBLE_COLOR = Color.rgb(220, 238, 255);
            primaryTextColor = Color.rgb(24, 35, 49);
            secondaryTextColor = Color.rgb(75, 91, 110);
        } else {
            BACKGROUND_COLOR = PAITheme.BACKGROUND;
            ACCENT_COLOR = PAITheme.CYAN;
            PANEL_COLOR = PAITheme.PANEL;
            USER_BUBBLE_COLOR = PAITheme.PANEL_LIGHT;
            primaryTextColor = PAITheme.ICE_WHITE;
            secondaryTextColor = PAITheme.MUTED;
        }
    }

    private Button createDrawerButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setTextColor(primaryTextColor);
        button.setPadding(dp(14), 0, dp(12), 0);
        button.setMinHeight(dp(44));
        button.setSingleLine(true);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setBackground(createRoundedBackground(
                lightTheme ? Color.rgb(255, 255, 255) : PAITheme.PANEL,
                dp(11), Color.TRANSPARENT, 0));
        return button;
    }

    private void addDrawerSectionTitle(LinearLayout parent, String label) {
        TextView heading = new TextView(this);
        heading.setText(label);
        heading.setTextSize(11);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setLetterSpacing(0.08f);
        heading.setTextColor(secondaryTextColor);
        heading.setPadding(dp(5), dp(12), dp(5), dp(5));
        parent.addView(heading);
    }

    private String conversationDateLabel(long timestamp) {
        java.util.Calendar item = java.util.Calendar.getInstance();
        item.setTimeInMillis(timestamp);
        java.util.Calendar today = java.util.Calendar.getInstance();
        if (item.get(java.util.Calendar.YEAR) == today.get(java.util.Calendar.YEAR)
                && item.get(java.util.Calendar.DAY_OF_YEAR) == today.get(java.util.Calendar.DAY_OF_YEAR)) {
            return "Today";
        }
        java.util.Calendar yesterday = (java.util.Calendar) today.clone();
        yesterday.add(java.util.Calendar.DAY_OF_YEAR, -1);
        if (item.get(java.util.Calendar.YEAR) == yesterday.get(java.util.Calendar.YEAR)
                && item.get(java.util.Calendar.DAY_OF_YEAR) == yesterday.get(java.util.Calendar.DAY_OF_YEAR)) {
            return "Yesterday";
        }
        java.util.Calendar weekAgo = (java.util.Calendar) today.clone();
        weekAgo.add(java.util.Calendar.DAY_OF_YEAR, -7);
        if (!item.before(weekAgo)) return "Previous 7 days";
        return new SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(new Date(timestamp));
    }

    private String conversationPreview(JSONObject conversation) {
        JSONArray messages = conversation == null ? null : conversation.optJSONArray("messages");
        if (messages == null || messages.length() == 0) return "No messages yet";
        for (int i = messages.length() - 1; i >= 0; i--) {
            JSONObject message = messages.optJSONObject(i);
            if (message == null) continue;
            String body = message.optString("message", "").trim();
            if (body.isEmpty()) continue;
            String sender = message.optString("sender", "");
            String prefix = "You".equalsIgnoreCase(sender) ? "You: " : "P AI: ";
            body = body.replaceAll("\\s+", " ");
            return prefix + body;
        }
        return "No messages yet";
    }

    private void showChatDrawer() {
        final int drawerBackground = lightTheme
                ? Color.rgb(247, 250, 253) : PAITheme.BACKGROUND;
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(14), dp(16), dp(12));
        panel.setBackgroundColor(drawerBackground);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout brandBlock = new LinearLayout(this);
        brandBlock.setOrientation(LinearLayout.VERTICAL);
        brandBlock.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand = new TextView(this);
        brand.setText("P AI");
        brand.setTextSize(24);
        brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        brand.setTextColor(primaryTextColor);
        brandBlock.addView(brand);
        TextView brandSubtitle = new TextView(this);
        brandSubtitle.setText("SYSTEM MANAGER");
        brandSubtitle.setTextSize(10);
        brandSubtitle.setLetterSpacing(0.14f);
        brandSubtitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        brandSubtitle.setTextColor(ACCENT_COLOR);
        brandBlock.addView(brandSubtitle);
        header.addView(brandBlock, new LinearLayout.LayoutParams(0, dp(58), 1));

        Button searchChats = createDrawerButton("⌕  Search");
        searchChats.setTextSize(13);
        searchChats.setGravity(Gravity.CENTER);
        searchChats.setMinHeight(dp(42));
        header.addView(searchChats, new LinearLayout.LayoutParams(dp(104), dp(42)));
        panel.addView(header);

        Button newChat = createDrawerButton("＋   New chat");
        newChat.setTextColor(lightTheme ? Color.WHITE : Color.rgb(7, 24, 40));
        newChat.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        newChat.setBackground(createRoundedBackground(ACCENT_COLOR, dp(24),
                Color.TRANSPARENT, 0));
        LinearLayout.LayoutParams newChatParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        newChatParams.topMargin = dp(12);
        panel.addView(newChat, newChatParams);

        addDrawerSectionTitle(panel, "RECENT CONVERSATIONS");
        ScrollView historyScroll = new ScrollView(this);
        historyScroll.setFillViewport(false);
        historyScroll.setVerticalScrollBarEnabled(false);
        LinearLayout historyList = new LinearLayout(this);
        historyList.setOrientation(LinearLayout.VERTICAL);

        LinkedHashMap<String, ArrayList<JSONObject>> grouped = new LinkedHashMap<>();
        for (int i = conversations.length() - 1; i >= 0; i--) {
            JSONObject item = conversations.optJSONObject(i);
            if (item == null) continue;
            String dateGroup = conversationDateLabel(
                    item.optLong("updatedAt", item.optLong("createdAt", 0)));
            if (!grouped.containsKey(dateGroup)) grouped.put(dateGroup, new ArrayList<>());
            grouped.get(dateGroup).add(item);
        }
        for (Map.Entry<String, ArrayList<JSONObject>> group : grouped.entrySet()) {
            addDrawerSectionTitle(historyList, group.getKey());
            for (JSONObject item : group.getValue()) {
                String id = item.optString("id", "");
                String title = item.optString("title", "New chat");
                boolean isActive = id.equals(activeConversationId);

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(11), dp(7), dp(10), dp(7));
                row.setBackground(createRoundedBackground(
                        isActive
                                ? (lightTheme ? Color.rgb(225, 239, 251) : PAITheme.PANEL_LIGHT)
                                : drawerBackground,
                        dp(11), isActive
                                ? (lightTheme ? Color.rgb(190, 215, 237) : PAITheme.PANEL_LIGHT)
                                : Color.TRANSPARENT, isActive ? dp(1) : 0));

                View activeMarker = new View(this);
                activeMarker.setBackground(createRoundedBackground(
                        isActive ? ACCENT_COLOR : Color.TRANSPARENT, dp(3),
                        Color.TRANSPARENT, 0));
                LinearLayout.LayoutParams markerParams = new LinearLayout.LayoutParams(dp(3), dp(34));
                markerParams.rightMargin = dp(10);
                row.addView(activeMarker, markerParams);

                LinearLayout details = new LinearLayout(this);
                details.setOrientation(LinearLayout.VERTICAL);
                details.setGravity(Gravity.CENTER_VERTICAL);
                TextView titleView = new TextView(this);
                titleView.setText(title);
                titleView.setTextSize(13);
                titleView.setTypeface(Typeface.DEFAULT, isActive ? Typeface.BOLD : Typeface.NORMAL);
                titleView.setTextColor(primaryTextColor);
                titleView.setSingleLine(true);
                titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
                details.addView(titleView);

                TextView previewView = new TextView(this);
                previewView.setText(conversationPreview(item));
                previewView.setTextSize(11);
                previewView.setTextColor(secondaryTextColor);
                previewView.setSingleLine(true);
                previewView.setEllipsize(android.text.TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                previewParams.topMargin = dp(3);
                details.addView(previewView, previewParams);
                row.addView(details, new LinearLayout.LayoutParams(0, dp(42), 1));

                TextView arrow = new TextView(this);
                arrow.setText("›");
                arrow.setTextSize(22);
                arrow.setTextColor(isActive ? ACCENT_COLOR : secondaryTextColor);
                arrow.setGravity(Gravity.CENTER);
                row.addView(arrow, new LinearLayout.LayoutParams(dp(20), dp(38)));

                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(60));
                rowParams.setMargins(0, 0, 0, dp(5));
                historyList.addView(row, rowParams);
                row.setOnClickListener(v -> {
                    Object drawerTag = v.getTag();
                    if (drawerTag instanceof AlertDialog) ((AlertDialog) drawerTag).dismiss();
                    showConversationOptions(id);
                });
            }
        }
        if (grouped.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Your conversations will appear here.");
            empty.setTextSize(13);
            empty.setTextColor(secondaryTextColor);
            empty.setPadding(dp(8), dp(10), dp(8), dp(10));
            historyList.addView(empty);
        }
        historyScroll.addView(historyList);
        panel.addView(historyScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        View divider = new View(this);
        divider.setBackgroundColor(lightTheme
                ? Color.rgb(220, 228, 238) : PAITheme.CARD_ACCENT);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        dividerParams.setMargins(0, dp(10), 0, dp(9));
        panel.addView(divider, dividerParams);

        addDrawerSectionTitle(panel, "P AI TOOLS");
        LinearLayout toolsRowOne = new LinearLayout(this);
        toolsRowOne.setOrientation(LinearLayout.HORIZONTAL);
        Button nicknames = createDrawerButton("♧  Nicknames");
        Button preferredContacts = createDrawerButton("★  Preferred");
        LinearLayout.LayoutParams toolParams = new LinearLayout.LayoutParams(0, dp(42), 1);
        toolParams.setMargins(0, 0, dp(5), 0);
        toolsRowOne.addView(nicknames, toolParams);
        LinearLayout.LayoutParams secondToolParams = new LinearLayout.LayoutParams(0, dp(42), 1);
        secondToolParams.setMargins(dp(5), 0, 0, 0);
        toolsRowOne.addView(preferredContacts, secondToolParams);
        panel.addView(toolsRowOne);

        LinearLayout toolsRowTwo = new LinearLayout(this);
        toolsRowTwo.setOrientation(LinearLayout.HORIZONTAL);
        Button frequentContacts = createDrawerButton("◷  Frequent");
        Button settings = createDrawerButton("⚙  Settings");
        LinearLayout.LayoutParams thirdToolParams = new LinearLayout.LayoutParams(0, dp(42), 1);
        thirdToolParams.setMargins(0, dp(6), dp(5), 0);
        toolsRowTwo.addView(frequentContacts, thirdToolParams);
        LinearLayout.LayoutParams fourthToolParams = new LinearLayout.LayoutParams(0, dp(42), 1);
        fourthToolParams.setMargins(dp(5), dp(6), 0, 0);
        toolsRowTwo.addView(settings, fourthToolParams);
        panel.addView(toolsRowTwo);

        LinearLayout profileCard = new LinearLayout(this);
        profileCard.setOrientation(LinearLayout.HORIZONTAL);
        profileCard.setGravity(Gravity.CENTER_VERTICAL);
        profileCard.setPadding(dp(12), dp(8), dp(12), dp(8));
        profileCard.setBackground(createRoundedBackground(
                lightTheme ? Color.rgb(235, 243, 251) : PAITheme.PANEL,
                dp(15), lightTheme ? Color.rgb(211, 225, 239) : PAITheme.CARD_ACCENT, dp(1)));
        TextView avatar = new TextView(this);
        avatar.setText("P");
        avatar.setTextSize(18);
        avatar.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        avatar.setTextColor(lightTheme ? Color.WHITE : Color.rgb(7, 24, 40));
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(createRoundedBackground(ACCENT_COLOR, dp(28),
                Color.TRANSPARENT, 0));
        profileCard.addView(avatar, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout profileText = new LinearLayout(this);
        profileText.setOrientation(LinearLayout.VERTICAL);
        profileText.setPadding(dp(11), 0, dp(6), 0);
        TextView profileName = new TextView(this);
        profileName.setText("Your P AI account");
        profileName.setTextSize(14);
        profileName.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        profileName.setTextColor(primaryTextColor);
        profileName.setSingleLine(true);
        profileName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        profileText.addView(profileName);
        TextView profileSubtitle = new TextView(this);
        profileSubtitle.setText("Account and profile details");
        profileSubtitle.setTextSize(11);
        profileSubtitle.setTextColor(secondaryTextColor);
        profileText.addView(profileSubtitle);
        profileCard.addView(profileText, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView profileArrow = new TextView(this);
        profileArrow.setText("›");
        profileArrow.setTextSize(25);
        profileArrow.setTextColor(ACCENT_COLOR);
        profileCard.addView(profileArrow);
        LinearLayout.LayoutParams profileParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(64));
        profileParams.topMargin = dp(3);
        panel.addView(profileCard, profileParams);
        profileCard.setOnClickListener(v -> showChatAccountDetails());

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        TextView footerLabel = new TextView(this);
        footerLabel.setText("P AI  •  Personal assistant");
        footerLabel.setTextSize(11);
        footerLabel.setTextColor(secondaryTextColor);
        footer.addView(footerLabel, new LinearLayout.LayoutParams(0, dp(36), 1));
        Button theme = createDrawerButton("◐  Theme");
        theme.setTextSize(12);
        theme.setGravity(Gravity.CENTER);
        theme.setMinWidth(dp(94));
        theme.setMinHeight(dp(36));
        Button logout = createDrawerButton("↪  Sign out");
        logout.setTextSize(12);
        logout.setGravity(Gravity.CENTER);
        logout.setMinWidth(dp(100));
        logout.setMinHeight(dp(36));
        footer.addView(theme);
        footer.addView(logout);
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(38));
        footerParams.topMargin = dp(5);
        panel.addView(footer, footerParams);

        AlertDialog drawer = new AlertDialog.Builder(this).create();
        drawer.setView(panel);
        drawer.setOnShowListener(d -> {
            PAITheme.styleDialog(drawer, lightTheme);
            if (drawer.getWindow() != null) {
                android.view.Window window = drawer.getWindow();
                window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
                // Use the full available phone width so the drawer matches the approved
                // edge-to-edge navigation layout and its controls do not feel cramped.
                window.setLayout(LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.MATCH_PARENT);
                window.setGravity(Gravity.START | Gravity.TOP);
            }
            for (int i = 0; i < historyList.getChildCount(); i++) {
                View child = historyList.getChildAt(i);
                // Conversation rows are LinearLayouts, not Buttons. Attach the
                // dialog to each history item so tapping a conversation closes
                // the navigation drawer before opening its options.
                child.setTag(drawer);
            }
        });
        newChat.setOnClickListener(v -> { drawer.dismiss(); createNewConversation(); });
        searchChats.setOnClickListener(v -> { drawer.dismiss(); showSearchChatsDialog(); });
        nicknames.setOnClickListener(v -> { drawer.dismiss(); showContactNicknamesDialog(); });
        preferredContacts.setOnClickListener(v -> { drawer.dismiss(); showPreferredContactsDialog(); });
        frequentContacts.setOnClickListener(v -> { drawer.dismiss(); showFrequentContactsDialog(); });
        settings.setOnClickListener(v -> { drawer.dismiss(); showSettingsDialog(); });
        theme.setOnClickListener(v -> { drawer.dismiss(); showThemeDialog(); });
        logout.setOnClickListener(v -> {
            drawer.dismiss();
            PAITheme.showDialog(new AlertDialog.Builder(this)
                    .setTitle("SIGN OUT OF P AI")
                    .setMessage("Are you sure you want to sign out? Your saved conversations will remain on this device.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Sign out", (dialog, which) -> signOutFromChatDrawer()),
                    lightTheme);
        });
        drawer.show();
    }

    private void signOutFromChatDrawer() {
        if (signingOutFromDrawer) return;
        signingOutFromDrawer = true;
        Toast.makeText(this, "Signing out securely...", Toast.LENGTH_SHORT).show();

        AuthSessionManager.getInstance(this).signOut(result -> {
            if (isFinishing() || isDestroyed()) return;

            String message = result != null && result.success
                    ? "You have been signed out."
                    : "Your local session has been cleared. Please sign in again.";
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();

            Intent intent = new Intent(this, AuthActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        });
    }
    private void showChatAccountDetails() {
        AuthSessionManager.getInstance(this).getSavedAccount(result -> {
            if (isFinishing() || isDestroyed()) return;
            if (result == null || !result.success) {
                showMessage(result == null || result.message == null
                        ? "Account details are currently unavailable." : result.message);
                return;
            }
            String name = result.fullName == null || result.fullName.trim().isEmpty()
                    ? "Name not provided" : result.fullName.trim();
            String email = result.email == null || result.email.trim().isEmpty()
                    ? "Email not available" : result.email.trim();
            new AlertDialog.Builder(this)
                    .setTitle("P AI ACCOUNT")
                    .setMessage(name + "\\n" + email
                            + "\\n\\nYour sign-in session is stored securely on this device.")
                    .setPositiveButton("Close", null)
                    .show();
        });
    }

    private void showSearchChatsDialog() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(8));
        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("Search chat titles and messages");
        content.addView(search);
        ScrollView scroll = new ScrollView(this);
        LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(results);
        content.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(300)));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("SEARCH CHATS")
                .setView(content)
                .setNegativeButton("CLOSE", null)
                .create();
        Runnable refresh = () -> {
            results.removeAllViews();
            String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            int matches = 0;
            for (int i = conversations.length() - 1; i >= 0; i--) {
                JSONObject item = conversations.optJSONObject(i);
                if (item == null) continue;
                String title = item.optString("title", "New chat");
                JSONArray messages = item.optJSONArray("messages");
                boolean found = title.toLowerCase(Locale.ROOT).contains(query);
                if (!found && messages != null) {
                    for (int j = 0; j < messages.length(); j++) {
                        JSONObject msg = messages.optJSONObject(j);
                        if (msg != null && msg.optString("message", "").toLowerCase(Locale.ROOT).contains(query)) {
                            found = true; break;
                        }
                    }
                }
                if (!found) continue;
                matches++;
                String id = item.optString("id", "");
                Button result = createDrawerButton(title);
                result.setOnClickListener(v -> { dialog.dismiss(); showConversationOptions(id); });
                results.addView(result);
            }
            if (matches == 0) {
                TextView none = new TextView(this);
                none.setText(query.isEmpty() ? "Start typing to search your chats." : "No matching conversations found.");
                none.setTextColor(secondaryTextColor);
                none.setPadding(dp(6), dp(12), dp(6), dp(12));
                results.addView(none);
            }
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { refresh.run(); }
            @Override public void afterTextChanged(Editable s) { }
        });
        refresh.run();
        dialog.show();
        PAITheme.styleDialog(dialog, lightTheme);
    }

    private void showThemeDialog() {
        String[] choices = {"Dark", "Light", "System Default"};
        int selected = "light".equals(themeMode) ? 1 : ("system".equals(themeMode) ? 2 : 0);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("CHOOSE THEME")
                .setSingleChoiceItems(choices, selected, (clickedDialog, which) -> {
                    themeMode = which == 1 ? "light" : (which == 2 ? "system" : "dark");
                    themePreferences.edit().putString("theme_mode", themeMode).apply();
                    clickedDialog.dismiss();
                    recreate();
                })
                .setNegativeButton("CANCEL", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, lightTheme);

    }

    private LinearLayout createSettingsOption(String icon, String title, String description) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        row.setBackground(createRoundedBackground(
                lightTheme ? Color.rgb(255, 255, 255) : PAITheme.PANEL,
                dp(14), lightTheme ? Color.rgb(222, 231, 241) : PAITheme.CARD_ACCENT, dp(1)));

        TextView iconView = new TextView(this);
        iconView.setText(icon);
        iconView.setTextSize(21);
        iconView.setTextColor(ACCENT_COLOR);
        iconView.setGravity(Gravity.CENTER);
        row.addView(iconView, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout textBlock = new LinearLayout(this);
        textBlock.setOrientation(LinearLayout.VERTICAL);
        textBlock.setPadding(dp(12), 0, dp(6), 0);
        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextSize(14);
        titleView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        titleView.setTextColor(primaryTextColor);
        textBlock.addView(titleView);
        TextView descriptionView = new TextView(this);
        descriptionView.setText(description);
        descriptionView.setTextSize(11);
        descriptionView.setTextColor(secondaryTextColor);
        descriptionView.setPadding(0, dp(3), 0, 0);
        textBlock.addView(descriptionView);
        row.addView(textBlock, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(24);
        arrow.setTextColor(secondaryTextColor);
        row.addView(arrow);
        return row;
    }

    private void showSettingsDialog() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(16), dp(18), dp(14));
        content.setBackgroundColor(lightTheme
                ? Color.rgb(246, 249, 253) : PAITheme.BACKGROUND);

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout headingText = new LinearLayout(this);
        headingText.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("Settings");
        title.setTextSize(23);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextColor(primaryTextColor);
        headingText.addView(title);
        TextView subtitle = new TextView(this);
        subtitle.setText("Manage your P AI experience");
        subtitle.setTextSize(12);
        subtitle.setTextColor(secondaryTextColor);
        subtitle.setPadding(0, dp(3), 0, 0);
        headingText.addView(subtitle);
        heading.addView(headingText, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Button close = createDrawerButton("Close");
        close.setGravity(Gravity.CENTER);
        close.setMinHeight(dp(38));
        close.setTextSize(12);
        heading.addView(close, new LinearLayout.LayoutParams(dp(76), dp(38)));
        content.addView(heading);

        View separator = new View(this);
        separator.setBackgroundColor(lightTheme
                ? Color.rgb(220, 228, 238) : PAITheme.CARD_ACCENT);
        LinearLayout.LayoutParams separatorParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        separatorParams.setMargins(0, dp(16), 0, dp(12));
        content.addView(separator, separatorParams);

        addDrawerSectionTitle(content, "PREFERENCES");
        LinearLayout options = new LinearLayout(this);
        options.setOrientation(LinearLayout.VERTICAL);

        LinearLayout appearance = createSettingsOption(
                "◐", "Appearance", "Choose dark, light or system theme");
        LinearLayout.LayoutParams optionParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(70));
        optionParams.bottomMargin = dp(9);
        options.addView(appearance, optionParams);

        addDrawerSectionTitle(content, "ACCOUNT AND DEVICE");
        LinearLayout account = createSettingsOption(
                "P", "P AI account", "View your signed-in account details");
        LinearLayout.LayoutParams accountParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(70));
        accountParams.bottomMargin = dp(9);
        options.addView(account, accountParams);

        LinearLayout device = createSettingsOption(
                "⚙", "Device settings", "Open your Android system settings");
        options.addView(device, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(70)));

        addDrawerSectionTitle(content, "INFORMATION");
        LinearLayout about = createSettingsOption(
                "i", "About P AI", "Learn about P AI System Manager");
        LinearLayout.LayoutParams aboutParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(70));
        aboutParams.bottomMargin = dp(10);
        options.addView(about, aboutParams);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(options);
        content.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        TextView footer = new TextView(this);
        footer.setText("P AI SYSTEM MANAGER");
        footer.setTextSize(10);
        footer.setLetterSpacing(0.12f);
        footer.setGravity(Gravity.CENTER);
        footer.setTextColor(secondaryTextColor);
        footer.setPadding(0, dp(10), 0, dp(2));
        content.addView(footer);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(content)
                .create();
        close.setOnClickListener(v -> dialog.dismiss());
        appearance.setOnClickListener(v -> {
            dialog.dismiss();
            showThemeDialog();
        });
        account.setOnClickListener(v -> {
            dialog.dismiss();
            showChatAccountDetails();
        });
        device.setOnClickListener(v -> {
            dialog.dismiss();
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
            } catch (Exception e) {
                showMessage("Unable to open Android Settings.");
            }
        });
        about.setOnClickListener(v -> {
            dialog.dismiss();
            PAITheme.showDialog(new AlertDialog.Builder(this)
                    .setTitle("ABOUT P AI SYSTEM MANAGER")
                    .setMessage("P AI System Manager brings AI assistance and device-management tools together in one application.")
                    .setPositiveButton("CLOSE", null), lightTheme);
        });

        dialog.show();
        PAITheme.styleDialog(dialog, lightTheme);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.MATCH_PARENT);
        }
    }

    // ---------------------------------------------------------------------
    // Activity lifecycle
    // ---------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        themePreferences = getSharedPreferences("pai_preferences", MODE_PRIVATE);
        themeMode = themePreferences.getString("theme_mode", "dark");
        applyThemeColors();

        initializeAccountScopedChat();
    }

    /**
     * Resolve the authenticated Supabase user before opening local chat data.
     * Conversation files are account-scoped so another signed-in account
     * cannot see the previous account's local history on this device.
     */
    private void initializeAccountScopedChat() {
        AuthSessionManager.getInstance(this).getSavedAccount(result -> {
            if (isFinishing() || isDestroyed()) return;

            if (result == null || !result.success
                    || result.userId == null
                    || !result.userId.matches("[A-Za-z0-9-]{1,80}")) {
                Toast.makeText(this,
                        "Your signed-in account could not be verified. Please sign in again.",
                        Toast.LENGTH_LONG).show();
                Intent intent = new Intent(this, AuthActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
                return;
            }

            String accountStorageId = result.userId;
            historyPreferences = getSharedPreferences(
                    HISTORY_PREFS + "_" + accountStorageId,
                    MODE_PRIVATE
            );
            conversationsPreferences = getSharedPreferences(
                    CONVERSATIONS_PREFS + "_" + accountStorageId,
                    MODE_PRIVATE
            );

            if (!migrateLegacyConversationStorage(accountStorageId)) {
                Toast.makeText(this,
                        "P AI could not safely prepare your private chat history. Please reopen the chat.",
                        Toast.LENGTH_LONG).show();
                finish();
                return;
            }

            loadConversations();
            buildInterface();
            initializeTextToSpeech();
            updateStatus("Ready");
            if (getIntent().getBooleanExtra("open_history", false)) {
                showConversationHistory();
            }
        });
    }

    /**
     * Assigns the old, unscoped conversation data to the first authenticated
     * account that claims it. The original legacy preferences are retained;
     * migration is copied and verified before account-scoped history is used.
     */
    private boolean migrateLegacyConversationStorage(String accountId) {
        synchronized (ChatActivity.class) {
            SharedPreferences migrationPreferences = getSharedPreferences(
                    "pai_conversation_migration",
                    MODE_PRIVATE
            );
            SharedPreferences legacyConversations = getSharedPreferences(
                    CONVERSATIONS_PREFS,
                    MODE_PRIVATE
            );
            SharedPreferences legacyHistory = getSharedPreferences(
                    HISTORY_PREFS,
                    MODE_PRIVATE
            );

            String legacyOwner = migrationPreferences.getString(
                    "legacy_owner_user_id", "");
            boolean hasLegacyData = legacyConversations.contains(CONVERSATIONS_KEY)
                    || legacyConversations.contains(ACTIVE_CONVERSATION_KEY)
                    || legacyHistory.contains(HISTORY_KEY);

            if (hasLegacyData && legacyOwner.isEmpty()) {
                boolean claimed = migrationPreferences.edit()
                        .putString("legacy_owner_user_id", accountId)
                        .commit();
                if (!claimed) return false;
                legacyOwner = accountId;
            }

            if (hasLegacyData && !accountId.equals(legacyOwner)) {
                // Another account owns the old shared history. Never expose it.
                return true;
            }

            SharedPreferences.Editor editor = conversationsPreferences.edit();
            boolean hasConversationListCopy = false;
            boolean hasActiveConversationCopy = false;
            if (!conversationsPreferences.contains(CONVERSATIONS_KEY)
                    && legacyConversations.contains(CONVERSATIONS_KEY)) {
                editor.putString(CONVERSATIONS_KEY,
                        legacyConversations.getString(CONVERSATIONS_KEY, "[]"));
                hasConversationListCopy = true;
            }
            if (!conversationsPreferences.contains(ACTIVE_CONVERSATION_KEY)
                    && legacyConversations.contains(ACTIVE_CONVERSATION_KEY)) {
                editor.putString(ACTIVE_CONVERSATION_KEY,
                        legacyConversations.getString(ACTIVE_CONVERSATION_KEY, ""));
                hasActiveConversationCopy = true;
            }

            SharedPreferences.Editor historyEditor = historyPreferences.edit();
            boolean hasHistoryCopy = false;
            if (!historyPreferences.contains(HISTORY_KEY)
                    && legacyHistory.contains(HISTORY_KEY)) {
                historyEditor.putString(HISTORY_KEY,
                        legacyHistory.getString(HISTORY_KEY, "[]"));
                hasHistoryCopy = true;
            }

            if ((hasConversationListCopy || hasActiveConversationCopy)
                    && !editor.commit()) return false;
            if (hasHistoryCopy && !historyEditor.commit()) return false;

            // Verify each copied value independently before opening the chat.
            if (hasConversationListCopy
                    && !conversationsPreferences.getString(CONVERSATIONS_KEY, "")
                    .equals(legacyConversations.getString(CONVERSATIONS_KEY, "[]"))) {
                return false;
            }
            if (hasActiveConversationCopy
                    && !conversationsPreferences.getString(ACTIVE_CONVERSATION_KEY, "")
                    .equals(legacyConversations.getString(ACTIVE_CONVERSATION_KEY, ""))) {
                return false;
            }
            if (hasHistoryCopy
                    && !historyPreferences.getString(HISTORY_KEY, "")
                    .equals(legacyHistory.getString(HISTORY_KEY, "[]"))) {
                return false;
            }
            return true;
        }
    }

    @Override
    protected void onDestroy() {
        isActivityDestroyed = true;

        stopCurrentSpeech();

        if (textToSpeech != null) {
            try {
                textToSpeech.stop();
                textToSpeech.shutdown();
            } catch (Exception ignored) {
                // The engine may already have been released.
            }
            textToSpeech = null;
        }

        aiExecutor.shutdownNow();

        super.onDestroy();
    }

    // ---------------------------------------------------------------------
    // Interface construction
    // ---------------------------------------------------------------------

    private void buildInterface() {
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setPadding(dp(12), dp(8), dp(12), dp(8));
        rootLayout.setBackgroundColor(lightTheme
                ? Color.rgb(246, 249, 253) : PAITheme.BACKGROUND);

        // Calm, compact P AI header with a distinct brand mark and balanced actions.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(7), dp(5), dp(7), dp(5));
        header.setBackground(createRoundedBackground(PANEL_COLOR, dp(18),
                lightTheme ? Color.rgb(222, 230, 240) : PAITheme.CARD_ACCENT, dp(1)));

        chatHistoryButton = createIconButton("☰", "Open chat history");
        newChatButton = createIconButton("＋", "Start a new chat");

        TextView brandMark = new TextView(this);
        brandMark.setText("P");
        brandMark.setTextSize(19);
        brandMark.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        brandMark.setTextColor(Color.WHITE);
        brandMark.setGravity(Gravity.CENTER);
        brandMark.setBackground(createRoundedBackground(ACCENT_COLOR, dp(13),
                ACCENT_COLOR, 0));

        LinearLayout brandBlock = new LinearLayout(this);
        brandBlock.setOrientation(LinearLayout.VERTICAL);
        brandBlock.setGravity(Gravity.CENTER_VERTICAL);
        brandBlock.setPadding(dp(10), 0, 0, 0);

        TextView title = new TextView(this);
        title.setText("P AI");
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextColor(primaryTextColor);

        TextView brandSubtitle = new TextView(this);
        brandSubtitle.setText("SYSTEM MANAGER");
        brandSubtitle.setTextSize(9);
        brandSubtitle.setLetterSpacing(0.14f);
        brandSubtitle.setTextColor(secondaryTextColor);

        brandBlock.addView(title);
        brandBlock.addView(brandSubtitle);

        header.addView(chatHistoryButton, new LinearLayout.LayoutParams(dp(42), dp(44)));
        LinearLayout.LayoutParams markParams = new LinearLayout.LayoutParams(dp(34), dp(34));
        markParams.leftMargin = dp(8);
        header.addView(brandMark, markParams);
        header.addView(brandBlock, new LinearLayout.LayoutParams(0, dp(44), 1));
        header.addView(newChatButton, new LinearLayout.LayoutParams(dp(42), dp(44)));
        rootLayout.addView(header, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(58)));

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER);
        statusRow.setPadding(dp(12), dp(1), dp(12), dp(7));

        statusProgress = new android.widget.ProgressBar(this, null,
                android.R.attr.progressBarStyleSmall);
        statusProgress.setIndeterminate(true);
        statusProgress.setIndeterminateTintList(
                android.content.res.ColorStateList.valueOf(ACCENT_COLOR));
        statusProgress.setVisibility(View.GONE);
        LinearLayout.LayoutParams progressParams =
                new LinearLayout.LayoutParams(dp(15), dp(15));
        progressParams.rightMargin = dp(7);
        statusRow.addView(statusProgress, progressParams);

        statusText = new TextView(this);
        statusText.setText("Starting P AI...");
        statusText.setTextSize(12);
        statusText.setTextColor(secondaryTextColor);
        statusText.setGravity(Gravity.CENTER_VERTICAL);
        statusText.setSingleLine(true);
        statusRow.addView(statusText, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        retryButton = new Button(this);
        retryButton.setText("RETRY");
        retryButton.setTextSize(10);
        retryButton.setAllCaps(true);
        retryButton.setTextColor(ACCENT_COLOR);
        retryButton.setMinWidth(0);
        retryButton.setMinHeight(0);
        retryButton.setPadding(dp(10), 0, dp(10), 0);
        retryButton.setBackground(createRoundedBackground(PANEL_COLOR, dp(14),
                lightTheme ? Color.rgb(210, 224, 239) : PAITheme.CARD_ACCENT, dp(1)));
        retryButton.setVisibility(View.GONE);
        retryButton.setContentDescription("Retry the last failed message");
        retryButton.setOnClickListener(v -> retryLastMessage());
        statusRow.addView(retryButton, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(30)));

        rootLayout.addView(statusRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        chatHistoryButton.setOnClickListener(v -> showChatDrawer());
        newChatButton.setOnClickListener(v -> createNewConversation());

        chatScroll = new ScrollView(this);
        chatScroll.setFillViewport(true);
        chatScroll.setSmoothScrollingEnabled(true);
        chatScroll.setClipToPadding(false);

        chatContainer = new LinearLayout(this);
        chatContainer.setOrientation(LinearLayout.VERTICAL);
        chatContainer.setPadding(dp(2), dp(6), dp(2), dp(10));
        chatScroll.addView(chatContainer, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));

        rootLayout.addView(chatScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // Compact, accessible composer with a quiet surface and clear primary action.
        LinearLayout composer = new LinearLayout(this);
        composer.setOrientation(LinearLayout.HORIZONTAL);
        composer.setGravity(Gravity.CENTER_VERTICAL);
        composer.setPadding(dp(7), dp(5), dp(7), dp(5));
        composer.setMinimumHeight(dp(56));
        composer.setBackground(createRoundedBackground(PANEL_COLOR, dp(23),
                lightTheme ? Color.rgb(218, 228, 240) : PAITheme.CARD_ACCENT, dp(1)));

        messageInput = new EditText(this);
        messageInput.setHint("Message P AI");
        messageInput.setTextColor(primaryTextColor);
        messageInput.setHintTextColor(lightTheme
                ? Color.rgb(115, 130, 148) : Color.rgb(145, 160, 180));
        messageInput.setTextSize(16);
        messageInput.setSingleLine(false);
        messageInput.setMinLines(1);
        messageInput.setMaxLines(4);
        messageInput.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        messageInput.setPadding(dp(10), dp(8), dp(6), dp(8));
        messageInput.setBackgroundColor(Color.TRANSPARENT);
        messageInput.setIncludeFontPadding(false);
        messageInput.setContentDescription("Write a message to P AI");
        composer.addView(messageInput, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        voiceButton = createComposerIconButton("🎙", "Start voice input");
        sendButton = createComposerIconButton("↑", "Send message");
        sendButton.setVisibility(View.GONE);
        LinearLayout.LayoutParams voiceParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        voiceParams.leftMargin = dp(3);
        LinearLayout.LayoutParams sendParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        sendParams.leftMargin = dp(3);
        composer.addView(voiceButton, voiceParams);
        composer.addView(sendButton, sendParams);
        rootLayout.addView(composer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        voiceButton.setOnClickListener(v -> startManualVoiceRecognition());
        sendButton.setOnClickListener(v -> sendMessage());
        messageInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateComposerButtons();
            }
            @Override public void afterTextChanged(Editable editable) { }
        });

        setContentView(rootLayout);
        restoreConversationHistory();
        updateComposerButtons();
    }

    private Button createIconButton(String icon, String description) {
        Button button = new Button(this);
        button.setText(icon);
        button.setTextSize(22);
        button.setTextColor(primaryTextColor);
        button.setAllCaps(false);
        button.setContentDescription(description);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setPadding(0, 0, 0, 0);
        button.setBackground(createRoundedBackground(PANEL_COLOR, dp(15),
                PAITheme.ROYAL_BLUE, dp(1)));
        return button;
    }

    private Button createComposerIconButton(String icon, String description) {
        Button button = new Button(this);
        button.setText(icon);
        button.setTextSize("↑".equals(icon) ? 25 : 20);
        boolean isSend = "↑".equals(icon);
        button.setTextColor(isSend ? Color.rgb(7, 29, 45)
                : (lightTheme ? Color.rgb(48, 67, 88) : Color.rgb(207, 222, 236)));
        button.setAllCaps(false);
        button.setContentDescription(description);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setPadding(0, 0, 0, 0);
        int color = isSend ? ACCENT_COLOR
                : (lightTheme ? Color.rgb(235, 241, 248) : PAITheme.PANEL_LIGHT);
        int stroke = isSend ? ACCENT_COLOR
                : (lightTheme ? Color.rgb(224, 232, 241) : PAITheme.CARD_ACCENT);
        button.setBackground(createRoundedBackground(color, dp(20), stroke, isSend ? 0 : dp(1)));
        return button;
    }

    private GradientDrawable createRoundedBackground(int color, int radius,
                                                       int strokeColor, int strokeWidth) {
        GradientDrawable drawable;
        if (lightTheme) {
            drawable = new GradientDrawable();
            drawable.setColor(color);
        } else {
            // Give dark-mode controls a subtle electric-blue depth instead of
            // flat blocks, while keeping the existing shape and dimensions.
            int topColor = Color.rgb(
                    Math.min(255, Color.red(color) + 14),
                    Math.min(255, Color.green(color) + 24),
                    Math.min(255, Color.blue(color) + 34));
            drawable = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[] {topColor, color});
        }
        drawable.setCornerRadius(radius);
        if (strokeWidth > 0) drawable.setStroke(strokeWidth, strokeColor);
        return drawable;
    }

    private void updateComposerButtons() {
        if (messageInput == null || sendButton == null || voiceButton == null) return;
        boolean hasText = !messageInput.getText().toString().trim().isEmpty();
        voiceButton.setVisibility(hasText ? View.GONE : View.VISIBLE);
        sendButton.setVisibility(hasText ? View.VISIBLE : View.GONE);
        sendButton.setEnabled(!requestInProgress);
        voiceButton.setEnabled(!requestInProgress);
    }

    // ---------------------------------------------------------------------
    // Chat message rendering
    // ---------------------------------------------------------------------

    /**
     * Adds a message to the conversation.
     * Only messages from P AI receive an individual read-aloud button.
     */
    private void addChatMessage(String sender, String message) {
        if (isActivityDestroyed || chatContainer == null) {
            return;
        }

        String safeSender = sender == null ? "System" : sender;
        String safeMessage = message == null ? "" : message;
        persistChatMessage(safeSender, safeMessage);
        renderChatMessage(safeSender, safeMessage);
    }

    /** Renders a saved or newly-created message without saving it twice. */
    private void renderChatMessage(String sender, String message) {
        if (isActivityDestroyed || chatContainer == null) return;

        boolean isUser = "You".equalsIgnoreCase(sender);
        boolean isAssistant = "P AI".equalsIgnoreCase(sender);

        LinearLayout messageRow = new LinearLayout(this);
        messageRow.setOrientation(LinearLayout.HORIZONTAL);
        messageRow.setGravity(isUser ? Gravity.END : Gravity.START);

        LinearLayout messageCard = new LinearLayout(this);
        messageCard.setOrientation(LinearLayout.VERTICAL);

        if (isUser) {
            // User messages use a calm, softly tinted bubble aligned to the right.
            messageCard.setPadding(dp(14), dp(10), dp(14), dp(7));
            messageCard.setBackground(createRoundedBackground(
                    USER_BUBBLE_COLOR, dp(19), USER_BUBBLE_COLOR, 0));
        } else if (isAssistant) {
            // Give P AI replies a quiet surface so longer answers are easier to follow.
            messageCard.setPadding(dp(12), dp(9), dp(12), dp(5));
            messageCard.setBackground(createRoundedBackground(PANEL_COLOR, dp(17),
                    lightTheme ? Color.rgb(225, 232, 241) : PAITheme.PANEL_LIGHT, dp(1)));
        } else {
            messageCard.setPadding(dp(13), dp(10), dp(13), dp(8));
            int systemColor = PAITheme.PANEL_LIGHT;
            messageCard.setBackground(createRoundedBackground(
                    systemColor, dp(19), systemColor, 0));
        }

        // Keep P AI identity visible without repeating labels on user messages.
        if (isAssistant || (!isUser && !isAssistant)) {
            TextView senderView = new TextView(this);
            senderView.setText(isAssistant ? "P AI" : (sender == null ? "System" : sender));
            senderView.setTextSize(11);
            senderView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            senderView.setLetterSpacing(0.04f);
            senderView.setTextColor(isAssistant ? ACCENT_COLOR : secondaryTextColor);
            senderView.setPadding(0, 0, 0, dp(2));
            messageCard.addView(senderView);
        }

        TextView messageView = new TextView(this);
        messageView.setText(message == null ? "" : message);
        messageView.setTextSize(15.5f);
        messageView.setTextColor(primaryTextColor);
        messageView.setTextIsSelectable(true);
        messageView.setIncludeFontPadding(true);
        messageView.setGravity(Gravity.TOP | Gravity.START);
        messageView.setHorizontallyScrolling(false);
        messageView.setSingleLine(false);
        messageView.setLineSpacing(dp(4), 1.13f);
        messageView.setPadding(0, dp(4), 0, dp(7));

        // Use a deterministic bubble width and let the TextView measure its
        // full natural height. This prevents user-message lines being clipped
        // by WRAP_CONTENT width/height measurement on different Android devices.
        // Also disable syllable hyphenation so words stay intact.
        messageView.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        messageView.setHyphenationFrequency(
                android.text.Layout.HYPHENATION_FREQUENCY_NONE);

        int screenWidthPx = getResources().getDisplayMetrics().widthPixels;
        int maxBubbleWidthPx = Math.min(
                (int) (screenWidthPx * 0.88f),
                dp(640)
        );

        messageView.setMaxWidth(Math.max(dp(160),
                maxBubbleWidthPx - (isUser ? dp(26) : dp(4))));
        LinearLayout.LayoutParams messageTextParams = new LinearLayout.LayoutParams(
                isAssistant ? LinearLayout.LayoutParams.MATCH_PARENT
                        : LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        messageCard.addView(messageView, messageTextParams);

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);

        TextView copyIcon = createMessageActionIcon("⧉", "Copy message");
        copyIcon.setOnClickListener(v -> copyMessageToClipboard(message));
        actionRow.addView(copyIcon, new LinearLayout.LayoutParams(dp(38), dp(34)));

        if (isAssistant && message != null && !message.trim().isEmpty()) {
            Button readButton = new Button(this);
            readButton.setText("◖))");
            readButton.setTextSize(17);
            readButton.setAllCaps(false);
            readButton.setTextColor(primaryTextColor);
            readButton.setContentDescription("Read this response aloud");
            readButton.setMinWidth(0);
            readButton.setMinHeight(0);
            readButton.setPadding(0, 0, 0, 0);
            readButton.setBackground(createRoundedBackground(Color.TRANSPARENT,
                    dp(12), Color.TRANSPARENT, 0));
            actionRow.addView(readButton, new LinearLayout.LayoutParams(dp(38), dp(34)));
            readButton.setOnClickListener(v -> handleReadAloudClick(message, readButton));
        }

        messageCard.addView(actionRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(34)));

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                isAssistant ? LinearLayout.LayoutParams.MATCH_PARENT
                        : LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.setMargins(dp(2), dp(7), dp(2), dp(7));
        messageRow.addView(messageCard, cardParams);

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        chatContainer.addView(messageRow, rowParams);
        chatScroll.post(() -> chatScroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private TextView createMessageActionIcon(String icon, String description) {
        TextView view = new TextView(this);
        view.setText(icon);
        view.setTextSize(19);
        view.setTextColor(secondaryTextColor);
        view.setGravity(Gravity.CENTER);
        view.setContentDescription(description);
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }

    private void copyMessageToClipboard(String message) {
        if (message == null || message.trim().isEmpty()) return;
        try {
            ClipboardManager clipboard = (ClipboardManager)
                    getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("P AI message", message));
                showMessage("Message copied.");
            }
        } catch (Exception e) {
            showMessage("Unable to copy this message.");
        }
    }

    // ---------------------------------------------------------------------
    // Multiple conversations and private local storage
    // ---------------------------------------------------------------------

    private void loadConversations() {
        String saved = conversationsPreferences.getString(
                CONVERSATIONS_KEY, "[]");
        try {
            conversations = new JSONArray(saved);
        } catch (JSONException e) {
            conversations = new JSONArray();
        }

        activeConversationId = conversationsPreferences.getString(
                ACTIVE_CONVERSATION_KEY, null);

        // Migrate the previous single-chat history without deleting it.
        if (conversations.length() == 0) {
            String oldHistory = historyPreferences.getString(HISTORY_KEY, "[]");
            try {
                JSONArray oldMessages = new JSONArray(oldHistory);
                if (oldMessages.length() > 0) {
                    JSONObject migrated = new JSONObject();
                    String id = UUID.randomUUID().toString();
                    migrated.put("id", id);
                    migrated.put("title", deriveConversationTitle(oldMessages));
                    migrated.put("createdAt", System.currentTimeMillis());
                    migrated.put("updatedAt", System.currentTimeMillis());
                    migrated.put("messages", oldMessages);
                    conversations.put(migrated);
                    activeConversationId = id;
                }
            } catch (JSONException ignored) {
                // A damaged legacy history must not prevent app startup.
            }
        }

        if (findConversation(activeConversationId) == null
                && conversations.length() > 0) {
            JSONObject mostRecent = conversations.optJSONObject(
                    conversations.length() - 1);
            activeConversationId = mostRecent == null
                    ? null : mostRecent.optString("id", null);
        }

        if (conversations.length() == 0 || findConversation(activeConversationId) == null) {
            createConversationRecord("New chat");
        } else {
            loadActiveConversationMessages();
        }
        trimConversationLimit();
        saveConversations();
    }

    private JSONObject createConversationRecord(String title) {
        JSONObject conversation = new JSONObject();
        String id = UUID.randomUUID().toString();
        long now = System.currentTimeMillis();
        try {
            conversation.put("id", id);
            conversation.put("title", title);
            conversation.put("createdAt", now);
            conversation.put("updatedAt", now);
            conversation.put("messages", new JSONArray());
            conversations.put(conversation);
            activeConversationId = id;
            conversationHistory = conversation.optJSONArray("messages");
            trimConversationLimit();
            saveConversations();
            return conversation;
        } catch (JSONException e) {
            conversationHistory = new JSONArray();
            return null;
        }
    }

    private JSONObject findConversation(String id) {
        if (id == null || conversations == null) return null;
        for (int i = 0; i < conversations.length(); i++) {
            JSONObject item = conversations.optJSONObject(i);
            if (item != null && id.equals(item.optString("id", ""))) {
                return item;
            }
        }
        return null;
    }

    private void loadActiveConversationMessages() {
        JSONObject active = findConversation(activeConversationId);
        if (active == null) {
            conversationHistory = new JSONArray();
            return;
        }
        JSONArray messages = active.optJSONArray("messages");
        conversationHistory = messages == null ? new JSONArray() : messages;
    }

    private void saveConversations() {
        if (conversations == null) conversations = new JSONArray();
        conversationsPreferences.edit()
                .putString(CONVERSATIONS_KEY, conversations.toString())
                .putString(ACTIVE_CONVERSATION_KEY, activeConversationId == null ? "" : activeConversationId)
                .apply();
    }

    private void trimConversationLimit() {
        while (conversations.length() > MAX_CONVERSATIONS) {
            JSONObject oldest = conversations.optJSONObject(0);
            String oldestId = oldest == null ? "" : oldest.optString("id", "");
            // Never evict the active chat while enforcing the storage limit.
            conversations.remove(oldestId.equals(activeConversationId) ? 1 : 0);
        }
    }

    private String deriveConversationTitle(JSONArray messages) {
        if (messages != null) {
            for (int i = 0; i < messages.length(); i++) {
                JSONObject item = messages.optJSONObject(i);
                if (item != null && "You".equalsIgnoreCase(
                        item.optString("sender", ""))) {
                    String text = item.optString("message", "").trim();
                    if (!text.isEmpty()) return shortenTitle(text);
                }
            }
        }
        return "Previous conversation";
    }

    private String shortenTitle(String text) {
        String clean = text.replaceAll("\\s+", " ").trim();
        if (clean.length() > 38) return clean.substring(0, 35) + "...";
        return clean.isEmpty() ? "New chat" : clean;
    }

    private void restoreConversationHistory() {
        loadActiveConversationMessages();
        if (conversationHistory == null || conversationHistory.length() == 0) {
            addChatMessage("P AI",
                    "Hello! I am P AI, your personal assistant. How can I help you?");
            return;
        }
        for (int i = 0; i < conversationHistory.length(); i++) {
            JSONObject item = conversationHistory.optJSONObject(i);
            if (item != null) {
                renderChatMessage(item.optString("sender", "System"),
                        item.optString("message", ""));
            }
        }
    }

    private void persistChatMessage(String sender, String message) {
        if (conversationHistory == null) conversationHistory = new JSONArray();
        try {
            JSONObject item = new JSONObject();
            item.put("sender", sender);
            item.put("message", message);
            item.put("timestamp", System.currentTimeMillis());
            conversationHistory.put(item);
            while (conversationHistory.length() > MAX_SAVED_MESSAGES) {
                conversationHistory.remove(0);
            }

            JSONObject active = findConversation(activeConversationId);
            if (active != null) {
                active.put("messages", conversationHistory);
                active.put("updatedAt", System.currentTimeMillis());
                if ("New chat".equals(active.optString("title", "New chat"))
                        && "You".equalsIgnoreCase(sender)) {
                    active.put("title", shortenTitle(message));
                }
            }
            saveConversations();
        } catch (JSONException e) {
            showMessage("P AI could not save this message locally.");
        }
    }

    private void createNewConversation() {
        if (requestInProgress) {
            showMessage("Please wait for P AI to finish the current response.");
            return;
        }
        clearFailedRequest();
        stopCurrentSpeech();
        createConversationRecord("New chat");
        chatContainer.removeAllViews();
        addChatMessage("P AI",
                "Hello! I am P AI, your personal assistant. How can I help you?");
        updateStatus("New conversation");
    }

    private void showConversationHistory() {
        if (requestInProgress) {
            showMessage("Please wait until the current response is complete.");
            return;
        }
        if (conversations == null || conversations.length() == 0) {
            showMessage("No saved conversations yet.");
            return;
        }

        final String[] ids = new String[conversations.length()];
        String[] titles = new String[conversations.length()];
        for (int i = conversations.length() - 1, display = 0; i >= 0; i--, display++) {
            JSONObject item = conversations.optJSONObject(i);
            ids[display] = item == null ? "" : item.optString("id", "");
            String title = item == null ? "Untitled chat" : item.optString("title", "New chat");
            titles[display] = (ids[display].equals(activeConversationId) ? "✓  " : "") + title;
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("CHAT HISTORY")
                .setItems(titles, (clickedDialog, which) -> showConversationOptions(ids[which]))
                .setNegativeButton("CLOSE", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, lightTheme);

    }

    private void showConversationOptions(String conversationId) {
        JSONObject selected = findConversation(conversationId);
        if (selected == null) return;
        String title = selected.optString("title", "New chat");
        String[] actions = {"OPEN CHAT", "RENAME CHAT", "DELETE CHAT"};
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(actions, (clickedDialog, which) -> {
                    if (which == 0) openConversation(conversationId);
                    else if (which == 1) renameConversation(conversationId);
                    else confirmDeleteConversation(conversationId);
                })
                .setNegativeButton("CANCEL", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, lightTheme);

    }

    private void openConversation(String conversationId) {
        if (requestInProgress) return;
        JSONObject selected = findConversation(conversationId);
        if (selected == null) return;
        clearFailedRequest();
        stopCurrentSpeech();
        activeConversationId = conversationId;
        loadActiveConversationMessages();
        chatContainer.removeAllViews();
        for (int i = 0; i < conversationHistory.length(); i++) {
            JSONObject item = conversationHistory.optJSONObject(i);
            if (item != null) renderChatMessage(
                    item.optString("sender", "System"),
                    item.optString("message", ""));
        }
        saveConversations();
        updateStatus("Opened: " + selected.optString("title", "Chat"));
    }

    private void renameConversation(String conversationId) {
        JSONObject selected = findConversation(conversationId);
        if (selected == null) return;
        EditText titleInput = new EditText(this);
        titleInput.setSingleLine(true);
        titleInput.setText(selected.optString("title", "New chat"));
        titleInput.setSelection(titleInput.getText().length());
        int padding = dp(20);
        LinearLayout holder = new LinearLayout(this);
        holder.setPadding(padding, dp(4), padding, 0);
        holder.addView(titleInput);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("RENAME CHAT")
                .setView(holder)
                .setNegativeButton("CANCEL", null)
                .setPositiveButton("SAVE", (clickedDialog, which) -> {
                    String name = titleInput.getText().toString().trim();
                    if (name.isEmpty()) {
                        showMessage("Chat title cannot be empty.");
                        return;
                    }
                    try {
                        selected.put("title", shortenTitle(name));
                        selected.put("updatedAt", System.currentTimeMillis());
                        saveConversations();
                        if (conversationId.equals(activeConversationId)) {
                            updateStatus("Chat renamed: " + shortenTitle(name));
                        }
                    } catch (JSONException e) {
                        showMessage("Unable to rename this chat.");
                    }
                })
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, lightTheme);

    }

    private void confirmDeleteConversation(String conversationId) {
        JSONObject selected = findConversation(conversationId);
        if (selected == null) return;
        String title = selected.optString("title", "this chat");
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("DELETE CHAT?")
                .setMessage("Permanently delete \"" + title + "\"? This cannot be undone.")
                .setNegativeButton("CANCEL", null)
                .setPositiveButton("DELETE", (clickedDialog, which) -> deleteConversation(conversationId))
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, lightTheme);

    }

    private void deleteConversation(String conversationId) {
        if (requestInProgress) {
            showMessage("Wait for the current response before deleting a chat.");
            return;
        }
        int removeIndex = -1;
        for (int i = 0; i < conversations.length(); i++) {
            JSONObject item = conversations.optJSONObject(i);
            if (item != null && conversationId.equals(item.optString("id", ""))) {
                removeIndex = i;
                break;
            }
        }
        if (removeIndex < 0) return;
        boolean deletingActive = conversationId.equals(activeConversationId);
        conversations.remove(removeIndex);
        if (deletingActive) {
            clearFailedRequest();
            if (conversations.length() == 0) {
                createConversationRecord("New chat");
            } else {
                JSONObject next = conversations.optJSONObject(conversations.length() - 1);
                activeConversationId = next == null ? null : next.optString("id", null);
                loadActiveConversationMessages();
            }
            chatContainer.removeAllViews();
            restoreConversationHistory();
        }
        saveConversations();
        updateStatus("Conversation deleted");
        showMessage("Chat deleted.");
    }

    // ---------------------------------------------------------------------
    // Status and utility methods
    // ---------------------------------------------------------------------

    private void clearFailedRequest() {
        lastFailedQuestion = null;
        if (retryButton != null) {
            retryButton.setVisibility(View.GONE);
        }
    }

    private void updateStatus(String message) {
        if (isActivityDestroyed || statusText == null) return;

        String safeMessage = message == null ? "" : message;
        statusText.setText(safeMessage);

        String lowerMessage = safeMessage.toLowerCase(Locale.ROOT);
        boolean isBusy = lowerMessage.contains("thinking")
                || lowerMessage.contains("preparing response");
        if (statusProgress != null) {
            statusProgress.setVisibility(isBusy ? View.VISIBLE : View.GONE);
        }

        if (retryButton != null) {
            boolean canRetry = lastFailedQuestion != null
                    && !lastFailedQuestion.trim().isEmpty()
                    && (lowerMessage.contains("failed")
                    || lowerMessage.contains("unable"));
            retryButton.setVisibility(canRetry ? View.VISIBLE : View.GONE);
        }
    }

    private void retryLastMessage() {
        if (isActivityDestroyed || requestInProgress
                || lastFailedQuestion == null || lastFailedQuestion.trim().isEmpty()) {
            return;
        }

        String question = lastFailedQuestion;
        lastFailedQuestion = null;
        if (retryButton != null) retryButton.setVisibility(View.GONE);
        messageInput.setText(question);
        messageInput.setSelection(messageInput.getText().length());
        sendMessage();
    }

    private int dp(float value) {
        return (int) (
                value * getResources().getDisplayMetrics().density + 0.5f
        );
    }

    private void showMessage(String message) {
        if (!isActivityDestroyed) {
            Toast.makeText(
                    this,
                    message,
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    private void hideKeyboard() {
        try {
            InputMethodManager manager =
                    (InputMethodManager) getSystemService(
                            Context.INPUT_METHOD_SERVICE
                    );

            if (manager != null && messageInput != null) {
                manager.hideSoftInputFromWindow(
                        messageInput.getWindowToken(),
                        0
                );
            }
        } catch (Exception ignored) {
            // Keyboard visibility is not critical to app operation.
        }
    }

    // ---------------------------------------------------------------------
    // Text-to-speech initialization and user-controlled playback
    // ---------------------------------------------------------------------

    private void initializeTextToSpeech() {
        textToSpeech = new TextToSpeech(
                this,
                status -> {
                    if (isActivityDestroyed || textToSpeech == null) {
                        return;
                    }

                    if (status != TextToSpeech.SUCCESS) {
                        textToSpeechReady = false;
                        updateStatus("Text-to-speech is unavailable.");
                        return;
                    }

                    int languageResult =
                            textToSpeech.setLanguage(Locale.US);

                    textToSpeechReady =
                            languageResult != TextToSpeech.LANG_MISSING_DATA
                                    && languageResult
                                    != TextToSpeech.LANG_NOT_SUPPORTED;

                    if (textToSpeechReady) {
                        updateStatus("Ready");
                    } else {
                        updateStatus("English speech data is unavailable.");
                    }

                    textToSpeech.setOnUtteranceProgressListener(
                            new UtteranceProgressListener() {
                                @Override
                                public void onStart(String utteranceId) {
                                    // Playback state is reflected by the button.
                                }

                                @Override
                                public void onDone(String utteranceId) {
                                    finishSpeechIfCurrent(utteranceId);
                                }

                                @Override
                                public void onError(String utteranceId) {
                                    failSpeechIfCurrent(utteranceId);
                                }

                                @Override
                                public void onError(
                                        String utteranceId,
                                        int errorCode
                                ) {
                                    failSpeechIfCurrent(utteranceId);
                                }
                            }
                    );
                }
        );
    }

    private void handleReadAloudClick(String message, Button button) {
        if (!textToSpeechReady || textToSpeech == null) {
            showMessage(
                    "Speech is not ready yet. Please try again shortly."
            );
            return;
        }

        if (button == activeSpeechButton) {
            stopCurrentSpeech();
            return;
        }

        startReadingMessage(message, button);
    }

    private void startReadingMessage(String message, Button button) {
        if (textToSpeech == null || !textToSpeechReady) {
            showMessage("Text-to-speech is not available.");
            return;
        }

        stopCurrentSpeech();

        String cleanText = message == null ? "" : message.trim();

        if (cleanText.isEmpty()) {
            return;
        }

        activeSpeechRequestId = UUID.randomUUID().toString();
        activeSpeechButton = button;
        button.setText("■");

        List<String> chunks = splitTextForSpeech(
                cleanText,
                MAX_TTS_CHUNK_LENGTH
        );

        if (chunks.isEmpty()) {
            resetSpeechButton();
            return;
        }

        activeSpeechFinalUtteranceId =
                activeSpeechRequestId + "_part_" + (chunks.size() - 1);

        for (int i = 0; i < chunks.size(); i++) {
            String utteranceId =
                    activeSpeechRequestId + "_part_" + i;

            int queueMode = i == 0
                    ? TextToSpeech.QUEUE_FLUSH
                    : TextToSpeech.QUEUE_ADD;

            int result = textToSpeech.speak(
                    chunks.get(i),
                    queueMode,
                    null,
                    utteranceId
            );

            if (result == TextToSpeech.ERROR) {
                stopCurrentSpeech();
                showMessage("P AI could not start speaking this response.");
                return;
            }
        }
    }

    /**
     * Splits long responses into word-safe pieces so Android TTS does not
     * reject a response that exceeds its per-utterance length limit.
     */
    private List<String> splitTextForSpeech(String text, int maxLength) {
        List<String> chunks = new ArrayList<>();

        if (text == null || text.trim().isEmpty()) {
            return chunks;
        }

        String remaining = text.trim();

        while (remaining.length() > maxLength) {
            int splitAt = remaining.lastIndexOf(' ', maxLength);

            if (splitAt <= 0) {
                splitAt = maxLength;
            }

            // Avoid splitting a UTF-16 surrogate pair.
            if (splitAt > 0
                    && splitAt < remaining.length()
                    && Character.isHighSurrogate(
                            remaining.charAt(splitAt - 1))
                    && Character.isLowSurrogate(
                            remaining.charAt(splitAt))) {
                splitAt--;
            }

            chunks.add(remaining.substring(0, splitAt).trim());
            remaining = remaining.substring(splitAt).trim();
        }

        if (!remaining.isEmpty()) {
            chunks.add(remaining);
        }

        return chunks;
    }

    private void finishSpeechIfCurrent(String utteranceId) {
        runOnUiThread(() -> {
            if (isActivityDestroyed) {
                return;
            }

            if (activeSpeechFinalUtteranceId != null
                    && activeSpeechFinalUtteranceId.equals(utteranceId)) {
                resetSpeechButton();
            }
        });
    }

    /**
     * Stops the complete response when any chunk fails. The request-ID check
     * prevents a delayed callback from an older response from stopping a
     * newer response that the user has started.
     */
    private void failSpeechIfCurrent(String utteranceId) {
        runOnUiThread(() -> {
            if (isActivityDestroyed
                    || activeSpeechRequestId == null
                    || utteranceId == null
                    || !utteranceId.startsWith(activeSpeechRequestId + "_part_")) {
                return;
            }

            if (textToSpeech != null) {
                try {
                    textToSpeech.stop();
                } catch (Exception ignored) {
                    // Reset the active button even if the engine has failed.
                }
            }

            resetSpeechButton();
            showMessage(
                    "P AI stopped speaking because Android speech playback encountered an error."
            );
        });
    }

    private void stopCurrentSpeech() {
        if (textToSpeech != null) {
            try {
                textToSpeech.stop();
            } catch (Exception ignored) {
                // Continue resetting the UI even if stop fails.
            }
        }

        resetSpeechButton();
    }

    private void resetSpeechButton() {
        if (activeSpeechButton != null) {
            activeSpeechButton.setText("◖))");
        }

        activeSpeechButton = null;
        activeSpeechRequestId = null;
        activeSpeechFinalUtteranceId = null;
    }

    // ---------------------------------------------------------------------
    // Microphone permission and manual online speech recognition
    // ---------------------------------------------------------------------

    private boolean hasAudioPermission() {
        return checkSelfPermission(
                Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED;
    }

    private void startManualVoiceRecognition() {
        if (!hasAudioPermission()) {
            requestPermissions(
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    AUDIO_PERMISSION_REQUEST
            );
            updateStatus("Microphone permission is required for voice input.");
            return;
        }

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            showMessage(
                    "Speech recognition is unavailable on this device."
            );
            return;
        }

        Intent intent = new Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH
        );

        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
        );

        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE,
                Locale.US
        );

        intent.putExtra(
                RecognizerIntent.EXTRA_PROMPT,
                "Speak to P AI"
        );

        intent.putExtra(
                RecognizerIntent.EXTRA_MAX_RESULTS,
                1
        );

        try {
            startActivityForResult(intent, SPEECH_REQUEST);
        } catch (Exception e) {
            showMessage("Unable to start voice recognition.");
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults
    ) {
        super.onRequestPermissionsResult(
                requestCode,
                permissions,
                grantResults
        );

        if (requestCode == NICKNAME_CONTACT_PERMISSION_REQUEST) {
            if (checkSelfPermission(Manifest.permission.READ_CONTACTS)
                    == PackageManager.PERMISSION_GRANTED) {
                startContactNicknamePicker();
            } else {
                showMessage("Contacts permission is needed to choose a person for a nickname.");
            }
            return;
        }

        if (requestCode == CONTACT_CALL_PERMISSION_REQUEST) {
            boolean contactsGranted = checkSelfPermission(
                    Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
            boolean callsGranted = checkSelfPermission(
                    Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
            String query = pendingContactCallQuery;
            ContactMatch selectedContact = pendingContactCallMatch;
            pendingContactCallQuery = null;
            pendingContactCallMatch = null;

            if (contactsGranted && callsGranted && selectedContact != null) {
                // Keep the exact contact selected before Android displayed the permission prompt.
                placeDirectCall(selectedContact);
            } else if (contactsGranted && callsGranted && query != null) {
                findAndCallContact(query);
            } else {
                updateStatus("Direct calling needs Contacts and Phone permissions.");
                showMessage("P AI needs permission to read the selected contact and place the call. You can enable both in Android App permissions.");
            }
            return;
        }

        if (requestCode == AUDIO_PERMISSION_REQUEST) {
            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                updateStatus("Microphone permission granted.");
                showMessage("You can now use voice input.");
            } else {
                updateStatus("Microphone permission denied.");
                showMessage(
                        "Microphone permission is needed for voice input."
                );
            }
        }
    }

    @Override
    protected void onActivityResult(
            int requestCode,
            int resultCode,
            Intent data
    ) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == CONTACT_NICKNAME_PICKER_REQUEST) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                saveNicknameForPickedContact(data.getData());
            }
            return;
        }

        if (requestCode == SPEECH_REQUEST
                && resultCode == RESULT_OK
                && data != null) {

            ArrayList<String> results =
                    data.getStringArrayListExtra(
                            RecognizerIntent.EXTRA_RESULTS
                    );

            if (results != null && !results.isEmpty()) {
                String spokenText = results.get(0);

                if (messageInput != null) {
                    messageInput.setText(spokenText);
                    messageInput.setSelection(
                            messageInput.getText().length()
                    );
                }

                sendMessage();
            }
        }
    }


    // ---------------------------------------------------------------------
    // Personal contact nicknames (stored only on this device)
    // ---------------------------------------------------------------------

    private void showContactNicknamesDialog() {
        JSONArray aliases = getSavedContactNicknames();
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<String> keys = new ArrayList<>();
        for (int i = 0; i < aliases.length(); i++) {
            JSONObject item = aliases.optJSONObject(i);
            if (item == null) continue;
            String alias = item.optString("alias", "");
            String name = item.optString("displayName", "Unknown contact");
            if (alias.isEmpty()) continue;
            labels.add(alias + "  →  " + name);
            keys.add(alias);
        }

        ArrayList<String> options = new ArrayList<>();
        options.add("＋  Add a nickname");
        options.addAll(labels);
        if (options.size() == 1) options.add("No saved nicknames yet");

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("PERSONAL CONTACT NICKNAMES")
                .setItems(options.toArray(new String[0]), (d, which) -> {
                    if (which == 0) {
                        startContactNicknamePicker();
                    } else if (which - 1 < keys.size()) {
                        confirmRemoveContactNickname(keys.get(which - 1));
                    }
                })
                .setNegativeButton("CLOSE", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, lightTheme);
    }

    private JSONArray getSavedContactNicknames() {
        String raw = getSharedPreferences(CONTACT_NICKNAMES_PREFS, MODE_PRIVATE)
                .getString(CONTACT_NICKNAMES_KEY, "[]");
        try {
            return new JSONArray(raw);
        } catch (JSONException exception) {
            android.util.Log.e("PAI_CONTACTS", "Saved nickname data was invalid.", exception);
            return new JSONArray();
        }
    }

    // ---------------------------------------------------------------------
    // Preferred contacts (stored only on this device)
    // ---------------------------------------------------------------------

    private JSONArray getSavedPreferredContacts() {
        String raw = getSharedPreferences(CONTACT_PREFERENCES_PREFS, MODE_PRIVATE)
                .getString(CONTACT_PREFERENCES_KEY, "[]");
        try {
            return new JSONArray(raw);
        } catch (JSONException exception) {
            android.util.Log.e("PAI_CONTACTS", "Saved preferred-contact data was invalid.", exception);
            return new JSONArray();
        }
    }

    private JSONObject findSavedPreferredContact(String requestedName) {
        String key = normalizeContactNicknameKey(requestedName);
        if (key.isEmpty()) return null;
        JSONArray preferred = getSavedPreferredContacts();
        for (int i = 0; i < preferred.length(); i++) {
            JSONObject item = preferred.optJSONObject(i);
            if (item != null && key.equals(item.optString("queryKey", ""))) return item;
        }
        return null;
    }

    private void savePreferredContact(String requestedName, ContactMatch contact) {
        if (contact == null || contact.contactId <= 0 || contact.phoneNumber.trim().isEmpty()) return;
        String key = normalizeContactNicknameKey(requestedName);
        if (key.isEmpty()) return;
        JSONArray existing = getSavedPreferredContacts();
        JSONArray updated = new JSONArray();
        try {
            for (int i = 0; i < existing.length(); i++) {
                JSONObject item = existing.optJSONObject(i);
                if (item != null && !key.equals(item.optString("queryKey", ""))) {
                    updated.put(item);
                }
            }
            JSONObject record = new JSONObject();
            record.put("queryKey", key);
            record.put("queryLabel", requestedName.trim());
            record.put("contactId", contact.contactId);
            record.put("displayName", contact.displayName);
            record.put("phoneNumber", contact.phoneNumber);
            record.put("savedAt", System.currentTimeMillis());
            updated.put(record);
            getSharedPreferences(CONTACT_PREFERENCES_PREFS, MODE_PRIVATE)
                    .edit().putString(CONTACT_PREFERENCES_KEY, updated.toString()).apply();
        } catch (JSONException exception) {
            android.util.Log.e("PAI_CONTACTS", "Could not save preferred contact.", exception);
            showMessage("P AI could not remember that preference. The call can still continue.");
        }
    }

    private void confirmRememberPreferredContact(String requestedName, ContactMatch contact) {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("REMEMBER THIS CONTACT?")
                .setMessage("Use " + contact.displayName + " (number ending "
                        + contact.getPhoneNumberSuffix()
                        + ") whenever you ask P AI to call " + requestedName
                        + "? This preference stays on this phone.")
                .setPositiveButton("REMEMBER & CALL", (d, which) -> {
                    savePreferredContact(requestedName, contact);
                    addChatMessage("P AI", "I'll remember " + contact.displayName
                            + " as your preferred match for " + requestedName
                            + " on this phone.");
                    placeDirectCall(contact);
                })
                .setNegativeButton("CALL ONCE", (d, which) -> placeDirectCall(contact))
                .setNeutralButton("CANCEL", (d, which) -> {
                    updateStatus("Call cancelled.");
                    addChatMessage("P AI", "Okay, I cancelled the call.");
                })
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, lightTheme);
    }

    private void showPreferredContactsDialog() {
        JSONArray preferred = getSavedPreferredContacts();
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<String> keys = new ArrayList<>();
        for (int i = 0; i < preferred.length(); i++) {
            JSONObject item = preferred.optJSONObject(i);
            if (item == null) continue;
            String query = item.optString("queryLabel", item.optString("queryKey", ""));
            String name = item.optString("displayName", "Unknown contact");
            if (query.isEmpty()) continue;
            labels.add(query + "  →  " + name);
            keys.add(item.optString("queryKey", ""));
        }

        if (labels.isEmpty()) {
            AlertDialog empty = new AlertDialog.Builder(this)
                    .setTitle("PREFERRED CONTACTS")
                    .setMessage("No preferred contacts saved yet. When a name matches more than one contact, choose the correct person and select REMEMBER & CALL.")
                    .setPositiveButton("OK", null)
                    .create();
            empty.show();
            PAITheme.styleDialog(empty, lightTheme);
            return;
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("PREFERRED CONTACTS")
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    if (which >= 0 && which < keys.size()) {
                        confirmRemovePreferredContact(keys.get(which), labels.get(which));
                    }
                })
                .setNegativeButton("CLOSE", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, lightTheme);
    }

    private void confirmRemovePreferredContact(String queryKey, String label) {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("REMOVE PREFERENCE")
                .setMessage("Remove this saved calling preference?\n\n" + label
                        + "\n\nYour phone contact will not be changed.")
                .setPositiveButton("REMOVE", (d, which) -> {
                    JSONArray existing = getSavedPreferredContacts();
                    JSONArray updated = new JSONArray();
                    for (int i = 0; i < existing.length(); i++) {
                        JSONObject item = existing.optJSONObject(i);
                        if (item != null && !queryKey.equals(item.optString("queryKey", ""))) {
                            updated.put(item);
                        }
                    }
                    getSharedPreferences(CONTACT_PREFERENCES_PREFS, MODE_PRIVATE)
                            .edit().putString(CONTACT_PREFERENCES_KEY, updated.toString()).apply();
                    showMessage("Preferred contact removed. P AI will ask you again if the name is ambiguous.");
                })
                .setNegativeButton("CANCEL", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, lightTheme);
    }

    // ---------------------------------------------------------------------
    // Frequent contact intelligence (local, initiated-call events only)
    // ---------------------------------------------------------------------

    private JSONArray getContactUsageRecords() {
        String raw = getSharedPreferences(CONTACT_USAGE_PREFS, MODE_PRIVATE)
                .getString(CONTACT_USAGE_KEY, "[]");
        try {
            return new JSONArray(raw);
        } catch (JSONException exception) {
            android.util.Log.e("PAI_CALLS", "Saved contact usage data was invalid.", exception);
            return new JSONArray();
        }
    }

    private void recordCallInitiated(ContactMatch contact) {
        if (contact == null || contact.contactId <= 0 || contact.phoneNumber.trim().isEmpty()) return;
        String digits = contact.phoneNumber.replaceAll("\\D", "");
        if (digits.isEmpty()) return;
        String recordKey = contact.contactId + ":" + digits;
        JSONArray existing = getContactUsageRecords();
        JSONArray updated = new JSONArray();
        boolean found = false;
        long now = System.currentTimeMillis();
        try {
            for (int i = 0; i < existing.length(); i++) {
                JSONObject item = existing.optJSONObject(i);
                if (item == null) continue;
                if (recordKey.equals(item.optString("recordKey", ""))) {
                    JSONObject refreshed = new JSONObject(item.toString());
                    refreshed.put("count", Math.max(0, item.optInt("count", 0)) + 1);
                    refreshed.put("lastInitiated", now);
                    refreshed.put("displayName", contact.displayName);
                    updated.put(refreshed);
                    found = true;
                } else {
                    updated.put(item);
                }
            }
            if (!found) {
                JSONObject item = new JSONObject();
                item.put("recordKey", recordKey);
                item.put("contactId", contact.contactId);
                item.put("displayName", contact.displayName);
                item.put("phoneNumber", contact.phoneNumber);
                item.put("count", 1);
                item.put("firstInitiated", now);
                item.put("lastInitiated", now);
                updated.put(item);
            }
            getSharedPreferences(CONTACT_USAGE_PREFS, MODE_PRIVATE)
                    .edit().putString(CONTACT_USAGE_KEY, updated.toString()).apply();
        } catch (JSONException exception) {
            android.util.Log.e("PAI_CALLS", "Could not update local contact usage.", exception);
        }
    }

    private void showFrequentContactsDialog() {
        JSONArray records = getContactUsageRecords();
        ArrayList<JSONObject> ranked = new ArrayList<>();
        for (int i = 0; i < records.length(); i++) {
            JSONObject item = records.optJSONObject(i);
            if (item != null && item.optInt("count", 0) > 0) ranked.add(item);
        }
        Collections.sort(ranked, (left, right) ->
                Integer.compare(right.optInt("count", 0), left.optInt("count", 0)));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(8));
        TextView explanation = new TextView(this);
        explanation.setText("Ranked by calls P AI successfully started from this app. This does not measure completed conversations or calls made outside P AI. Data stays on this phone.");
        explanation.setTextColor(secondaryTextColor);
        explanation.setTextSize(13);
        explanation.setPadding(0, 0, 0, dp(12));
        content.addView(explanation);

        if (ranked.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No calling activity recorded yet. When P AI successfully opens a direct call, that contact will appear here.");
            empty.setTextColor(primaryTextColor);
            empty.setTextSize(14);
            content.addView(empty);
        } else {
            int limit = Math.min(20, ranked.size());
            for (int i = 0; i < limit; i++) {
                JSONObject item = ranked.get(i);
                TextView row = new TextView(this);
                row.setText((i + 1) + ". " + item.optString("displayName", "Unknown contact")
                        + "\\n" + item.optInt("count", 0) + " call"
                        + (item.optInt("count", 0) == 1 ? "" : "s") + " initiated");
                row.setTextColor(primaryTextColor);
                row.setTextSize(15);
                row.setPadding(dp(8), dp(10), dp(8), dp(10));
                content.addView(row);
                View divider = new View(this);
                divider.setBackgroundColor(lightTheme ? Color.rgb(220, 228, 238) : Color.rgb(43, 66, 91));
                content.addView(divider, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
            }
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("FREQUENT CONTACTS")
                .setView(content)
                .setPositiveButton("CLOSE", null)
                .setNeutralButton("CLEAR HISTORY", null)
                .create();
        dialog.setOnShowListener(ignored -> {
            PAITheme.styleDialog(dialog, lightTheme);
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                AlertDialog confirm = new AlertDialog.Builder(this)
                        .setTitle("CLEAR CALLING HISTORY?")
                        .setMessage("This clears only P AI's local contact-usage counts. It will not delete contacts, phone call logs, nicknames, or preferred contacts.")
                        .setPositiveButton("CLEAR", (d, which) -> {
                            getSharedPreferences(CONTACT_USAGE_PREFS, MODE_PRIVATE)
                                    .edit().remove(CONTACT_USAGE_KEY).apply();
                            dialog.dismiss();
                            showMessage("P AI's local frequent-contact history has been cleared.");
                        })
                        .setNegativeButton("CANCEL", null)
                        .create();
                confirm.show();
                PAITheme.styleDialog(confirm, lightTheme);
            });
        });
        dialog.show();
        PAITheme.styleDialog(dialog, lightTheme);
    }

    private void startContactNicknamePicker() {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS},
                    NICKNAME_CONTACT_PERMISSION_REQUEST);
            return;
        }
        try {
            Intent picker = new Intent(Intent.ACTION_PICK,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
            startActivityForResult(picker, CONTACT_NICKNAME_PICKER_REQUEST);
        } catch (Exception exception) {
            showMessage("Android could not open the phone contact picker.");
        }
    }

    private void saveNicknameForPickedContact(Uri contactUri) {
        if (contactUri == null) return;
        String[] projection = {
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
        };
        try (android.database.Cursor cursor = getContentResolver().query(
                contactUri, projection, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) {
                showMessage("P AI could not read the selected phone contact.");
                return;
            }
            int idIndex = cursor.getColumnIndex(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID);
            int nameIndex = cursor.getColumnIndex(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
            int numberIndex = cursor.getColumnIndex(
                    ContactsContract.CommonDataKinds.Phone.NUMBER);
            if (idIndex < 0 || nameIndex < 0 || numberIndex < 0) {
                showMessage("Android did not provide the selected contact's phone details.");
                return;
            }
            long contactId = cursor.getLong(idIndex);
            String displayName = cursor.getString(nameIndex);
            String phoneNumber = cursor.getString(numberIndex);
            if (contactId <= 0 || phoneNumber == null || phoneNumber.trim().isEmpty()) {
                showMessage("Choose a contact that has a saved phone number.");
                return;
            }
            promptForContactNickname(contactId, displayName, phoneNumber);
        } catch (SecurityException exception) {
            showMessage("P AI needs Contacts permission to save this nickname.");
        } catch (Exception exception) {
            android.util.Log.e("PAI_CONTACTS", "Could not read selected contact.", exception);
            showMessage("P AI could not read that contact. Please try again.");
        }
    }

    private void promptForContactNickname(long contactId, String displayName, String phoneNumber) {
        EditText aliasInput = new EditText(this);
        aliasInput.setSingleLine(true);
        aliasInput.setHint("For example: Big Bro");
        aliasInput.setTextSize(16);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(8), dp(18), dp(4));
        TextView selected = new TextView(this);
        selected.setText("Selected contact: " + displayName + "\n" + phoneNumber);
        selected.setTextColor(secondaryTextColor);
        content.addView(selected);
        content.addView(aliasInput);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("SAVE A PERSONAL NICKNAME")
                .setMessage("P AI will remember this nickname only on this phone.")
                .setView(content)
                .setPositiveButton("SAVE", null)
                .setNegativeButton("CANCEL", null)
                .create();
        dialog.setOnShowListener(d -> {
            PAITheme.styleDialog(dialog, lightTheme);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String alias = aliasInput.getText().toString().trim();
                if (alias.length() < 2 || alias.length() > 40
                        || alias.matches("(?i)^(call|dial|please|p ai)$")) {
                    aliasInput.setError("Enter a nickname between 2 and 40 characters.");
                    return;
                }
                String key = normalizeContactNicknameKey(alias);
                if (key.isEmpty()) {
                    aliasInput.setError("Enter a nickname containing letters or numbers.");
                    return;
                }
                JSONArray existing = getSavedContactNicknames();
                JSONArray updated = new JSONArray();
                boolean duplicate = false;
                try {
                    for (int i = 0; i < existing.length(); i++) {
                        JSONObject item = existing.optJSONObject(i);
                        if (item == null) continue;
                        String existingKey = normalizeContactNicknameKey(
                                item.optString("alias", item.optString("aliasKey", "")));
                        if (key.equals(existingKey)) {
                            duplicate = true;
                            break;
                        }
                        updated.put(item);
                    }
                    if (duplicate) {
                        aliasInput.setError("That nickname already exists. Remove it first to reuse it.");
                        return;
                    }
                    JSONObject record = new JSONObject();
                    record.put("alias", alias);
                    record.put("aliasKey", key);
                    record.put("contactId", contactId);
                    record.put("displayName", displayName == null ? "Unknown contact" : displayName);
                    record.put("phoneNumber", phoneNumber);
                    record.put("savedAt", System.currentTimeMillis());
                    updated.put(record);
                    getSharedPreferences(CONTACT_NICKNAMES_PREFS, MODE_PRIVATE)
                            .edit().putString(CONTACT_NICKNAMES_KEY, updated.toString()).apply();
                    dialog.dismiss();
                    addChatMessage("P AI", "Saved the nickname " + alias
                            + " for " + (displayName == null ? "this contact" : displayName)
                            + ". You can now say: Call " + alias + ".");
                    updateStatus("Contact nickname saved on this device.");
                } catch (JSONException exception) {
                    showMessage("P AI could not save that nickname. Please try again.");
                }
            });
        });
        dialog.show();
        PAITheme.styleDialog(dialog, lightTheme);
    }

    private void confirmRemoveContactNickname(String alias) {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("REMOVE NICKNAME")
                .setMessage("Remove the saved nickname \"" + alias
                        + "\"? The phone contact itself will not be deleted.")
                .setPositiveButton("REMOVE", (d, which) -> {
                    JSONArray existing = getSavedContactNicknames();
                    JSONArray updated = new JSONArray();
                    for (int i = 0; i < existing.length(); i++) {
                        JSONObject item = existing.optJSONObject(i);
                        if (item != null && !alias.equalsIgnoreCase(
                                item.optString("alias", ""))) updated.put(item);
                    }
                    getSharedPreferences(CONTACT_NICKNAMES_PREFS, MODE_PRIVATE)
                            .edit().putString(CONTACT_NICKNAMES_KEY, updated.toString()).apply();
                    showMessage("Nickname removed. Your phone contact is unchanged.");
                })
                .setNegativeButton("CANCEL", null)
                .create();
        dialog.show();
        PAITheme.styleDialog(dialog, lightTheme);
    }

    /**
     * Normalises a nickname and the spoken version of it to the same local key.
     * Leading "my" or "the" is optional, punctuation is ignored, and spacing
     * is made consistent. This never sends contact data to the online backend.
     */
    private String normalizeContactNicknameKey(String value) {
        if (value == null) return "";
        String key = value.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .trim()
                .replaceAll("\\s+", " ");
        key = key.replaceFirst("^(my|the)\\s+", "").trim();
        return key;
    }

    private JSONObject findSavedNickname(String requestedAlias) {
        String key = normalizeContactNicknameKey(requestedAlias);
        if (key.isEmpty()) return null;
        JSONArray aliases = getSavedContactNicknames();
        for (int i = 0; i < aliases.length(); i++) {
            JSONObject item = aliases.optJSONObject(i);
            if (item == null) continue;
            String savedKey = normalizeContactNicknameKey(
                    item.optString("alias", item.optString("aliasKey", "")));
            if (key.equals(savedKey)) return item;
        }
        return null;
    }

    private ContactMatch findVerifiedNicknameContact(JSONObject record) {
        if (record == null) return null;
        long contactId = record.optLong("contactId", -1L);
        String savedNumber = record.optString("phoneNumber", "");
        String savedDigits = savedNumber.replaceAll("\\D", "");
        if (contactId <= 0 || savedDigits.isEmpty()) return null;

        String[] projection = {
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
        };
        String selection = ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?";
        try (android.database.Cursor cursor = getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection, selection, new String[]{String.valueOf(contactId)}, null)) {
            if (cursor == null) return null;
            while (cursor.moveToNext()) {
                int nameIndex = cursor.getColumnIndex(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
                int numberIndex = cursor.getColumnIndex(
                        ContactsContract.CommonDataKinds.Phone.NUMBER);
                if (nameIndex < 0 || numberIndex < 0) continue;
                String currentNumber = cursor.getString(numberIndex);
                if (currentNumber != null
                        && savedDigits.equals(currentNumber.replaceAll("\\D", ""))) {
                    return new ContactMatch(contactId, cursor.getString(nameIndex), currentNumber);
                }
            }
        } catch (Exception exception) {
            android.util.Log.e("PAI_CONTACTS", "Could not verify saved nickname contact.", exception);
        }
        return null;
    }

    // ---------------------------------------------------------------------
    // Smart Contacts and direct calling
    // ---------------------------------------------------------------------

    /**
     * Recognises explicit local call commands. These are handled on-device
     * and are never sent to the P AI online chat endpoint.
     */
    private String extractCallContactName(String command) {
        if (command == null) return null;
        String value = command.trim()
                .replaceFirst("(?i)^p\\s*ai[\\s,]+", "")
                .replaceFirst("(?i)^please\\s+", "")
                .replaceFirst("(?i)^(can|could|would) you\\s+", "");

        // Support direct commands and natural phrases such as "give John a call".
        if (value.matches("(?i)^(call|dial|phone|ring)\\s*$")) return null;
        if (value.matches("(?i)^(call|dial|phone|ring)\\s+.+$")) {
            value = value.replaceFirst("(?i)^(call|dial|phone|ring)\\s+", "").trim();
        } else if (value.matches("(?i)^(give|make)\\s+.+\\s+(a call|a ring)$")) {
            value = value.replaceFirst("(?i)^(give|make)\\s+", "")
                    .replaceFirst("(?i)\\s+(a call|a ring)$", "").trim();
        } else if (value.matches("(?i)^i want you to (call|phone|ring)\\s+.+$")) {
            value = value.replaceFirst("(?i)^i want you to (call|phone|ring)\\s+", "").trim();
        } else {
            return null;
        }

        value = value.replaceFirst("(?i)^(my|the)\\s+", "");
        value = value.replaceFirst("(?i)\\s+(now|please)$", "").trim();
        value = value.replaceAll("[.!?,]+$", "").trim();
        return value.isEmpty() ? null : value;
    }

    private void beginDirectContactCall(String contactName) {
        boolean contactsGranted = checkSelfPermission(
                Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
        boolean callsGranted = checkSelfPermission(
                Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;

        if (!contactsGranted || !callsGranted) {
            pendingContactCallQuery = contactName;
            pendingContactCallMatch = null;
            ArrayList<String> permissions = new ArrayList<>();
            if (!contactsGranted) permissions.add(Manifest.permission.READ_CONTACTS);
            if (!callsGranted) permissions.add(Manifest.permission.CALL_PHONE);
            requestPermissions(permissions.toArray(new String[0]),
                    CONTACT_CALL_PERMISSION_REQUEST);
            updateStatus("Waiting for contact and calling permissions.");
            return;
        }

        findAndCallContact(contactName);
    }

    private void findAndCallContact(String contactName) {
        updateStatus("Searching contacts on this phone (offline)...");
        new Thread(() -> {
            JSONObject nicknameRecord = findSavedNickname(contactName);
            ContactMatch verifiedNickname = nicknameRecord == null
                    ? null : findVerifiedNicknameContact(nicknameRecord);
            JSONObject preferredRecord = nicknameRecord == null
                    ? findSavedPreferredContact(contactName) : null;
            ContactMatch verifiedPreferred = preferredRecord == null
                    ? null : findVerifiedNicknameContact(preferredRecord);
            ArrayList<ContactMatch> matches = nicknameRecord != null || verifiedPreferred != null
                    ? new ArrayList<>() : queryPhoneContacts(contactName);
            if (verifiedNickname != null) matches.add(verifiedNickname);
            if (verifiedPreferred != null) matches.add(verifiedPreferred);
            runOnUiThread(() -> {
                if (isActivityDestroyed || isFinishing()) return;

                if (matches.isEmpty()) {
                    updateStatus("No verified contact match was found.");
                    if (nicknameRecord != null) {
                        addChatMessage("P AI", "I found your saved nickname for "
                                + contactName + ", but its original phone number could not be verified. "
                                + "I did not place a call. Remove and save the nickname again.");
                    } else {
                        addChatMessage("P AI", "I couldn't find a saved phone contact matching "
                                + contactName + ". Check the contact name or save it in your phone first.");
                    }
                    return;
                }

                if (matches.size() == 1) {
                    placeDirectCall(matches.get(0));
                    return;
                }

                String[] labels = new String[matches.size()];
                for (int i = 0; i < matches.size(); i++) {
                    labels[i] = matches.get(i).getChooserLabel();
                }

                AlertDialog chooser = new AlertDialog.Builder(this)
                        .setTitle("Which contact should I call?")
                        .setItems(labels, (dialog, which) -> {
                            if (which >= 0 && which < matches.size()) {
                                confirmRememberPreferredContact(contactName, matches.get(which));
                            }
                        })
                        .setNegativeButton("Cancel", (dialog, which) -> {
                            updateStatus("Call cancelled.");
                            addChatMessage("P AI", "Okay, I cancelled the call.");
                        })
                        .create();
                chooser.show();
                PAITheme.styleDialog(chooser, false);
                updateStatus("More than one contact matched. Choose the correct person.");
            });
        }, "PAI-Contact-Search").start();
    }

    private ArrayList<ContactMatch> queryPhoneContacts(String requestedName) {
        ArrayList<ContactMatch> matches = new ArrayList<>();
        java.util.LinkedHashMap<String, ContactMatch> unique =
                new java.util.LinkedHashMap<>();
        ArrayList<String> searchTerms = new ArrayList<>();
        String normalized = requestedName.trim();
        searchTerms.add(normalized);

        String lower = normalized.toLowerCase(Locale.ROOT);
        if ("big bro".equals(lower) || "big brother".equals(lower)) {
            searchTerms.add("big bro".equals(lower) ? "big brother" : "big bro");
        }

        String[] projection = {
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
        };

        for (String term : searchTerms) {
            Uri filterUri = Uri.withAppendedPath(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI,
                    Uri.encode(term));
            try (android.database.Cursor cursor = getContentResolver().query(
                    filterUri, projection, null, null,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC")) {
                if (cursor == null) continue;
                int idIndex = cursor.getColumnIndex(
                        ContactsContract.CommonDataKinds.Phone.CONTACT_ID);
                int nameIndex = cursor.getColumnIndex(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
                int numberIndex = cursor.getColumnIndex(
                        ContactsContract.CommonDataKinds.Phone.NUMBER);

                while (cursor.moveToNext()) {
                    if (idIndex < 0 || nameIndex < 0 || numberIndex < 0) continue;
                    long id = cursor.getLong(idIndex);
                    String name = cursor.getString(nameIndex);
                    String number = cursor.getString(numberIndex);
                    if (number == null || number.trim().isEmpty()) continue;

                    String key = id + "|" + number.replaceAll("\\s+", "");
                    if (!unique.containsKey(key)) {
                        unique.put(key, new ContactMatch(id, name, number));
                    }
                }
            } catch (SecurityException exception) {
                android.util.Log.e("PAI_CONTACTS",
                        "Contacts permission was not available during lookup.", exception);
                break;
            } catch (Exception exception) {
                android.util.Log.e("PAI_CONTACTS",
                        "Contact lookup failed for a search term.", exception);
            }
        }

        matches.addAll(unique.values());

        // Prefer an exact full-name match over broad partial contact-filter results.
        String requestedKey = normalizeContactNicknameKey(requestedName);
        ArrayList<ContactMatch> exactMatches = new ArrayList<>();
        if (!requestedKey.isEmpty()) {
            for (ContactMatch match : matches) {
                if (requestedKey.equals(normalizeContactNicknameKey(match.displayName))) {
                    exactMatches.add(match);
                }
            }
        }
        return exactMatches.isEmpty() ? matches : exactMatches;
    }

    private void placeDirectCall(ContactMatch contact) {
        if (contact == null || contact.phoneNumber.trim().isEmpty()) {
            showMessage("This contact does not have a usable phone number.");
            return;
        }

        if (checkSelfPermission(Manifest.permission.CALL_PHONE)
                != PackageManager.PERMISSION_GRANTED) {
            // Preserve the selected contact identity and number; never repeat a name-only search.
            pendingContactCallQuery = null;
            pendingContactCallMatch = contact;
            requestPermissions(new String[]{Manifest.permission.CALL_PHONE},
                    CONTACT_CALL_PERMISSION_REQUEST);
            return;
        }

        try {
            // Contact matching is local. ACTION_CALL uses Android telephony/SIM service; it does not call the P AI internet API.
            Intent callIntent = new Intent(Intent.ACTION_CALL);
            callIntent.setData(Uri.fromParts("tel", contact.phoneNumber, null));
            if (callIntent.resolveActivity(getPackageManager()) == null) {
                showMessage("No phone app is available to place this call.");
                return;
            }

            updateStatus("Calling " + contact.displayName + "...");
            addChatMessage("P AI", "Calling " + contact.displayName + " now.");
            startActivity(callIntent);
            // Count only after Android accepts the ACTION_CALL launch. This is not proof
            // that the recipient answered or that a conversation was completed.
            recordCallInitiated(contact);
        } catch (SecurityException exception) {
            updateStatus("Phone permission was denied.");
            showMessage("Android did not grant P AI permission to place the call.");
            android.util.Log.e("PAI_CALL", "Direct call permission was denied.", exception);
        } catch (Exception exception) {
            updateStatus("Unable to start the phone call.");
            showMessage("P AI could not start this call. Check your phone app and permissions.");
            android.util.Log.e("PAI_CALL", "Direct call could not be started.", exception);
        }
    }

    // ---------------------------------------------------------------------
    // AI chat request handling
    // ---------------------------------------------------------------------

    /**
     * Builds the recent context for the backend from the currently active chat.
     * The current question is already sent separately as the final user turn,
     * so it is excluded here to prevent duplicate prompts.
     */
    private JSONArray buildContextHistory(String currentQuestion) {
        JSONArray result = new JSONArray();
        if (conversationHistory == null || conversationHistory.length() == 0) {
            return result;
        }

        ArrayList<JSONObject> eligibleMessages = new ArrayList<>();
        boolean skippedCurrentQuestion = false;
        int totalCharacters = 0;

        // Select recent complete messages. Never cut a message in half.
        for (int i = conversationHistory.length() - 1; i >= 0; i--) {
            JSONObject saved = conversationHistory.optJSONObject(i);
            if (saved == null) continue;

            String sender = saved.optString("sender", "").trim();
            String content = saved.optString("message", "").trim();
            if (content.isEmpty()) continue;

            String role;
            if ("You".equalsIgnoreCase(sender)) {
                role = "user";
            } else if ("P AI".equalsIgnoreCase(sender)) {
                role = "assistant";
            } else {
                // Keep local system notices and device actions private.
                continue;
            }

            if (!skippedCurrentQuestion
                    && "user".equals(role)
                    && content.equals(currentQuestion == null ? "" : currentQuestion.trim())) {
                skippedCurrentQuestion = true;
                continue;
            }

            // Oversized messages are excluded rather than sent as fragments.
            if (content.length() > MAX_CONTEXT_ITEM_LENGTH) {
                continue;
            }

            // Stop at the first older message that cannot fit. This preserves
            // the newest context as complete user/assistant exchanges.
            if (totalCharacters + content.length() > MAX_CONTEXT_TOTAL_LENGTH) {
                break;
            }

            try {
                JSONObject contextItem = new JSONObject();
                contextItem.put("role", role);
                contextItem.put("content", content);
                eligibleMessages.add(contextItem);
                totalCharacters += content.length();
            } catch (JSONException ignored) {
                // Skip malformed saved content without interrupting chat.
            }

            if (eligibleMessages.size() >= MAX_CONTEXT_HISTORY_MESSAGES) {
                break;
            }
        }

        // Restore chronological order before checking turn boundaries.
        for (int i = eligibleMessages.size() - 1; i >= 0; i--) {
            result.put(eligibleMessages.get(i));
        }

        // If limits removed the question for the oldest retained answer,
        // drop that orphaned answer instead of confusing the model.
        if (result.length() > 0
                && "assistant".equals(
                        result.optJSONObject(0).optString("role", ""))) {
            JSONArray completeTurns = new JSONArray();
            for (int i = 1; i < result.length(); i++) {
                completeTurns.put(result.optJSONObject(i));
            }
            return completeTurns;
        }

        return result;
    }

    private void sendMessage() {
        if (isActivityDestroyed) {
            return;
        }

        if (requestInProgress) {
            showMessage("P AI is still preparing the previous response.");
            return;
        }

        String question = messageInput.getText()
                .toString()
                .trim();

        if (question.isEmpty()) {
            messageInput.setError("Enter a message first.");
            return;
        }

        hideKeyboard();

        // Handle local direct-call commands before any message reaches the AI backend.
        // Contact names and phone numbers remain on this device.
        String contactQuery = extractCallContactName(question);
        if (contactQuery != null) {
            messageInput.setText("");
            addChatMessage("You", question);
            beginDirectContactCall(contactQuery);
            return;
        }

        // Handle supported local app-launch commands without using data.
        if (question.toLowerCase(Locale.ROOT).startsWith("open ")) {
            messageInput.setText("");
            addChatMessage("You", question);
            openInstalledApplication(question.substring(5).trim());
            return;
        }

        messageInput.setText("");
        addChatMessage("You", question);

        lastFailedQuestion = null;
        if (retryButton != null) retryButton.setVisibility(View.GONE);
        requestInProgress = true;
        sendButton.setEnabled(false);
        sendButton.setText("…");
        updateStatus("P AI is thinking...");
        updateComposerButtons();

        // Capture history on the UI thread so the request receives a stable
        // snapshot while the background network operation is running.
        JSONArray contextHistory = buildContextHistory(question);
        String contextHistoryJson = contextHistory.toString();

        try {
            aiExecutor.execute(
                    () -> performAIRequest(question, contextHistoryJson)
            );
        } catch (Exception e) {
            requestInProgress = false;
            lastFailedQuestion = question;
            restoreSendButton();

            addChatMessage(
                    "System",
                    "P AI could not start the request. You can tap RETRY above to try again."
            );

            updateStatus("Unable to start AI request.");
        }
    }

    private void performAIRequest(
            String question,
            String contextHistoryJson
    ) {
        HttpURLConnection connection = null;

        try {
            String accessToken = AuthSessionManager.getInstance(this)
                    .getValidAccessTokenForRequest();

            URL url = new URL(API_URL);
            connection = (HttpURLConnection) url.openConnection();

            connection.setRequestMethod("POST");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setDoOutput(true);
            connection.setUseCaches(false);

            connection.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=UTF-8"
            );

            connection.setRequestProperty(
                    "Accept",
                    "application/json"
            );

            // The backend verifies this Supabase JWT before processing chat.
            connection.setRequestProperty(
                    "Authorization",
                    "Bearer " + accessToken
            );

            JSONObject requestBody = new JSONObject();
            requestBody.put("message", question);
            requestBody.put(
                    "history",
                    new JSONArray(contextHistoryJson)
            );

            byte[] requestBytes = requestBody.toString().getBytes(
                    StandardCharsets.UTF_8
            );

            connection.setFixedLengthStreamingMode(requestBytes.length);

            try (OutputStream outputStream = connection.getOutputStream()) {
                outputStream.write(requestBytes);
                outputStream.flush();
            }

            int responseCode = connection.getResponseCode();

            InputStream responseStream =
                    responseCode >= 200 && responseCode < 300
                            ? connection.getInputStream()
                            : connection.getErrorStream();

            if (responseStream == null) {
                throw new Exception(
                        "The server did not return a response. Please try again."
                );
            }

            String responseText = readResponse(responseStream);

            JSONObject responseJson = new JSONObject(responseText);

            if (responseCode < 200 || responseCode >= 300) {
                String serverError = responseJson.optString(
                        "error",
                        "The AI service could not process your request."
                );

                throw new Exception(
                        "Server error (" + responseCode + "): " + serverError
                );
            }

            boolean success = responseJson.optBoolean("success", false);
            String reply = responseJson.optString("reply", "").trim();

            if (!success || reply.isEmpty()) {
                String serverError = responseJson.optString(
                        "error",
                        "The AI returned an empty or invalid response."
                );

                throw new Exception(serverError);
            }

            runOnUiThread(() -> {
                if (isActivityDestroyed) {
                    return;
                }

                addChatMessage("P AI", reply);
                lastFailedQuestion = null;
                updateStatus("Ready");
                requestInProgress = false;
                restoreSendButton();

                // Deliberately do not speak automatically.
                // The user must tap the speaker button on this response.
            });

        } catch (Exception e) {
            String errorMessage = e.getMessage();

            if (errorMessage == null || errorMessage.trim().isEmpty()) {
                errorMessage =
                        "An unexpected connection error occurred.";
            }

            final String displayError = getFriendlyAIErrorMessage(e);

            runOnUiThread(() -> {
                if (isActivityDestroyed) {
                    return;
                }

                lastFailedQuestion = question;
                addChatMessage(
                        "System",
                        "I couldn't get a response: " + displayError
                                + "\nTap RETRY above to send this message again."
                );

                updateStatus("Connection failed");
                requestInProgress = false;
                restoreSendButton();
            });

        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /** Converts technical request failures into clear, actionable chat messages. */
    private String getFriendlyAIErrorMessage(Exception exception) {
        if (exception instanceof java.net.UnknownHostException) {
            return "P AI could not reach the internet. Check your connection and try again.";
        }
        if (exception instanceof java.net.SocketTimeoutException) {
            return "The AI service took too long to respond. Please try again.";
        }
        if (exception instanceof java.net.ConnectException) {
            return "P AI could not connect to the AI service. Please try again shortly.";
        }
        if (exception instanceof javax.net.ssl.SSLException) {
            return "A secure connection could not be established. Check your connection and try again.";
        }

        String message = exception == null ? "" : exception.getMessage();
        if (message != null && message.startsWith("Server error (")) {
            int start = "Server error (".length();
            int end = message.indexOf(')', start);
            if (end > start) {
                try {
                    int statusCode = Integer.parseInt(message.substring(start, end));
                    if (statusCode == 401) return "Your P AI session may have expired. Please sign in again.";
                    if (statusCode == 403) return "P AI could not authorize this request. Please sign in again.";
                    if (statusCode == 429) return "P AI is receiving too many requests. Please wait a moment and retry.";
                    if (statusCode >= 500) return "The AI service is temporarily unavailable. Please try again shortly.";
                } catch (NumberFormatException ignored) {
                    // Use the safe generic message below.
                }
            }
        }
        return "P AI couldn't complete your request. Please try again.";
    }
    private String readResponse(InputStream inputStream) throws Exception {
        StringBuilder responseBuilder = new StringBuilder();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(
                        inputStream,
                        StandardCharsets.UTF_8
                )
        )) {
            String line;

            while ((line = reader.readLine()) != null) {
                // Preserve line boundaries in the JSON response body.
                responseBuilder.append(line).append('\n');
            }
        }

        return responseBuilder.toString();
    }

    private void restoreSendButton() {
        if (sendButton != null && !isActivityDestroyed) {
            sendButton.setEnabled(true);
            sendButton.setText("↑");
            updateComposerButtons();
        }
    }

    // ---------------------------------------------------------------------
    // Installed application launching
    // ---------------------------------------------------------------------

    private void openInstalledApplication(String appName) {
        if (appName == null || appName.trim().isEmpty()) {
            addChatMessage(
                    "P AI",
                    "Please specify the application you want to open."
            );
            return;
        }

        String requestedName = appName.trim();

        try {
            Intent launcherQuery = new Intent(Intent.ACTION_MAIN);
            launcherQuery.addCategory(Intent.CATEGORY_LAUNCHER);

            List<ResolveInfo> installedApps =
                    getPackageManager().queryIntentActivities(
                            launcherQuery,
                            0
                    );

            ResolveInfo exactMatch = null;
            ResolveInfo partialMatch = null;

            for (ResolveInfo app : installedApps) {
                if (app.activityInfo == null) {
                    continue;
                }

                String label = app.loadLabel(
                        getPackageManager()
                ).toString();

                if (label.equalsIgnoreCase(requestedName)) {
                    exactMatch = app;
                    break;
                }

                if (partialMatch == null
                        && label.toLowerCase(Locale.ROOT)
                        .contains(requestedName.toLowerCase(Locale.ROOT))) {
                    partialMatch = app;
                }
            }

            ResolveInfo selectedApp =
                    exactMatch != null ? exactMatch : partialMatch;

            if (selectedApp == null) {
                addChatMessage(
                        "P AI",
                        "I couldn't find an installed application named "
                                + requestedName + "."
                );
                return;
            }

            String packageName =
                    selectedApp.activityInfo.packageName;

            Intent launchIntent =
                    getPackageManager().getLaunchIntentForPackage(packageName);

            if (launchIntent == null) {
                addChatMessage(
                        "P AI",
                        "I found " + selectedApp.loadLabel(getPackageManager())
                                + ", but Android did not provide a launch action."
                );
                return;
            }

            addChatMessage(
                    "P AI",
                    "Opening " + selectedApp.loadLabel(getPackageManager()) + "..."
            );

            startActivity(launchIntent);

        } catch (Exception e) {
            addChatMessage(
                    "P AI",
                    "I couldn't open that application. Please try again."
            );
        }
    }
}
