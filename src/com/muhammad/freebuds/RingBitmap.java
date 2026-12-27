package com.muhammad.freebuds;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Draws one battery ring: a circular progress arc around an earbud / case
 * icon, with the percentage inside the ring and a label underneath.
 * Used by both the home-screen widget (RemoteViews bitmap) and the app.
 */
public class RingBitmap {
    public static final int KIND_LEFT = 0;
    public static final int KIND_RIGHT = 1;
    public static final int KIND_CASE = 2;

    public static Bitmap draw(int kind, int pct, boolean charging, String label,
                              int w, int h) {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);

        float cx = w / 2f;
        float ringR = Math.min(w, h * 0.82f) / 2f - w * 0.055f;
        float cy = ringR + w * 0.055f;
        float stroke = Math.max(8f, w * 0.062f);

        Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(stroke);
        track.setColor(Color.parseColor("#E7EAF0"));
        c.drawCircle(cx, cy, ringR, track);

        int shown = Math.max(0, Math.min(100, pct));
        Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(stroke);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setColor(shown <= 20 ? Color.parseColor("#FF453A")
                : shown <= 40 ? Color.parseColor("#FF9F0A")
                : Color.parseColor("#2FBF71"));
        RectF oval = new RectF(cx - ringR, cy - ringR, cx + ringR, cy + ringR);
        c.drawArc(oval, -90f, shown * 3.6f, false, arc);

        // Icon in the middle of the ring
        Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
        icon.setColor(Color.parseColor("#C9D6F2"));
        icon.setStyle(Paint.Style.FILL);
        float s = ringR / 52f; // scale unit
        if (kind == KIND_CASE) {
            RectF body = new RectF(cx - 26 * s, cy - 30 * s, cx + 26 * s, cy + 12 * s);
            c.drawRoundRect(body, 14 * s, 14 * s, icon);
            Paint lid = new Paint(Paint.ANTI_ALIAS_FLAG);
            lid.setColor(Color.parseColor("#FFFFFF"));
            lid.setStrokeWidth(3 * s);
            c.drawLine(cx - 26 * s, cy - 12 * s, cx + 26 * s, cy - 12 * s, lid);
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(Color.parseColor("#2FBF71"));
            c.drawCircle(cx, cy + 2 * s, 3.2f * s, dot);
        } else {
            float dir = kind == KIND_LEFT ? 1f : -1f;
            // Bud head
            c.drawCircle(cx - dir * 6 * s, cy - 20 * s, 17 * s, icon);
            // Stem going down and slightly outward
            Path stem = new Path();
            float topX = cx + dir * 2 * s;
            float botX = cx + dir * 10 * s;
            stem.moveTo(topX - 7 * s, cy - 14 * s);
            stem.lineTo(topX + 7 * s, cy - 14 * s);
            stem.lineTo(botX + 6 * s, cy + 14 * s);
            stem.quadTo(botX, cy + 20 * s, botX - 6 * s, cy + 14 * s);
            stem.close();
            c.drawPath(stem, icon);
            // Ear tip shading
            Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
            shade.setColor(Color.parseColor("#A9BEE8"));
            c.drawCircle(cx - dir * 13 * s, cy - 22 * s, 7 * s, shade);
        }

        // Percentage inside the ring, under the icon
        Paint pctPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        pctPaint.setColor(Color.parseColor("#14161A"));
        pctPaint.setTextAlign(Paint.Align.CENTER);
        pctPaint.setFakeBoldText(true);
        pctPaint.setTextSize(w * 0.145f);
        c.drawText(pct >= 0 ? pct + "%" : "--%", cx, cy + ringR * 0.78f, pctPaint);

        if (charging) {
            Paint bolt = new Paint(Paint.ANTI_ALIAS_FLAG);
            bolt.setColor(Color.parseColor("#FFD60A"));
            bolt.setTextAlign(Paint.Align.CENTER);
            bolt.setTextSize(w * 0.13f);
            c.drawText("\u26A1", cx + ringR * 0.72f, cy - ringR * 0.62f, bolt);
        }

        // Label under the ring
        Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        labelPaint.setColor(Color.parseColor("#8A8F98"));
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTextSize(w * 0.105f);
        c.drawText(label, cx, h - h * 0.035f, labelPaint);

        return bmp;
    }
}
