package com.muhammad.freebuds;

import android.appwidget.AppWidgetManager;
import android.content.Context;

/** Compact 4x1 version of the FreeBuds battery ring widget. */
public class FreeBudsWidgetSmall extends FreeBudsWidget {
    @Override public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) update(ctx, mgr, id, true);
    }
}
