package com.muhammad.freebuds;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Resumes live battery tracking after a phone reboot or an app update,
 * but only if the user had live tracking switched on. Without this the
 * widget silently goes stale after a reboot until the app is reopened.
 */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        boolean enabled = ctx.getSharedPreferences(FreeBudsWidget.PREFS,
                Context.MODE_PRIVATE).getBoolean("live_enabled", false);
        if (!enabled) return;
        try {
            ctx.startForegroundService(new Intent(ctx, LiveService.class)
                    .setAction(LiveService.ACTION_START));
        } catch (Exception ignored) {
            // If Android/Samsung blocks the background start, the widget's
            // refresh tap and opening the app still restart tracking.
        }
        FreeBudsWidget.refreshAll(ctx);
    }
}
