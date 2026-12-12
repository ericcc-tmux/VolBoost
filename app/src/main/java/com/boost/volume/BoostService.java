package com.boost.volume;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.LoudnessEnhancer;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import java.util.HashMap;
import java.util.Map;

/**
 * Keeps the boost alive in the background.
 *
 * How it boosts other apps' sound:
 *  1. A LoudnessEnhancer on audio session 0 (the phone's global output mix).
 *     Works on most phones; it has a built-in limiter, so huge gain = loud, not just clipped.
 *  2. If that fails, a DynamicsProcessing effect on session 0 (Android 9+).
 *  3. Extra: players that announce their audio session (Spotify, many music
 *     and video apps) get their own LoudnessEnhancer too.
 */
public class BoostService extends Service {

    public static final String ACTION_START = "com.boost.volume.START";
    public static final String ACTION_UPDATE = "com.boost.volume.UPDATE";
    public static final String ACTION_STOP = "com.boost.volume.STOP";

    public static final String PREFS = "boost";
    public static final String KEY_GAIN_MB = "gain_mb";   // millibels, 100 mB = 1 dB
    public static final String KEY_RUNNING = "running";

    private static final String TAG = "VolumeBooster";
    private static final String CHANNEL = "boost";
    private static final int NOTIF_ID = 1;

    public static volatile boolean running = false;
    public static volatile String engine = "";

    private LoudnessEnhancer globalLe;
    private DynamicsProcessing globalDp;
    private final Map<Integer, LoudnessEnhancer> sessions = new HashMap<>();
    private int gainMb = 0;
    private boolean receiverOn = false;

    private final BroadcastReceiver sessionRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            int sid = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1);
            if (sid <= 0) return;
            if (AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION.equals(i.getAction())) {
                attachSession(sid);
            } else {
                LoudnessEnhancer le = sessions.remove(sid);
                if (le != null) le.release();
            }
        }
    };

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            prefs().edit().putBoolean(KEY_RUNNING, false).apply();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        gainMb = prefs().getInt(KEY_GAIN_MB, 1000);
        goForeground();

        if (globalLe == null && globalDp == null) setUpGlobal();
        if (!receiverOn) registerSessionReceiver();

        applyGain();
        running = true;
        prefs().edit().putBoolean(KEY_RUNNING, true).apply();
        return START_STICKY;
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private void setUpGlobal() {
        try {
            globalLe = new LoudnessEnhancer(0);
            globalLe.setTargetGain(gainMb);
            globalLe.setEnabled(true);
            engine = "Loudness enhancer (whole phone)";
            return;
        } catch (Throwable t) {
            Log.w(TAG, "Global LoudnessEnhancer failed", t);
            globalLe = null;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                globalDp = new DynamicsProcessing(1000, 0, null);
                globalDp.setInputGainAllChannelsTo(gainMb / 100f);
                globalDp.setEnabled(true);
                engine = "Dynamics processing (whole phone)";
                return;
            } catch (Throwable t) {
                Log.w(TAG, "Global DynamicsProcessing failed", t);
                globalDp = null;
            }
        }
        engine = "Per-app only (this phone blocks whole-phone boost)";
    }

    private void attachSession(int sid) {
        if (sessions.containsKey(sid)) return;
        try {
            LoudnessEnhancer le = new LoudnessEnhancer(sid);
            le.setTargetGain(gainMb);
            le.setEnabled(true);
            sessions.put(sid, le);
        } catch (Throwable t) {
            Log.w(TAG, "Session " + sid + " failed", t);
        }
    }

    private void registerSessionReceiver() {
        IntentFilter f = new IntentFilter();
        f.addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION);
        f.addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(sessionRx, f, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(sessionRx, f);
        }
        receiverOn = true;
    }

    private void applyGain() {
        try {
            if (globalLe != null) globalLe.setTargetGain(gainMb);
            if (globalDp != null) globalDp.setInputGainAllChannelsTo(gainMb / 100f);
        } catch (Throwable t) {
            Log.w(TAG, "applyGain global", t);
        }
        // Per-session boosts stack on top of the global one, so keep them gentler
        // when the global boost is already working.
        int sessionGain = (globalLe != null || globalDp != null) ? 0 : gainMb;
        for (LoudnessEnhancer le : sessions.values()) {
            try { le.setTargetGain(sessionGain); } catch (Throwable ignored) { }
        }
        updateNotification();
    }

    private Notification buildNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL, "Boost running", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, BoostService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_boost)
                .setContentTitle("Boost on: " + Boost.label(gainMb))
                .setContentText("Tap to change the boost")
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Turn off", stop).build())
                .build();
    }

    private void goForeground() {
        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private void updateNotification() {
        try {
            getSystemService(NotificationManager.class).notify(NOTIF_ID, buildNotification());
        } catch (Throwable ignored) { }
    }

    @Override
    public void onDestroy() {
        running = false;
        if (receiverOn) {
            try { unregisterReceiver(sessionRx); } catch (Throwable ignored) { }
            receiverOn = false;
        }
        if (globalLe != null) { globalLe.release(); globalLe = null; }
        if (globalDp != null) { globalDp.release(); globalDp = null; }
        for (LoudnessEnhancer le : sessions.values()) le.release();
        sessions.clear();
        super.onDestroy();
    }
}
