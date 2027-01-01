package com.pgraphics.paisystemmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;

/**
 * Explains why an Android permission is needed before PAI opens the
 * operating-system permission prompt. The user remains in control.
 */
public final class PAIAccessReminder {
    private PAIAccessReminder() { }

    public static void show(Activity activity, String title, String explanation,
                            String enableLabel, Runnable enableAction) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(explanation)
                .setPositiveButton(enableLabel, null)
                .setNegativeButton("NOT NOW", (d, which) -> d.dismiss())
                .create();

        dialog.setOnShowListener(ignored -> {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
                dialog.dismiss();
                if (!activity.isFinishing() && !activity.isDestroyed()
                        && enableAction != null) {
                    enableAction.run();
                }
            });
            PAITheme.styleDialog(dialog, false);
        });
        dialog.show();
    }
}
