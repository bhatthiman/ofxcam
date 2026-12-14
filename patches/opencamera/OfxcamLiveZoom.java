// SPDX-License-Identifier: GPL-3.0-or-later
package net.sourceforge.opencamera;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import net.sourceforge.opencamera.preview.Preview;

/** Persistent, manually triggered Auto Zoom for Open Camera video recording. */
final class OfxcamLiveZoom {
    private static final String PREFS = "auto_zoom_preferences";
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static Runnable frameTask;
    private static boolean running;
    private static long startMs;
    private static Preview activePreview;

    private static final class Config {
        float from, to, duration;
    }

    private OfxcamLiveZoom() {}

    static void configure(Activity activity, Preview preview) {
        if (preview == null || !preview.supportsZoom()) {
            Toast.makeText(activity, "Zoom is not supported by the active camera.", Toast.LENGTH_LONG).show();
            return;
        }
        SharedPreferences prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        float min = preview.getMinZoomRatio(), max = preview.getMaxZoomRatio();
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 18);
        root.setPadding(pad, pad, pad, pad);

        TextView range = new TextView(activity);
        range.setText(String.format(java.util.Locale.US, "Available camera range: %.2f× to %.2f×", min, max));
        root.addView(range);

        EditText from = field(activity, "From zoom (×)", Float.toString(prefs.getFloat("from", Math.max(1f, min))));
        EditText to = field(activity, "To zoom (×)", Float.toString(prefs.getFloat("to", Math.min(2f, max))));
        EditText duration = field(activity, "Duration (seconds)", Float.toString(prefs.getFloat("duration", 3f)));
        root.addView(label(activity, "Start and end magnification"));
        root.addView(from);
        root.addView(to);
        root.addView(label(activity, "Zoom duration"));
        root.addView(duration);
        root.addView(label(activity, "Save your preferences here. During recording, tap Auto Zoom to run the saved move."));

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Auto Zoom")
                .setView(root)
                .setNegativeButton("Close", (d, w) -> d.dismiss())
                .setPositiveButton("Save", null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                float a = Float.parseFloat(from.getText().toString().trim());
                float b = Float.parseFloat(to.getText().toString().trim());
                float seconds = Float.parseFloat(duration.getText().toString().trim());
                if (!Float.isFinite(a) || !Float.isFinite(b) || !Float.isFinite(seconds)
                        || a <= 0f || b <= 0f || seconds < 0.2f || seconds > 120f)
                    throw new IllegalArgumentException("Use positive zoom values and a duration from 0.2 to 120 seconds.");
                a = clamp(a, min, max);
                b = clamp(b, min, max);
                prefs.edit().putFloat("from", a).putFloat("to", b).putFloat("duration", seconds).apply();
                Toast.makeText(activity, "Auto Zoom preferences saved.", Toast.LENGTH_SHORT).show();
                dialog.dismiss();
            } catch (Exception ex) {
                Toast.makeText(activity, "Check settings: " + ex.getMessage(), Toast.LENGTH_LONG).show();
            }
        }));
        dialog.show();
    }

    static void trigger(Activity activity, Preview preview) {
        if (preview == null || !preview.isVideoRecording()) {
            configure(activity, preview);
            return;
        }
        if (running) {
            stop();
            Toast.makeText(activity, "Auto Zoom stopped.", Toast.LENGTH_SHORT).show();
            return;
        }
        SharedPreferences prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        if (!prefs.contains("from") || !prefs.contains("to") || !prefs.contains("duration")) {
            Toast.makeText(activity, "Save Auto Zoom preferences before recording.", Toast.LENGTH_LONG).show();
            return;
        }
        Config c = new Config();
        c.from = prefs.getFloat("from", 1f);
        c.to = prefs.getFloat("to", 2f);
        c.duration = prefs.getFloat("duration", 3f);
        start(activity, preview, c);
    }

    private static EditText field(Activity a, String hint, String value) {
        EditText e = new EditText(a);
        e.setSingleLine(true);
        e.setHint(hint);
        e.setText(value);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 48)));
        return e;
    }

    private static TextView label(Activity a, String value) {
        TextView t = new TextView(a);
        t.setText(value);
        t.setPadding(0, dp(a, 8), 0, dp(a, 4));
        return t;
    }

    private static int dp(Activity a, int n) {
        return (int)(n * a.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static void start(Activity activity, Preview preview, Config c) {
        stop();
        activePreview = preview;
        startMs = SystemClock.elapsedRealtime();
        running = true;
        if (!preview.setAutoZoomRatio(c.from)) {
            running = false;
            Toast.makeText(activity, "Unable to set camera zoom.", Toast.LENGTH_LONG).show();
            return;
        }
        frameTask = new Runnable() {
            @Override public void run() {
                if (!running || activePreview == null) return;
                float t = clamp((SystemClock.elapsedRealtime() - startMs) / (c.duration * 1000f), 0f, 1f);
                // Smoothstep eases both ends; logarithmic interpolation keeps perceived zoom more even.
                float eased = t * t * (3f - 2f * t);
                float ratio = c.from * (float)Math.pow(c.to / c.from, eased);
                activePreview.setAutoZoomRatio(ratio);
                if (t >= 1f) {
                    running = false;
                    frameTask = null;
                    activePreview = null;
                    return;
                }
                HANDLER.postDelayed(this, 16L);
            }
        };
        HANDLER.post(frameTask);
    }

    static void stop() {
        running = false;
        if (frameTask != null) HANDLER.removeCallbacks(frameTask);
        frameTask = null;
        activePreview = null;
    }
}
