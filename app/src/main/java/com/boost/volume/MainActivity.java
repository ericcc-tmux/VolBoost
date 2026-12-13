package com.boost.volume;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

public class MainActivity extends Activity {

    private static final int BG = 0xFF0E0E12;
    private static final int PANEL = 0xFF1B1B22;
    private static final int TEXT = 0xFFF2F2F5;
    private static final int MUTED = 0xFF9A9AA6;
    private static final int YELLOW = 0xFFFFC531;
    private static final int RED = 0xFFFF3D2E;

    private SharedPreferences prefs;
    private SeekBar slider;
    private TextView bigDb, percentText, engineText, warnText;
    private Button power;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Runnable pendingSend;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences(BoostService.PREFS, MODE_PRIVATE);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        setContentView(buildUi());

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        // The engine name is filled in a moment after the service starts.
        ui.postDelayed(this::refresh, 500);
    }

    // ---------- UI ----------

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        return t;
    }

    private GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private Button button(String label, int bg, int fg) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextSize(16);
        btn.setTextColor(fg);
        btn.setBackground(round(bg, 14));
        btn.setStateListAnimator(null);
        btn.setMinHeight(dp(52));
        return btn;
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(28), dp(20), dp(28));
        scroll.addView(col);

        col.addView(text("Volume Booster", 28, TEXT, true));
        TextView sub = text("Boosts everything your phone plays: speaker, headphones and Bluetooth.", 15, MUTED, false);
        sub.setPadding(0, dp(4), 0, dp(20));
        col.addView(sub);

        // Big readout panel
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setBackground(round(PANEL, 22));
        panel.setPadding(dp(16), dp(24), dp(16), dp(20));
        col.addView(panel);

        bigDb = text("+0 dB", 72, YELLOW, true);
        bigDb.setGravity(Gravity.CENTER);
        panel.addView(bigDb);
        percentText = text("100%", 18, TEXT, false);
        percentText.setGravity(Gravity.CENTER);
        panel.addView(percentText);

        slider = new SeekBar(this);
        slider.setMax(Boost.MAX_MB / 50);   // 0.5 dB steps (640 steps)
        slider.setProgress(prefs.getInt(BoostService.KEY_GAIN_MB, 1000) / 50);
        slider.setScaleY(2.2f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(64));
        lp.topMargin = dp(18);
        panel.addView(slider, lp);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (user) setGain(p * 50, false);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { setGain(s.getProgress() * 50, true); }
        });

        LinearLayout scale = new LinearLayout(this);
        String[] marks = {"0", "+80", "+160", "+240", "+320 dB"};
        for (int i = 0; i < marks.length; i++) {
            TextView m = text(marks[i], 12, MUTED, false);
            m.setGravity(i == 0 ? Gravity.START : i == marks.length - 1 ? Gravity.END : Gravity.CENTER);
            scale.addView(m, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        panel.addView(scale, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // Presets
        LinearLayout presets = new LinearLayout(this);
        presets.setPadding(0, dp(14), 0, 0);
        int[] presetDb = {0, 40, 80, 160, 240, 320};
        for (int i = 0; i < presetDb.length; i++) {
            int db = presetDb[i];
            Button p = button(db == 320 ? "MAX" : "+" + db, PANEL, db >= 30 ? RED : TEXT);
            p.setTextSize(14);
            p.setOnClickListener(v -> {
                slider.setProgress(db * 100 / 50);
                setGain(db * 100, true);
            });
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, dp(52), 1);
            if (i > 0) pl.leftMargin = dp(6);
            presets.addView(p, pl);
        }
        col.addView(presets);

        // Power button
        power = button("Turn boost ON", YELLOW, BG);
        power.setTextSize(20);
        power.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        LinearLayout.LayoutParams pw = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(68));
        pw.topMargin = dp(18);
        col.addView(power, pw);
        power.setOnClickListener(v -> toggle());

        Button maxVol = button("Set phone volume to max", PANEL, TEXT);
        LinearLayout.LayoutParams mv = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        mv.topMargin = dp(10);
        col.addView(maxVol, mv);
        maxVol.setOnClickListener(v -> {
            AudioManager am = getSystemService(AudioManager.class);
            am.setStreamVolume(AudioManager.STREAM_MUSIC,
                    am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), AudioManager.FLAG_SHOW_UI);
        });

        engineText = text("", 13, MUTED, false);
        engineText.setPadding(0, dp(16), 0, 0);
        col.addView(engineText);

        warnText = text("", 14, RED, false);
        warnText.setPadding(0, dp(10), 0, 0);
        col.addView(warnText);

        TextView foot = text("Turn the boost down before putting headphones on. "
                + "Very high boost can damage phone speakers and your hearing quickly.", 13, MUTED, false);
        foot.setPadding(0, dp(14), 0, 0);
        col.addView(foot);

        return scroll;
    }

    // ---------- Logic ----------

    private void setGain(int mb, boolean now) {
        prefs.edit().putInt(BoostService.KEY_GAIN_MB, mb).apply();
        showGain(mb);
        if (!BoostService.running) return;
        // Don't flood the service while dragging: send at most ~12 times a second.
        if (pendingSend != null) ui.removeCallbacks(pendingSend);
        pendingSend = () -> startService(new Intent(this, BoostService.class)
                .setAction(BoostService.ACTION_UPDATE));
        ui.postDelayed(pendingSend, now ? 0 : 80);
    }

    private void showGain(int mb) {
        bigDb.setText(String.format(Locale.US, "+%s dB",
                mb % 100 == 0 ? String.valueOf(mb / 100) : String.format(Locale.US, "%.1f", mb / 100f)));
        percentText.setText(String.format(Locale.US, "%,d%% signal", Boost.percent(mb)));
        boolean danger = mb > Boost.DANGER_MB;
        int c = danger ? RED : YELLOW;
        bigDb.setTextColor(c);
        slider.setProgressTintList(ColorStateList.valueOf(c));
        slider.setThumbTintList(ColorStateList.valueOf(c));
        slider.setProgressBackgroundTintList(ColorStateList.valueOf(Color.argb(80, 255, 255, 255)));
        warnText.setText(danger
                ? "Extreme boost: expect distortion. Keep it short and not too close to your ears."
                : "");
    }

    private void toggle() {
        Intent i = new Intent(this, BoostService.class);
        if (BoostService.running) {
            startService(i.setAction(BoostService.ACTION_STOP));
            BoostService.running = false;
        } else {
            startForegroundService(i.setAction(BoostService.ACTION_START));
            BoostService.running = true;
        }
        refresh();
        ui.postDelayed(this::refresh, 500);
    }

    private void refresh() {
        showGain(prefs.getInt(BoostService.KEY_GAIN_MB, 1000));
        boolean on = BoostService.running;
        power.setText(on ? "Boost is ON  ·  tap to turn off" : "Turn boost ON");
        power.setBackground(round(on ? RED : YELLOW, 14));
        power.setTextColor(on ? Color.WHITE : BG);
        engineText.setText(on && !BoostService.engine.isEmpty()
                ? "Mode: " + BoostService.engine
                : "Off. The boost keeps working in the background once it's on.");
    }
}
