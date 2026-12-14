// SPDX-License-Identifier: GPL-3.0-or-later
package net.sourceforge.opencamera;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import net.sourceforge.opencamera.preview.Preview;

/** Persistent, manually triggered Auto Zoom for Open Camera video recording. */
public final class OfxcamLiveZoom {
    private static final String PREFS = "auto_zoom_preferences";
    private static boolean running;
    private static Preview activePreview;
    private static Choreographer.FrameCallback frameCallback;

    private static final String[] CURVES = {
            "Linear", "Ease In-Out", "Ease In", "Ease Out", "Optical / Log", "Fast Start → Settle"
    };

    private static final class Config {
        float from, to, duration, pause;
        int cycles, curve;
        boolean reverse;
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

        TextView range = label(activity, String.format(java.util.Locale.US,
                "Available camera range: %.2f× to %.2f×", min, max));
        root.addView(range);
        EditText from = field(activity, "Start zoom (×)", Float.toString(prefs.getFloat("from", min)));
        EditText to = field(activity, "End zoom (×)", Float.toString(prefs.getFloat("to", Math.min(3f, max))));
        EditText duration = field(activity, "One-way duration (seconds)", Float.toString(prefs.getFloat("duration", 5f)));
        root.addView(from);
        root.addView(to);
        root.addView(duration);

        root.addView(label(activity, "Zoom progression"));
        Spinner curve = new Spinner(activity);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(activity,
                android.R.layout.simple_spinner_item, CURVES);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        curve.setAdapter(adapter);
        curve.setSelection(Math.max(0, Math.min(CURVES.length - 1, prefs.getInt("curve", 0))));
        root.addView(curve);

        CheckBox reverse = new CheckBox(activity);
        reverse.setText("Reverse back to start");
        reverse.setChecked(prefs.getBoolean("reverse", true));
        root.addView(reverse);
        EditText pause = field(activity, "Pause at end (seconds)", Float.toString(prefs.getFloat("pause", 0.3f)));
        EditText cycles = field(activity, "Cycles (1–5)", Integer.toString(prefs.getInt("cycles", 1)));
        root.addView(pause);
        root.addView(cycles);
        root.addView(label(activity, "Save here. During video recording, tap Auto Zoom to run the saved sequence."));

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Auto Zoom")
                .setView(root)
                .setNegativeButton("Close", (d, w) -> d.dismiss())
                .setPositiveButton("Save", null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                float a = parse(from), b = parse(to), seconds = parse(duration), hold = parse(pause);
                int count = Integer.parseInt(cycles.getText().toString().trim());
                if (!isFinite(a) || !isFinite(b) || !isFinite(seconds) || !isFinite(hold)
                        || a <= 0f || b <= 0f || seconds < 0.2f || seconds > 120f
                        || hold < 0f || hold > 30f || count < 1 || count > 5)
                    throw new IllegalArgumentException("Check zoom values, duration, pause and cycle count (1–5).");
                a = clamp(a, min, max);
                b = clamp(b, min, max);
                prefs.edit().putFloat("from", a).putFloat("to", b)
                        .putFloat("duration", seconds).putFloat("pause", hold)
                        .putInt("curve", curve.getSelectedItemPosition())
                        .putBoolean("reverse", reverse.isChecked()).putInt("cycles", count).apply();
                Toast.makeText(activity, "Auto Zoom preferences saved.", Toast.LENGTH_SHORT).show();
                dialog.dismiss();
            } catch (Exception ex) {
                Toast.makeText(activity, "Check settings: " + ex.getMessage(), Toast.LENGTH_LONG).show();
            }
        }));
        dialog.show();
    }

    public static boolean shouldUseRenderer(Activity activity) {
        SharedPreferences p = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        return p.contains("from") && p.contains("to");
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
        SharedPreferences p = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        if (!p.contains("from") || !p.contains("to")) {
            Toast.makeText(activity, "Save Auto Zoom preferences before recording.", Toast.LENGTH_LONG).show();
            return;
        }
        Config c = new Config();
        c.from = p.getFloat("from", preview.getMinZoomRatio());
        c.to = p.getFloat("to", Math.min(3f, preview.getMaxZoomRatio()));
        c.duration = p.getFloat("duration", 5f);
        c.pause = p.getFloat("pause", 0.3f);
        c.curve = p.getInt("curve", 0);
        c.reverse = p.getBoolean("reverse", true);
        c.cycles = p.getInt("cycles", 1);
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

    private static float parse(EditText e) {
        return Float.parseFloat(e.getText().toString().trim());
    }

    private static int dp(Activity a, int n) {
        return (int)(n * a.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static boolean isFinite(float value) {
        return !Float.isNaN(value) && !Float.isInfinite(value);
    }

    private static float interpolate(float from, float to, float t, int curve) {
        float x = clamp(t, 0f, 1f);
        switch (curve) {
            case 1: { // Match the HTML reference's cubic ease-in-out mapped through optical zoom.
                float eased = x < 0.5f ? 4f * x * x * x :
                        1f - (float)Math.pow(-2f * x + 2f, 3.0) / 2f;
                return from * (float)Math.pow(to / from, eased);
            }
            case 2: x = x * x; break; // Ease In
            case 3: x = 1f - (1f - x) * (1f - x); break; // Ease Out
            case 4: return from * (float)Math.pow(to / from, x); // Optical / logarithmic
            case 5: { // Match HTML reference: fast start, then settle.
                float eased = 1f - (float)Math.pow(1f - x, 4.0);
                return from * (float)Math.pow(to / from, eased);
            }
            default: break; // Linear
        }
        return from + (to - from) * x;
    }

    private static void start(Activity activity, Preview preview, Config c) {
        stop();
        if (!preview.setAutoZoomRatio(c.from)) {
            Toast.makeText(activity, "Unable to set camera zoom.", Toast.LENGTH_LONG).show();
            return;
        }
        activePreview = preview;
        running = true;
        Toast.makeText(activity, "Auto Zoom started.", Toast.LENGTH_SHORT).show();
        final long beganNanos = System.nanoTime();
        final long legMs = Math.max(1L, (long)(c.duration * 1000f));
        final long pauseMs = (long)(c.pause * 1000f);
        final long passMs = legMs + pauseMs + (c.reverse ? legMs : 0L);
        final long totalMs = passMs * c.cycles;

        frameCallback = frameTimeNanos -> {
            if (!running || activePreview == null) return;
            // Use Choreographer's frame timestamp, matching the HTML RAF elapsed-time clock.\n            long elapsed = Math.max(0L, (frameTimeNanos - beganNanos) / 1000000L);
            if (elapsed >= totalMs) {
                activePreview.setAutoZoomRatio(c.reverse ? c.from : c.to);
                Toast.makeText(activity, "Auto Zoom complete.", Toast.LENGTH_SHORT).show();
                stop();
                return;
            }
            long within = elapsed % passMs;
            float ratio;
            if (within < legMs) {
                ratio = interpolate(c.from, c.to, within / (float)legMs, c.curve);
            } else if (within < legMs + pauseMs) {
                ratio = c.to;
            } else if (c.reverse) {
                ratio = interpolate(c.to, c.from,
                        (within - legMs - pauseMs) / (float)legMs, c.curve);
            } else {
                ratio = c.to;
            }
            activePreview.setAutoZoomRatio(ratio);
            Choreographer.getInstance().postFrameCallback(frameCallback);
        };
        Choreographer.getInstance().postFrameCallback(frameCallback);
    }

    public static void stop() {
        running = false;
        if (frameCallback != null) Choreographer.getInstance().removeFrameCallback(frameCallback);
        frameCallback = null;
        activePreview = null;
    }
}
