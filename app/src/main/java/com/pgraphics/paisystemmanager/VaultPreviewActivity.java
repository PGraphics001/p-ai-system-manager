package com.pgraphics.paisystemmanager;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public class VaultPreviewActivity extends Activity {
    public static final String EXTRA_FILE_PATH = "pai.vault.preview.path";
    public static final String EXTRA_FILE_NAME = "pai.vault.preview.name";
    public static final String EXTRA_MIME_TYPE = "pai.vault.preview.mime";

    private static final int BG = Color.rgb(7, 16, 38);
    private static final int PANEL = Color.rgb(13, 29, 60);
    private static final int CYAN = Color.rgb(40, 220, 245);
    private static final int WHITE = Color.rgb(238, 246, 255);
    private static final int MUTED = Color.rgb(151, 174, 202);

    private File previewFile;
    private PdfRenderer pdfRenderer;
    private ParcelFileDescriptor pdfDescriptor;
    private ImageView pdfImage;
    private TextView pageLabel;
    private int pageIndex = 0;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        String path = getIntent().getStringExtra(EXTRA_FILE_PATH);
        String name = getIntent().getStringExtra(EXTRA_FILE_NAME);
        String mime = getIntent().getStringExtra(EXTRA_MIME_TYPE);
        if (path == null || name == null || mime == null) {
            PAIToast.makeText(this, "Preview details are missing.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        previewFile = new File(path);
        File allowedDirectory = new File(getCacheDir(), "pai_vault_preview");
        try {
            String allowed = allowedDirectory.getCanonicalPath() + File.separator;
            if (!previewFile.getCanonicalPath().startsWith(allowed) || !previewFile.isFile()) {
                throw new SecurityException("The preview file is not in PAI's private preview folder.");
            }
            buildScreen(name, mime);
        } catch (Exception error) {
            PAIToast.makeText(this, "PAI could not open this preview.", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private void buildScreen(String name, String mime) throws Exception {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(14), dp(10), dp(14), dp(10));
        header.setBackgroundColor(PANEL);

        Button back = button("‹ BACK");
        header.addView(back);
        back.setOnClickListener(v -> finish());

        TextView title = new TextView(this);
        title.setText(name);
        title.setTextColor(WHITE);
        title.setTextSize(14);
        title.setPadding(dp(12), 0, 0, 0);
        title.setMaxLines(2);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(header);

        TextView secure = new TextView(this);
        secure.setText("SECURE PAI PREVIEW • ENCRYPTED VAULT COPY UNCHANGED");
        secure.setTextColor(CYAN);
        secure.setTextSize(10);
        secure.setPadding(dp(12), dp(10), dp(12), dp(10));
        root.addView(secure);

        String lower = name.toLowerCase(java.util.Locale.ROOT);
        String type = mime.toLowerCase(java.util.Locale.ROOT);
        if (type.startsWith("image/") || lower.matches(".*\\.(png|jpg|jpeg|gif|webp|bmp)$")) {
            showImage(root);
        } else if ("application/pdf".equals(type) || lower.endsWith(".pdf")) {
            showPdf(root);
        } else if (type.startsWith("text/") || lower.matches(".*\\.(txt|log|csv|json|xml|md)$")) {
            showText(root);
        } else {
            TextView unsupported = new TextView(this);
            unsupported.setText("This file type is not yet supported for secure in-app preview. Your encrypted copy is safe. Use RESTORE in PAI File Vault when you need to open it with another app.");
            unsupported.setTextColor(MUTED);
            unsupported.setTextSize(15);
            unsupported.setPadding(dp(20), dp(24), dp(20), dp(24));
            root.addView(unsupported);
        }
        setContentView(root);
    }

    private void showImage(LinearLayout root) {
        ScrollView scroll = new ScrollView(this);
        ImageView image = new ImageView(this);
        image.setAdjustViewBounds(true);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setPadding(dp(8), dp(8), dp(8), dp(8));

        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(previewFile.getAbsolutePath(), bounds);
        int sample = 1;
        while (bounds.outWidth / sample > 1800 || bounds.outHeight / sample > 1800) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        Bitmap bitmap = BitmapFactory.decodeFile(previewFile.getAbsolutePath(), options);
        if (bitmap == null) {
            TextView error = message("PAI could not decode this image file.");
            root.addView(error);
            return;
        }
        image.setImageBitmap(bitmap);
        scroll.addView(image);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private void showText(LinearLayout root) {
        ScrollView scroll = new ScrollView(this);
        TextView content = message("");
        content.setTextSize(13);
        content.setTextIsSelectable(true);
        content.setPadding(dp(14), dp(14), dp(14), dp(20));
        try {
            if (previewFile.length() > 2L * 1024L * 1024L) {
                content.setText("This text file is larger than the 2 MB in-app preview limit. The encrypted file remains safe; restore it to view the complete document.");
            } else {
                StringBuilder value = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                        new FileInputStream(previewFile), StandardCharsets.UTF_8))) {
                    char[] buffer = new char[8192];
                    int read;
                    while ((read = reader.read(buffer)) != -1) value.append(buffer, 0, read);
                }
                content.setText(value.toString());
            }
        } catch (Exception error) {
            content.setText("PAI could not read this text file.");
        }
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private void showPdf(LinearLayout root) {
        try {
            pdfDescriptor = ParcelFileDescriptor.open(previewFile, ParcelFileDescriptor.MODE_READ_ONLY);
            pdfRenderer = new PdfRenderer(pdfDescriptor);

            LinearLayout controls = new LinearLayout(this);
            controls.setGravity(Gravity.CENTER);
            controls.setPadding(dp(8), dp(8), dp(8), dp(8));
            Button previous = button("PREVIOUS");
            Button next = button("NEXT");
            pageLabel = message("");
            pageLabel.setGravity(Gravity.CENTER);
            controls.addView(previous, new LinearLayout.LayoutParams(0, dp(44), 1));
            controls.addView(pageLabel, new LinearLayout.LayoutParams(0, dp(44), 1));
            controls.addView(next, new LinearLayout.LayoutParams(0, dp(44), 1));
            root.addView(controls);

            pdfImage = new ImageView(this);
            pdfImage.setAdjustViewBounds(true);
            pdfImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
            ScrollView scroll = new ScrollView(this);
            scroll.addView(pdfImage);
            root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

            previous.setOnClickListener(v -> renderPdfPage(pageIndex - 1));
            next.setOnClickListener(v -> renderPdfPage(pageIndex + 1));
            renderPdfPage(0);
        } catch (Exception error) {
            root.addView(message("PAI could not open this PDF. The encrypted vault copy remains safe."));
        }
    }

    private void renderPdfPage(int requested) {
        if (pdfRenderer == null || requested < 0 || requested >= pdfRenderer.getPageCount()) return;
        pageIndex = requested;
        try (PdfRenderer.Page page = pdfRenderer.openPage(pageIndex)) {
            float scale = Math.min(1600f / Math.max(1, page.getWidth()),
                    2000f / Math.max(1, page.getHeight()));
            Bitmap bitmap = Bitmap.createBitmap(
                    Math.max(1, (int) (page.getWidth() * scale)),
                    Math.max(1, (int) (page.getHeight() * scale)),
                    Bitmap.Config.ARGB_8888);
            Matrix transform = new Matrix();
            transform.setScale(scale, scale);
            page.render(bitmap, null, transform, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            pdfImage.setImageBitmap(bitmap);
            pageLabel.setText((pageIndex + 1) + " / " + pdfRenderer.getPageCount());
        } catch (Exception error) {
            PAIToast.makeText(this, "Could not render this PDF page.", Toast.LENGTH_SHORT).show();
        }
    }

    private TextView message(String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextColor(WHITE);
        view.setTextSize(14);
        view.setPadding(dp(12), dp(12), dp(12), dp(12));
        return view;
    }

    private Button button(String value) {
        Button button = new Button(this);
        button.setText(value);
        button.setTextColor(BG);
        button.setTextSize(10);
        button.setAllCaps(false);
        button.setBackgroundColor(CYAN);
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (pdfRenderer != null) {
            try { pdfRenderer.close(); } catch (Exception ignored) { }
        }
        if (pdfDescriptor != null) {
            try { pdfDescriptor.close(); } catch (Exception ignored) { }
        }
        if (previewFile != null && previewFile.exists()) previewFile.delete();
    }
}
