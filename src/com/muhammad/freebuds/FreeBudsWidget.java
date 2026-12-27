package com.muhammad.freebuds;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.bluetooth.BluetoothDevice;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.view.KeyEvent;
import android.view.View;
import android.widget.RemoteViews;

public class FreeBudsWidget extends AppWidgetProvider {
    public static final String PREFS = "freebuds";
    static final String A_PLAY = "com.muhammad.freebuds.PLAY_PAUSE";
    static final String A_NEXT = "com.muhammad.freebuds.NEXT";
    static final String A_PREV = "com.muhammad.freebuds.PREV";
    static final String A_VUP = "com.muhammad.freebuds.VOL_UP";
    static final String A_VDN = "com.muhammad.freebuds.VOL_DOWN";
    static final String A_REF = "com.muhammad.freebuds.REFRESH";

    @Override public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) update(ctx, mgr, id, false);
    }

    @Override public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        String a = intent.getAction();
        if (a == null) return;
        if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(a)) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putLong("case_open_until", System.currentTimeMillis() + 120000)
                    .apply();
            // Nudge live tracking if the user enabled it
            if (ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getBoolean("live_enabled", false)) {
                try {
                    ctx.startForegroundService(
                            new Intent(ctx, LiveService.class)
                                    .setAction(LiveService.ACTION_START));
                } catch (Exception ignored) {}
            }
        } else if (A_PLAY.equals(a)) {
            mediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
        } else if (A_NEXT.equals(a)) {
            mediaKey(ctx, KeyEvent.KEYCODE_MEDIA_NEXT);
        } else if (A_PREV.equals(a)) {
            mediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS);
        } else if (A_VUP.equals(a)) {
            volume(ctx, AudioManager.ADJUST_RAISE);
        } else if (A_VDN.equals(a)) {
            volume(ctx, AudioManager.ADJUST_LOWER);
        } else if (A_REF.equals(a)) {
            try {
                ctx.startForegroundService(
                        new Intent(ctx, LiveService.class)
                                .setAction(LiveService.ACTION_START));
            } catch (Exception ignored) {}
        }
        refreshAll(ctx);
    }

    public static void refreshAll(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, FreeBudsWidget.class));
        for (int id : ids) update(ctx, mgr, id, false);
        int[] smallIds = mgr.getAppWidgetIds(
                new ComponentName(ctx, FreeBudsWidgetSmall.class));
        for (int id : smallIds) update(ctx, mgr, id, true);
    }

    /**
     * Which rings to show: [left, right, case].
     * Only the connected (out-of-case) side is shown; when both buds are in
     * the case and connected, the case is open, so both buds + case show.
     * The case ring otherwise shows briefly after connecting (case just
     * opened), or always if the user turned that on in the app.
     */
    public static boolean[] visibleRings(SharedPreferences p) {
        boolean connected = p.getBoolean("connected", false);
        if (!connected) return new boolean[]{false, false, false};
        boolean wearKnown = p.getBoolean("wearKnown", false);
        boolean leftIn = wearKnown ? p.getBoolean("leftInCase", false)
                : p.getBoolean("leftCharging", false);
        boolean rightIn = wearKnown ? p.getBoolean("rightInCase", false)
                : p.getBoolean("rightCharging", false);
        boolean leftValid = p.getInt("left", -1) >= 0;
        boolean rightValid = p.getInt("right", -1) >= 0;
        boolean caseValid = p.getInt("case", -1) >= 0;

        boolean showLeft = leftValid && !leftIn;
        boolean showRight = rightValid && !rightIn;
        boolean bothIn = leftIn && rightIn;
        if (bothIn) { // case open, buds inside
            showLeft = leftValid;
            showRight = rightValid;
        }
        boolean caseOpen = bothIn
                || System.currentTimeMillis() < p.getLong("case_open_until", 0);
        boolean showCase = caseValid
                && (caseOpen || p.getBoolean("alwaysShowCase", false));
        return new boolean[]{showLeft, showRight, showCase};
    }

    private static String liveAgo(SharedPreferences p) {
        long at = p.getLong("live_at", 0);
        if (at <= 0) return "";
        long secs = (System.currentTimeMillis() - at) / 1000;
        if (secs < 90) return "live";
        if (secs < 3600) return "live " + (secs / 60) + "m ago";
        return "live " + (secs / 3600) + "h ago";
    }

    static void update(Context ctx, AppWidgetManager mgr, int id, boolean small) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean connected = p.getBoolean("connected", false);
        boolean[] show = visibleRings(p);
        boolean anyShown = show[0] || show[1] || show[2];

        RemoteViews v = new RemoteViews(ctx.getPackageName(),
                small ? R.layout.widget_freebuds_small : R.layout.widget_freebuds);
        v.setTextViewText(R.id.status, connected
                ? "● Connected · " + liveAgo(p)
                : (p.getBoolean("live_enabled", false)
                        ? "Disconnected" : "Tap ↻ to start live"));

        v.setViewVisibility(R.id.ring_left, show[0] ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.ring_right, show[1] ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.ring_case, show[2] ? View.VISIBLE : View.GONE);
        if (show[0]) {
            v.setImageViewBitmap(R.id.ring_left, RingBitmap.draw(
                    RingBitmap.KIND_LEFT, p.getInt("left", -1),
                    p.getBoolean("leftCharging", false), "Left", small ? 150 : 220, small ? 170 : 250));
        }
        if (show[1]) {
            v.setImageViewBitmap(R.id.ring_right, RingBitmap.draw(
                    RingBitmap.KIND_RIGHT, p.getInt("right", -1),
                    p.getBoolean("rightCharging", false), "Right", small ? 150 : 220, small ? 170 : 250));
        }
        if (show[2]) {
            v.setImageViewBitmap(R.id.ring_case, RingBitmap.draw(
                    RingBitmap.KIND_CASE, p.getInt("case", -1),
                    p.getBoolean("caseCharging", false), "Case", small ? 150 : 220, small ? 170 : 250));
        }
        v.setViewVisibility(R.id.empty_text, anyShown ? View.GONE : View.VISIBLE);
        if (!anyShown) {
            v.setTextViewText(R.id.empty_text, connected
                    ? "Reading battery…"
                    : "Buds disconnected\nOpen the case or take a bud out");
        }


        v.setOnClickPendingIntent(R.id.btn_refresh, action(ctx, A_REF));
        PendingIntent openPi = PendingIntent.getActivity(ctx, 99,
                new Intent(ctx, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.title, openPi);
        v.setOnClickPendingIntent(R.id.rings_row, openPi);

        mgr.updateAppWidget(id, v);
    }

    private static PendingIntent action(Context ctx, String a) {
        Intent i = new Intent(ctx, FreeBudsWidget.class).setAction(a);
        return PendingIntent.getBroadcast(ctx, a.hashCode(), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void mediaKey(Context ctx, int code) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    private void volume(Context ctx, int dir) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI);
    }
}
