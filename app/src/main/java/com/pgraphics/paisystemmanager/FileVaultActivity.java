package com.pgraphics.paisystemmanager;

import androidx.fragment.app.FragmentActivity;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;

import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.Key;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

/**
 * PAI File Vault.
 *
 * Selected files are encrypted with an AES-GCM key protected by Android
 * Keystore and stored only in this app's private internal storage.
 * The original is never removed automatically.
 */
public class FileVaultActivity extends FragmentActivity {

    private static final int REQUEST_PICK_FILE = 7301;
    private static final int REQUEST_RESTORE_FILE = 7302;
    private static final String KEY_ALIAS = "PAI_FILE_VAULT_AES_KEY";
    private static final String INDEX_FILE = "vault-index.enc";
    private static final int COLOR_BG = Color.rgb(7, 16, 38);
    private static final int COLOR_PANEL = Color.rgb(13, 29, 60);
    private static final int COLOR_CYAN = Color.rgb(40, 220, 245);
    private static final int COLOR_WHITE = Color.rgb(238, 246, 255);
    private static final int COLOR_MUTED = Color.rgb(151, 174, 202);

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<JSONObject> entries = new ArrayList<>();

    private LinearLayout root;
    private LinearLayout listContainer;
    private TextView statusText;
    private ProgressBar progressBar;
    private Button chooseButton;
    private Button unlockButton;
    private boolean vaultUnlocked = false;
    private String pendingRestoreId;
    private SecretKey vaultKey;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(COLOR_BG);
        getWindow().setNavigationBarColor(COLOR_BG);
        clearStalePreviewFiles();

        try {
            vaultKey = getOrCreateKey();
            buildScreen();
            chooseButton.setEnabled(false);
            authenticateVault();
        } catch (Exception error) {
            buildScreen();
            setBusy(false, "The secure vault could not be opened: " + safeMessage(error));
            chooseButton.setEnabled(false);
        }
    }

    private void buildScreen() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COLOR_BG);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(12), dp(16), dp(12));
        header.setBackgroundColor(COLOR_PANEL);

        TextView back = text("‹", 32, COLOR_CYAN, true);
        back.setGravity(Gravity.CENTER);
        header.addView(back, new LinearLayout.LayoutParams(dp(42), dp(48)));
        back.setOnClickListener(v -> finish());

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        TextView title = text("PAI FILE VAULT", 17, COLOR_WHITE, true);
        TextView subtitle = text("PRIVATE ENCRYPTED STORAGE", 10, COLOR_CYAN, true);
        heading.addView(title);
        heading.addView(subtitle);
        header.addView(heading);
        root.addView(header);

        View divider = new View(this);
        divider.setBackgroundColor(COLOR_CYAN);
        root.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        TextView explanation = text(
                "Choose files to encrypt and keep privately inside PAI. Open supported photos, PDFs and text files directly in the secure vault, or restore a file when you need it elsewhere. PAI verifies every decrypted preview before displaying it.",
                13, COLOR_MUTED, false);
        explanation.setPadding(dp(14), dp(14), dp(14), dp(14));
        explanation.setBackground(panelBackground());
        body.addView(explanation);

        chooseButton = button("CHOOSE FILE TO HIDE");
        LinearLayout.LayoutParams chooseParams = fullWidth();
        chooseParams.topMargin = dp(14);
        body.addView(chooseButton, chooseParams);
        chooseButton.setOnClickListener(v -> {
            if (vaultUnlocked) openFilePicker();
            else toast("Unlock PAI File Vault first.");
        });

        unlockButton = button("UNLOCK VAULT");
        LinearLayout.LayoutParams unlockParams = fullWidth();
        unlockParams.topMargin = dp(8);
        body.addView(unlockButton, unlockParams);
        unlockButton.setOnClickListener(v -> authenticateVault());

        TextView security = text(
                "SECURITY: AES-GCM encryption with an Android Keystore key. No broad storage permission is requested. Keep PAI installed and do not clear its app data while files remain in the vault.",
                11, COLOR_CYAN, false);
        security.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams securityParams = fullWidth();
        securityParams.topMargin = dp(12);
        body.addView(security, securityParams);
        security.setBackground(panelBackground());

        progressBar = new ProgressBar(this);
        progressBar.setIndeterminate(true);
        progressBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams progressParams = fullWidth();
        progressParams.topMargin = dp(12);
        body.addView(progressBar, progressParams);

        statusText = text("Your private files will appear below.", 12, COLOR_MUTED, false);
        LinearLayout.LayoutParams statusParams = fullWidth();
        statusParams.topMargin = dp(10);
        body.addView(statusText, statusParams);

        TextView vaultHeading = text("ENCRYPTED FILES", 14, COLOR_WHITE, true);
        LinearLayout.LayoutParams vaultHeadingParams = fullWidth();
        vaultHeadingParams.topMargin = dp(22);
        body.addView(vaultHeading, vaultHeadingParams);

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams listParams = fullWidth();
        listParams.topMargin = dp(10);
        body.addView(listContainer, listParams);

        setContentView(root);
    }

    private void authenticateVault() {
        if (vaultUnlocked) return;

        int authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK
                | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
        int availability = BiometricManager.from(this).canAuthenticate(authenticators);
        if (availability != BiometricManager.BIOMETRIC_SUCCESS) {
            setBusy(false, "PAI File Vault needs a phone screen lock or supported fingerprint/face unlock. Set one up in Android Settings, then tap UNLOCK VAULT.");
            if (unlockButton != null) unlockButton.setVisibility(View.VISIBLE);
            return;
        }

        BiometricPrompt prompt = new BiometricPrompt(
                this,
                command -> runOnUiThread(command),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(
                            BiometricPrompt.AuthenticationResult result) {
                        super.onAuthenticationSucceeded(result);
                        try {
                            loadIndex();
                            vaultUnlocked = true;
                            chooseButton.setEnabled(true);
                            unlockButton.setVisibility(View.GONE);
                            renderEntries();
                            setBusy(false, "Vault unlocked. Your encrypted files are ready.");
                        } catch (Exception error) {
                            vaultUnlocked = false;
                            chooseButton.setEnabled(false);
                            setBusy(false, "The encrypted vault index could not be opened: " + safeMessage(error));
                        }
                    }

                    @Override
                    public void onAuthenticationError(int errorCode, CharSequence errString) {
                        super.onAuthenticationError(errorCode, errString);
                        setBusy(false, "Vault remains locked. " + errString);
                    }

                    @Override
                    public void onAuthenticationFailed() {
                        super.onAuthenticationFailed();
                        setBusy(false, "Authentication was not recognized. Try again.");
                    }
                });

        BiometricPrompt.PromptInfo promptInfo =
                new BiometricPrompt.PromptInfo.Builder()
                        .setTitle("Unlock PAI File Vault")
                        .setSubtitle("Use your fingerprint, face unlock, or phone screen lock")
                        .setAllowedAuthenticators(authenticators)
                        .build();
        prompt.authenticate(promptInfo);
    }

    private void openFilePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_PICK_FILE);
        } catch (Exception error) {
            toast("Android could not open the file picker.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_RESTORE_FILE && resultCode != RESULT_OK) {
            pendingRestoreId = null;
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;

        if (requestCode == REQUEST_PICK_FILE) {
            Uri source = data.getData();
            String name = getDisplayName(source);
            String mime = getContentResolver().getType(source);
            if (mime == null || mime.trim().isEmpty()) mime = "application/octet-stream";
            encryptSelectedFile(source, name, mime);
        } else if (requestCode == REQUEST_RESTORE_FILE && pendingRestoreId != null) {
            Uri destination = data.getData();
            String id = pendingRestoreId;
            pendingRestoreId = null;
            restoreFile(id, destination);
        }
    }

    private void encryptSelectedFile(Uri source, String displayName, String mimeType) {
        setBusy(true, "Encrypting and verifying " + displayName + "…");
        worker.execute(() -> {
            File temporary = null;
            File stored = null;
            try {
                File directory = vaultDirectory();
                String id = UUID.randomUUID().toString();
                temporary = new File(directory, id + ".tmp");
                stored = new File(directory, id + ".vault");

                MessageDigest sourceDigest = MessageDigest.getInstance("SHA-256");
                long sourceBytes = encryptUriToFile(source, temporary, sourceDigest);
                String expectedHash = toHex(sourceDigest.digest());

                Verification verification = verifyEncryptedFile(temporary);
                if (verification.bytes != sourceBytes ||
                        !expectedHash.equals(verification.sha256)) {
                    throw new SecurityException("The encrypted copy did not pass verification.");
                }

                if (!temporary.renameTo(stored)) {
                    throw new java.io.IOException("Could not safely save the encrypted file.");
                }

                JSONObject item = new JSONObject();
                item.put("id", id);
                item.put("name", displayName);
                item.put("mime", mimeType);
                item.put("size", sourceBytes);
                item.put("sha256", expectedHash);
                item.put("created", System.currentTimeMillis());

                final File verifiedStoredFile = stored;
                runOnUiThread(() -> {
                    try {
                        entries.add(item);
                        saveIndex();
                        renderEntries();
                        setBusy(false, "Encrypted copy verified and saved. Your original file has not been changed.");
                        askToRemoveOriginal(source, displayName);
                    } catch (Exception saveError) {
                        entries.remove(item);
                        verifiedStoredFile.delete();
                        setBusy(false, "The file was encrypted, but the vault index could not be saved. Nothing was removed from the original location.");
                    }
                });
            } catch (Exception error) {
                if (temporary != null && temporary.exists()) temporary.delete();
                if (stored != null && stored.exists()) stored.delete();
                runOnUiThread(() -> setBusy(false,
                        "Could not hide this file: " + safeMessage(error) +
                        ". The original file was not deleted."));
            }
        });
    }

    private long encryptUriToFile(Uri source, File destination, MessageDigest digest)
            throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, vaultKey);
        byte[] iv = cipher.getIV();
        long total = 0;

        try (InputStream input = new BufferedInputStream(getContentResolver().openInputStream(source));
             FileOutputStream fileOutput = new FileOutputStream(destination)) {
            if (input == null) throw new java.io.IOException("The selected file could not be read.");
            fileOutput.write(iv);
            try (CipherOutputStream encrypted = new CipherOutputStream(
                    new BufferedOutputStream(fileOutput), cipher)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                    encrypted.write(buffer, 0, read);
                    total += read;
                }
            }
        }
        return total;
    }

    private static class Verification {
        final long bytes;
        final String sha256;
        Verification(long bytes, String sha256) {
            this.bytes = bytes;
            this.sha256 = sha256;
        }
    }

    private Verification verifyEncryptedFile(File encryptedFile) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        long total = 0;
        try (InputStream raw = new BufferedInputStream(new FileInputStream(encryptedFile))) {
            byte[] iv = readIv(raw);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, vaultKey, new GCMParameterSpec(128, iv));
            try (CipherInputStream decrypted = new CipherInputStream(raw, cipher)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = decrypted.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                    total += read;
                }
            }
        }
        return new Verification(total, toHex(digest.digest()));
    }

    private void askToRemoveOriginal(Uri original, String name) {
        new AlertDialog.Builder(this)
                .setTitle("Encrypted copy is verified")
                .setMessage("PAI has safely stored an encrypted copy of " + name +
                        ". Do you want PAI to try removing the original from its current folder? " +
                        "Some file providers do not allow deletion. If removal fails, the original will remain untouched.")
                .setPositiveButton("REMOVE ORIGINAL", (dialog, which) ->
                        removeOriginalWithPermission(original, name))
                .setNegativeButton("KEEP ORIGINAL", (dialog, which) ->
                        setBusy(false, "The encrypted copy is saved. The original file was kept."))
                .setCancelable(false)
                .show();
    }

    private void removeOriginalWithPermission(Uri original, String name) {
        worker.execute(() -> {
            boolean removed = false;
            String failure = "";
            try {
                if (DocumentsContract.isDocumentUri(this, original)) {
                    removed = DocumentsContract.deleteDocument(getContentResolver(), original);
                } else {
                    int count = getContentResolver().delete(original, null, null);
                    removed = count > 0;
                }
                if (!removed) failure = "The selected storage provider did not confirm deletion.";
            } catch (Exception error) {
                failure = safeMessage(error);
            }

            final boolean success = removed;
            final String reason = failure;
            runOnUiThread(() -> {
                if (success) {
                    setBusy(false, "File hidden successfully. Its verified encrypted copy is in PAI File Vault.");
                } else {
                    setBusy(false, "The encrypted copy is safe in PAI, but the original was not removed (" +
                            reason + "). You may remove it yourself using the file manager if you choose.");
                }
            });
        });
    }

    private void restoreFile(String id, Uri destination) {
        JSONObject item = findEntry(id);
        if (item == null) {
            setBusy(false, "That vault entry could not be found.");
            return;
        }
        setBusy(true, "Restoring and verifying " + item.optString("name") + "…");
        worker.execute(() -> {
            try {
                File encrypted = new File(vaultDirectory(), id + ".vault");
                if (!encrypted.isFile()) throw new java.io.IOException("The encrypted vault file is missing.");

                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                long bytes = decryptFileToUri(encrypted, destination, digest);
                String actualHash = toHex(digest.digest());
                String expectedHash = item.optString("sha256", "");
                if (bytes != item.optLong("size", -1) ||
                        (!expectedHash.isEmpty() && !expectedHash.equals(actualHash))) {
                    try { getContentResolver().delete(destination, null, null); } catch (Exception ignored) { }
                    throw new SecurityException("The restored file failed its integrity check.");
                }
                runOnUiThread(() -> setBusy(false,
                        "File restored and verified: " + item.optString("name") +
                        ". The encrypted vault copy has been kept."));
            } catch (Exception error) {
                try { getContentResolver().delete(destination, null, null); } catch (Exception ignored) { }
                runOnUiThread(() -> setBusy(false,
                        "Restore failed: " + safeMessage(error) +
                        ". The encrypted vault copy has been kept. Check the chosen destination for any incomplete output."));
            }
        });
    }

    private long decryptFileToUri(File encryptedFile, Uri destination, MessageDigest digest)
            throws Exception {
        long total = 0;
        try (InputStream raw = new BufferedInputStream(new FileInputStream(encryptedFile))) {
            byte[] iv = readIv(raw);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, vaultKey, new GCMParameterSpec(128, iv));
            try (CipherInputStream decrypted = new CipherInputStream(raw, cipher);
                 OutputStream output = new BufferedOutputStream(
                         getContentResolver().openOutputStream(destination, "w"))) {
                if (output == null) throw new java.io.IOException("The destination could not be opened.");
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = decrypted.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                    output.write(buffer, 0, read);
                    total += read;
                }
            }
        }
        return total;
    }

    private void clearStalePreviewFiles() {
        File directory = new File(getCacheDir(), "pai_vault_preview");
        File[] files = directory.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file.isFile()) file.delete();
        }
    }

    private void previewFile(JSONObject item) {
        if (!vaultUnlocked) {
            toast("Unlock PAI File Vault first.");
            return;
        }
        String id = item.optString("id", "");
        if (id.isEmpty()) {
            setBusy(false, "This vault entry is invalid.");
            return;
        }
        setBusy(true, "Preparing a secure preview of " + item.optString("name") + "…");
        worker.execute(() -> {
            File previewDirectory = new File(getCacheDir(), "pai_vault_preview");
            File previewFile = null;
            try {
                if (previewDirectory.exists()) {
                    File[] oldFiles = previewDirectory.listFiles();
                    if (oldFiles != null) {
                        for (File old : oldFiles) {
                            if (old.isFile()) old.delete();
                        }
                    }
                } else if (!previewDirectory.mkdirs()) {
                    throw new java.io.IOException("The private preview folder could not be created.");
                }

                File encrypted = new File(vaultDirectory(), id + ".vault");
                if (!encrypted.isFile()) {
                    throw new java.io.IOException("The encrypted vault file is missing.");
                }
                String safeName = item.optString("name", "private-file")
                        .replace("/", "_").replace("\\", "_");
                previewFile = new File(previewDirectory, UUID.randomUUID().toString() + "_" + safeName);

                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                long bytes = decryptFileToPrivateFile(encrypted, previewFile, digest);
                String actualHash = toHex(digest.digest());
                String expectedHash = item.optString("sha256", "");
                if (bytes != item.optLong("size", -1) ||
                        (!expectedHash.isEmpty() && !expectedHash.equals(actualHash))) {
                    previewFile.delete();
                    throw new SecurityException("The file failed its integrity check. No preview was opened.");
                }

                File readyFile = previewFile;
                runOnUiThread(() -> {
                    setBusy(false, "Verified preview ready. The encrypted vault copy remains protected.");
                    Intent intent = new Intent(this, VaultPreviewActivity.class);
                    intent.putExtra(VaultPreviewActivity.EXTRA_FILE_PATH, readyFile.getAbsolutePath());
                    intent.putExtra(VaultPreviewActivity.EXTRA_FILE_NAME, item.optString("name", "Private file"));
                    intent.putExtra(VaultPreviewActivity.EXTRA_MIME_TYPE, item.optString("mime", "application/octet-stream"));
                    startActivity(intent);
                });
            } catch (Exception error) {
                if (previewFile != null && previewFile.exists()) previewFile.delete();
                runOnUiThread(() -> setBusy(false,
                        "PAI could not preview this file: " + safeMessage(error) +
                        ". Your encrypted vault copy has not been changed."));
            }
        });
    }

    private long decryptFileToPrivateFile(File encryptedFile, File destination,
                                          MessageDigest digest) throws Exception {
        long total = 0;
        try (InputStream raw = new BufferedInputStream(new FileInputStream(encryptedFile))) {
            byte[] iv = readIv(raw);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, vaultKey, new GCMParameterSpec(128, iv));
            try (CipherInputStream decrypted = new CipherInputStream(raw, cipher);
                 FileOutputStream output = new FileOutputStream(destination)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = decrypted.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                    output.write(buffer, 0, read);
                    total += read;
                }
                output.flush();
                output.getFD().sync();
            }
        }
        return total;
    }

    private void chooseRestoreDestination(JSONObject item) {
        pendingRestoreId = item.optString("id");
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(item.optString("mime", "application/octet-stream"));
        intent.putExtra(Intent.EXTRA_TITLE, item.optString("name", "restored-file"));
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_RESTORE_FILE);
        } catch (Exception error) {
            pendingRestoreId = null;
            toast("Android could not open the save-location picker.");
        }
    }

    private void confirmDeleteVaultCopy(JSONObject item) {
        new AlertDialog.Builder(this)
                .setTitle("Delete encrypted vault copy?")
                .setMessage("This permanently removes " + item.optString("name") +
                        " from PAI File Vault. Only do this after you have another copy.")
                .setPositiveButton("DELETE FROM VAULT", (dialog, which) -> deleteVaultCopy(item))
                .setNegativeButton("CANCEL", null)
                .show();
    }

    private void deleteVaultCopy(JSONObject item) {
        worker.execute(() -> {
            try {
                String id = item.optString("id");
                File file = new File(vaultDirectory(), id + ".vault");
                boolean deleted = !file.exists() || file.delete();
                runOnUiThread(() -> {
                    if (deleted) {
                        entries.remove(item);
                        try {
                            saveIndex();
                            renderEntries();
                            setBusy(false, "Encrypted copy removed from PAI File Vault.");
                        } catch (Exception error) {
                            setBusy(false, "The vault index could not be updated. Reopen the vault and check the entry.");
                        }
                    } else {
                        setBusy(false, "PAI could not delete that encrypted file.");
                    }
                });
            } catch (Exception error) {
                runOnUiThread(() -> setBusy(false,
                        "PAI could not remove the encrypted copy: " + safeMessage(error)));
            }
        });
    }

    private void renderEntries() {
        if (listContainer == null) return;
        listContainer.removeAllViews();
        if (entries.isEmpty()) {
            TextView empty = text("No files are stored here yet.", 12, COLOR_MUTED, false);
            empty.setPadding(dp(14), dp(18), dp(14), dp(18));
            empty.setBackground(panelBackground());
            listContainer.addView(empty);
            return;
        }

        for (JSONObject item : new ArrayList<>(entries)) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(13), dp(13), dp(13), dp(13));
            card.setBackground(panelBackground());

            TextView name = text(item.optString("name", "Private file"), 14, COLOR_WHITE, true);
            card.addView(name);
            TextView details = text(formatSize(item.optLong("size")) +
                    " • Encrypted in PAI", 11, COLOR_MUTED, false);
            LinearLayout.LayoutParams detailParams = fullWidth();
            detailParams.topMargin = dp(5);
            card.addView(details, detailParams);

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            Button preview = smallButton("VIEW");
            Button restore = smallButton("RESTORE");
            Button remove = smallButton("DELETE");
            actions.addView(preview, new LinearLayout.LayoutParams(0, dp(42), 1));
            LinearLayout.LayoutParams restoreParams = new LinearLayout.LayoutParams(0, dp(42), 1);
            restoreParams.leftMargin = dp(5);
            actions.addView(restore, restoreParams);
            LinearLayout.LayoutParams removeParams = new LinearLayout.LayoutParams(0, dp(42), 1);
            removeParams.leftMargin = dp(5);
            actions.addView(remove, removeParams);
            LinearLayout.LayoutParams actionParams = fullWidth();
            actionParams.topMargin = dp(10);
            card.addView(actions, actionParams);

            preview.setOnClickListener(v -> previewFile(item));
            restore.setOnClickListener(v -> chooseRestoreDestination(item));
            remove.setOnClickListener(v -> confirmDeleteVaultCopy(item));

            LinearLayout.LayoutParams cardParams = fullWidth();
            cardParams.bottomMargin = dp(9);
            listContainer.addView(card, cardParams);
        }
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        Key existing = keyStore.getKey(KEY_ALIAS, null);
        if (existing instanceof SecretKey) return (SecretKey) existing;

        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build();
        generator.init(spec);
        return generator.generateKey();
    }

    private File vaultDirectory() throws java.io.IOException {
        File directory = new File(getFilesDir(), "pai_private_vault");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new java.io.IOException("Private vault storage could not be created.");
        }
        return directory;
    }

    private void loadIndex() throws Exception {
        entries.clear();
        File index = new File(vaultDirectory(), INDEX_FILE);
        if (!index.exists()) return;
        byte[] encrypted = readAll(index);
        byte[] iv = new byte[12];
        if (encrypted.length <= iv.length) throw new java.io.IOException("Vault index is incomplete.");
        System.arraycopy(encrypted, 0, iv, 0, iv.length);
        byte[] cipherText = new byte[encrypted.length - iv.length];
        System.arraycopy(encrypted, iv.length, cipherText, 0, cipherText.length);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, vaultKey, new GCMParameterSpec(128, iv));
        JSONArray array = new JSONArray(new String(cipher.doFinal(cipherText), "UTF-8"));
        for (int i = 0; i < array.length(); i++) entries.add(array.getJSONObject(i));
    }

    private void saveIndex() throws Exception {
        JSONArray array = new JSONArray();
        for (JSONObject item : entries) array.put(item);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, vaultKey);
        byte[] encrypted = cipher.doFinal(array.toString().getBytes("UTF-8"));

        File directory = vaultDirectory();
        File index = new File(directory, INDEX_FILE);
        File temporary = new File(directory, INDEX_FILE + ".tmp");
        File backup = new File(directory, INDEX_FILE + ".bak");
        if (backup.exists()) backup.delete();

        try (FileOutputStream output = new FileOutputStream(temporary)) {
            output.write(cipher.getIV());
            output.write(encrypted);
            output.flush();
            output.getFD().sync();
        }

        boolean backedUp = false;
        try {
            if (index.exists()) {
                if (!index.renameTo(backup)) {
                    throw new java.io.IOException("Could not protect the previous vault index.");
                }
                backedUp = true;
            }
            if (!temporary.renameTo(index)) {
                if (backedUp) backup.renameTo(index);
                throw new java.io.IOException("Could not safely replace the vault index.");
            }
            if (backup.exists()) backup.delete();
        } catch (Exception error) {
            if (temporary.exists()) temporary.delete();
            if (!index.exists() && backup.exists()) backup.renameTo(index);
            throw error;
        }
    }

    private static byte[] readAll(File file) throws Exception {
        try (InputStream input = new FileInputStream(file);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            return output.toByteArray();
        }
    }

    private static byte[] readIv(InputStream input) throws Exception {
        byte[] iv = new byte[12];
        int offset = 0;
        while (offset < iv.length) {
            int read = input.read(iv, offset, iv.length - offset);
            if (read == -1) throw new java.io.IOException("Encrypted file is incomplete.");
            offset += read;
        }
        return iv;
    }

    private JSONObject findEntry(String id) {
        for (JSONObject item : entries) {
            if (id.equals(item.optString("id"))) return item;
        }
        return null;
    }

    private void setBusy(boolean busy, String message) {
        if (statusText != null) statusText.setText(message);
        if (progressBar != null) progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
        if (chooseButton != null) chooseButton.setEnabled(!busy && vaultUnlocked);
        if (listContainer != null) {
            for (int i = 0; i < listContainer.getChildCount(); i++) {
                listContainer.getChildAt(i).setEnabled(!busy);
            }
        }
    }

    private String getDisplayName(Uri uri) {
        String name = null;
        try (Cursor cursor = getContentResolver().query(
                uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) name = cursor.getString(index);
            }
        } catch (Exception ignored) { }
        if (name == null || name.trim().isEmpty()) name = "private-file";
        return name.replace("/", "_").replace("\\", "_");
    }

    private static String toHex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) result.append(String.format(java.util.Locale.US, "%02x", value & 0xff));
        return result.toString();
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024L * 1024L) return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        return String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }

    private String safeMessage(Exception error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) return error.getClass().getSimpleName();
        return message;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable panelBackground() {
        GradientDrawable background = new GradientDrawable();
        background.setColor(COLOR_PANEL);
        background.setCornerRadius(dp(13));
        background.setStroke(dp(1), Color.rgb(35, 75, 120));
        return background;
    }

    private Button button(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(COLOR_BG);
        button.setTextSize(13);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setAllCaps(false);
        button.setBackground(buttonBackground());
        return button;
    }

    private Button smallButton(String label) {
        Button button = button(label);
        button.setTextSize(11);
        return button;
    }

    private GradientDrawable buttonBackground() {
        GradientDrawable background = new GradientDrawable();
        background.setColor(COLOR_CYAN);
        background.setCornerRadius(dp(10));
        return background;
    }

    private LinearLayout.LayoutParams fullWidth() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        PAIToast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdown();
    }
}
