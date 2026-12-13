package net.sourceforge.opencamera;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import net.sourceforge.opencamera.preview.Preview;

/** Live Zoom trajectory runner. Mirrors the CreativeCam HTML zoom timeline. */
final class OfxcamLiveZoom {
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static Runnable frameTask;
    private static boolean running;
    private static long startMs;
    private static Preview activePreview;
    private static Config activeConfig;

    private static final class Config {
        float startZ, endZ, legSec, holdSec;
        int cycles;
        boolean cycle;
        String curve;
        float minZ, maxZ;
    }

    static void show(Activity activity, Preview preview) {
        if (preview == null || !preview.supportsZoom()) {
            Toast.makeText(activity, "Zoom is not supported by the active camera.", Toast.LENGTH_LONG).show();
            return;
        }
        float min = preview.getMinZoomRatio();
        float max = preview.getMaxZoomRatio();
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 16);
        root.setPadding(pad, pad, pad, pad);

        TextView range = new TextView(activity);
        range.setText(String.format(java.util.Locale.US,
                "Active camera range: %.2f× – %.2f×\nThe requested values are clamped to this range.", min, max));
        root.addView(range);

        EditText start = field(activity, "Start magnification (×)", "1.0");
        EditText end = field(activity, "End magnification (×)", "2.0");
        EditText duration = field(activity, "One-way duration (seconds)", "3.0");
        EditText cycles = field(activity, "Cycles (1–5)", "1");
        EditText hold = field(activity, "Peak hold (seconds)", "0.3");
        root.addView(start); root.addView(end); root.addView(duration);

        Spinner curve = spinner(activity, new String[]{"Linear", "Optical / Log", "Ease In-Out", "Fast Start → Settle"});
        root.addView(label(activity, "Zoom curve")); root.addView(curve);
        Spinner mode = spinner(activity, new String[]{"One-Way", "Cycle"});
        root.addView(label(activity, "Playback mode")); root.addView(mode);
        root.addView(cycles); root.addView(hold);

        TextView info = label(activity, running ? "Live zoom is running" : "Ready. Start video recording first, then start the zoom.");
        root.addView(info);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("ofx")
                .setView(root)
                .setNegativeButton("Close", (d, w) -> d.dismiss())
                .setNeutralButton(running ? "Stop" : "Start", null)
                .create();
        dialog.setOnShowListener(d -> {
            Button action = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            action.setText(running ? "Stop" : "Start");
            action.setOnClickListener(v -> {
                if (running) {
                    stop();
                    info.setText("Stopped. Camera remains at its current magnification.");
                    action.setText("Start");
                    return;
                }
                try {
                    Config c = new Config();
                    c.minZ = min; c.maxZ = max;
                    c.startZ = clamp(Float.parseFloat(start.getText().toString()), min, max);
                    c.endZ = clamp(Float.parseFloat(end.getText().toString()), min, max);
                    c.legSec = clamp(Float.parseFloat(duration.getText().toString()), 0.2f, 120f);
                    c.cycles = Math.round(clamp(Float.parseFloat(cycles.getText().toString()), 1f, 5f));
                    c.holdSec = clamp(Float.parseFloat(hold.getText().toString()), 0f, 30f);
                    c.cycle = mode.getSelectedItemPosition() == 1;
                    c.curve = new String[]{"linear", "optical", "easeInOut", "fastStart"}[curve.getSelectedItemPosition()];
                    if (c.startZ <= 0 || c.endZ <= 0) throw new IllegalArgumentException("Zoom values must be positive.");
                    start(activity, preview, c);
                    info.setText("Running · " + (c.cycle ? "Cycle" : "One-Way") + " · " + c.curve);
                    action.setText("Stop");
                } catch (Exception ex) {
                    Toast.makeText(activity, "Check the zoom settings: " + ex.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
        });
        dialog.show();
    }

    private static EditText field(Activity a, String hint, String value) {
        EditText e = new EditText(a); e.setSingleLine(true); e.setHint(hint); e.setText(value);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 48)));
        return e;
    }
    private static TextView label(Activity a, String value) {
        TextView t = new TextView(a); t.setText(value); t.setPadding(0, dp(a, 7), 0, dp(a, 3)); return t;
    }
    private static Spinner spinner(Activity a, String[] values) {
        Spinner s = new Spinner(a);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(a, android.R.layout.simple_spinner_item, values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(adapter);
        s.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 48)));
        return s;
    }
    private static int dp(Activity a, int n) { return (int)(n * a.getResources().getDisplayMetrics().density + 0.5f); }
    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

    private static void start(Activity activity, Preview preview, Config c) {
        stop();
        activePreview = preview; activeConfig = c; startMs = SystemClock.elapsedRealtime(); running = true;
        if (!preview.setOfxcamZoomRatio(c.startZ)) {
            running = false; Toast.makeText(activity, "Unable to set camera zoom.", Toast.LENGTH_LONG).show(); return;
        }
        frameTask = new Runnable() {
            @Override public void run() {
                if (!running || activePreview == null || activeConfig == null) return;
                float elapsed = (SystemClock.elapsedRealtime() - startMs) / 1000f;
                float total = c.cycle ? c.cycles * (c.legSec * 2f + c.holdSec) : c.legSec;
                if (elapsed >= total) {
                    float finalZoom = c.cycle ? c.startZ : c.endZ;
                    activePreview.setOfxcamZoomRatio(finalZoom);
                    running = false; frameTask = null;
                    return;
                }
                float z = evaluate(elapsed, c);
                activePreview.setOfxcamZoomRatio(clamp(z, c.minZ, c.maxZ));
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
        activeConfig = null;
    }

    private static float evaluate(float elapsed, Config c) {
        if (!c.cycle) return curve(c.startZ, c.endZ, clamp(elapsed / c.legSec, 0f, 1f), c.curve);
        float one = c.legSec * 2f + c.holdSec;
        float local = elapsed % one;
        if (local < c.legSec) return curve(c.startZ, c.endZ, local / c.legSec, c.curve);
        if (local < c.legSec + c.holdSec) return c.endZ;
        float t = (local - c.legSec - c.holdSec) / c.legSec;
        return curve(c.endZ, c.startZ, clamp(t, 0f, 1f), c.curve);
    }

    private static float curve(float from, float to, float t, String type) {
        float ct = clamp(t, 0f, 1f);
        if ("linear".equals(type)) return from + (to - from) * ct;
        if ("optical".equals(type)) return (float)(from * Math.pow(to / from, ct));
        if ("easeInOut".equals(type)) {
            float e = ct < 0.5f ? 4f * ct * ct * ct : 1f - (float)Math.pow(-2f * ct + 2f, 3) / 2f;
            return (float)(from * Math.pow(to / from, e));
        }
        if ("fastStart".equals(type)) {
            float e = 1f - (float)Math.pow(1f - ct, 4);
            return (float)(from * Math.pow(to / from, e));
        }
        return from + (to - from) * ct;
    }
}
