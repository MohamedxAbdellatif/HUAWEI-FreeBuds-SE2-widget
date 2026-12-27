package com.muhammad.freebuds;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Samsung Galaxy Wearable style UI: light gray background, big white
 * rounded cards, pill rows and soft pastel icon circles.
 */
public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private TextView statusText;
    private ImageView ringLeft, ringRight, ringCase;
    private Button liveButton;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean suppressSpinner = true;

    private static final int INK = Color.parseColor("#14161A");
    private static final int GRAY = Color.parseColor("#8A8F98");
    private static final int BLUE = Color.parseColor("#3B7CFF");

    private static final String[] EQS = {"Default", "Bass boost", "Treble boost", "Voices"};
    private static final String[] GESTURES = {
            "Play / Pause", "Next track", "Previous track",
            "Voice assistant", "Off"};

    private final Runnable refresher = new Runnable() {
        @Override public void run() {
            refreshRings();
            handler.postDelayed(this, 2000);
        }
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences(FreeBudsWidget.PREFS, MODE_PRIVATE);

        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.POST_NOTIFICATIONS}, 1);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#F2F3F6"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(26), dp(18), dp(30));
        scroll.addView(root);

        root.addView(title("FreeBuds SE 2"));
        statusText = sub("");
        root.addView(statusText);

        // ---- Card: live battery rings
        LinearLayout batteryCard = card(root);
        LinearLayout rings = new LinearLayout(this);
        rings.setOrientation(LinearLayout.HORIZONTAL);
        ringLeft = ringView();
        ringRight = ringView();
        ringCase = ringView();
        rings.addView(ringLeft);
        rings.addView(ringRight);
        rings.addView(ringCase);
        batteryCard.addView(rings);

        liveButton = pillButton("", true);
        liveButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean enabled = prefs.getBoolean("live_enabled", false);
                Intent i = new Intent(MainActivity.this, LiveService.class)
                        .setAction(enabled ? LiveService.ACTION_STOP
                                : LiveService.ACTION_START);
                if (enabled) startService(i);
                else startForegroundService(i);
                handler.postDelayed(new Runnable() {
                    @Override public void run() { refreshRings(); }
                }, 600);
            }
        });
        batteryCard.addView(liveButton);
        batteryCard.addView(sub("Live tracking reads the buds directly over "
                + "Bluetooth and updates the widget as levels change. Only the "
                + "bud you're using is shown; the case ring appears when you "
                + "open the case. A small notification stays while it's on."));

        LinearLayout caseRow = iconRow("#FFE9C7", "◉", "Always show case ring");
        Switch alwaysCase = new Switch(this);
        alwaysCase.setChecked(prefs.getBoolean("alwaysShowCase", false));
        alwaysCase.setOnCheckedChangeListener(
                new android.widget.CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(
                            android.widget.CompoundButton b, boolean checked) {
                        prefs.edit().putBoolean("alwaysShowCase", checked).apply();
                        FreeBudsWidget.refreshAll(MainActivity.this);
                        refreshRings();
                    }
                });
        caseRow.addView(alwaysCase);
        batteryCard.addView(caseRow);

        // ---- Card: playback
        LinearLayout playCard = card(root);
        playCard.addView(iconRow("#E4DCFF", "♪", "Playback controls"));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(controlButton("Prev", KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        row.addView(controlButton("Play/Pause", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        row.addView(controlButton("Next", KeyEvent.KEYCODE_MEDIA_NEXT));
        playCard.addView(row);
        LinearLayout vrow = new LinearLayout(this);
        vrow.setOrientation(LinearLayout.HORIZONTAL);
        vrow.addView(volumeButton("Volume −", AudioManager.ADJUST_LOWER));
        vrow.addView(volumeButton("Volume +", AudioManager.ADJUST_RAISE));
        playCard.addView(vrow);

        // ---- Card: sound + gestures (written to the buds)
        LinearLayout soundCard = card(root);
        soundCard.addView(iconRow("#D9F2E4", "♫", "Sound quality and effects"));
        soundCard.addView(fieldLabel("Multi-EQ"));
        soundCard.addView(spinner(EQS, "eq", "Default", new SpinnerAction() {
            @Override public void onPick(String value) {
                startForegroundService(new Intent(MainActivity.this, LiveService.class)
                        .setAction(LiveService.ACTION_SET_EQ)
                        .putExtra("eq_id", LiveService.eqId(value)));
                Toast.makeText(MainActivity.this, "EQ: " + value, Toast.LENGTH_SHORT).show();
            }
        }));
        soundCard.addView(iconRow("#D6F0EE", "✋", "Earbud controls"));
        soundCard.addView(fieldLabel("Double-tap — left bud"));
        soundCard.addView(spinner(GESTURES, "leftGesture", "Play / Pause",
                new SpinnerAction() {
                    @Override public void onPick(String value) { sendGesture(1, value); }
                }));
        soundCard.addView(fieldLabel("Double-tap — right bud"));
        soundCard.addView(spinner(GESTURES, "rightGesture", "Next track",
                new SpinnerAction() {
                    @Override public void onPick(String value) { sendGesture(2, value); }
                }));

        // ---- Card: find + manual fallback
        LinearLayout moreCard = card(root);
        LinearLayout findRow = iconRow("#F3DCFF", "◎", "Find my earbuds");
        findRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAiLife(); }
        });
        moreCard.addView(findRow);
        moreCard.addView(iconRow("#FFE9C7", "⚙", "Manual fallback"));
        moreCard.addView(sub("Only needed if live reading ever fails — "
                + "drag to the levels AI Life shows."));
        addSlider(moreCard, "Left bud", "left");
        addSlider(moreCard, "Right bud", "right");
        addSlider(moreCard, "Charging case", "case");

        root.addView(sub("\nWidget: long-press your home screen → Widgets → "
                + "FreeBuds SE 2 Widget → drag out the 4×2 widget, or the "
                + "compact 4×1 one. For reliable background updates on Samsung, "
                + "set this app's battery to Unrestricted in Settings → Apps → "
                + "FreeBuds SE 2 Widget → Battery."));

        setContentView(scroll);

        if (!prefs.contains("live_enabled") || prefs.getBoolean("live_enabled", false)) {
            try {
                startForegroundService(new Intent(this, LiveService.class)
                        .setAction(LiveService.ACTION_START));
            } catch (Exception ignored) {}
        }
        handler.postDelayed(new Runnable() {
            @Override public void run() { suppressSpinner = false; }
        }, 800);
    }

    @Override protected void onResume() {
        super.onResume();
        handler.post(refresher);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(refresher);
        super.onPause();
    }

    // ------------------------------------------------------------ UI helpers

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp((int) radiusDp));
        return d;
    }

    private LinearLayout card(LinearLayout root) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(rounded(Color.WHITE, 28));
        c.setPadding(dp(20), dp(18), dp(20), dp(18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(14), 0, 0);
        c.setLayoutParams(lp);
        root.addView(c);
        return c;
    }

    /** Pill row with a soft pastel icon circle, like Galaxy Wearable. */
    private LinearLayout iconRow(String pastel, String glyph, String label) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        TextView icon = new TextView(this);
        icon.setText(glyph);
        icon.setTextSize(17);
        icon.setTextColor(INK);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(rounded(Color.parseColor(pastel), 999));
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        row.addView(icon);
        TextView text = new TextView(this);
        text.setText(label);
        text.setTextSize(16);
        text.setTextColor(INK);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(14), 0, 0, 0);
        text.setLayoutParams(lp);
        row.addView(text);
        return row;
    }

    private Button pillButton(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(primary ? Color.WHITE : INK);
        b.setBackground(rounded(primary ? BLUE : Color.parseColor("#EEF1F6"), 999));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        lp.setMargins(0, dp(10), 0, dp(6));
        b.setLayoutParams(lp);
        return b;
    }

    private ImageView ringView() {
        ImageView iv = new ImageView(this);
        iv.setLayoutParams(new LinearLayout.LayoutParams(0, dp(150), 1f));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return iv;
    }

    private TextView title(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(27);
        t.setTextColor(INK);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }

    private TextView fieldLabel(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(GRAY);
        t.setPadding(dp(56), dp(10), 0, dp(2));
        return t;
    }

    private TextView sub(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(13.5f);
        t.setTextColor(GRAY);
        t.setLineSpacing(0, 1.25f);
        t.setPadding(0, dp(6), 0, dp(6));
        return t;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------ behavior

    private void sendGesture(int side, String value) {
        startForegroundService(new Intent(this, LiveService.class)
                .setAction(LiveService.ACTION_SET_GESTURE)
                .putExtra("side", side)
                .putExtra("code", LiveService.gestureCode(value)));
        Toast.makeText(this, "Gesture saved to buds", Toast.LENGTH_SHORT).show();
    }

    private void refreshRings() {
        boolean connected = prefs.getBoolean("connected", false);
        boolean live = prefs.getBoolean("live_enabled", false);
        boolean[] show = FreeBudsWidget.visibleRings(prefs);
        ringLeft.setVisibility(show[0] ? View.VISIBLE : View.GONE);
        ringRight.setVisibility(show[1] ? View.VISIBLE : View.GONE);
        ringCase.setVisibility(show[2] ? View.VISIBLE : View.GONE);
        if (show[0]) ringLeft.setImageBitmap(RingBitmap.draw(RingBitmap.KIND_LEFT,
                prefs.getInt("left", -1), prefs.getBoolean("leftCharging", false),
                "Left", 280, 315));
        if (show[1]) ringRight.setImageBitmap(RingBitmap.draw(RingBitmap.KIND_RIGHT,
                prefs.getInt("right", -1), prefs.getBoolean("rightCharging", false),
                "Right", 280, 315));
        if (show[2]) ringCase.setImageBitmap(RingBitmap.draw(RingBitmap.KIND_CASE,
                prefs.getInt("case", -1), prefs.getBoolean("caseCharging", false),
                "Case", 280, 315));
        statusText.setText(connected
                ? "● Connected — live battery"
                : live ? "Disconnected — open the case or take a bud out"
                       : "Live tracking is off");
        liveButton.setText(live ? "Stop live tracking" : "Start live tracking");
    }

    private void openAiLife() {
        String[] pkgs = {"com.huawei.phoneservice", "com.huawei.smarthome"};
        for (String pkg : pkgs) {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) { startActivity(i); return; }
        }
        Toast.makeText(this,
                "AI Life not found — install Huawei AI Life to use Find.",
                Toast.LENGTH_LONG).show();
    }

    private interface SpinnerAction { void onPick(String value); }

    private Spinner spinner(final String[] items, final String key, String fallback,
                            final SpinnerAction action) {
        Spinner sp = new Spinner(this);
        sp.setAdapter(new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_dropdown_item, items));
        sp.setBackground(rounded(Color.parseColor("#F2F3F6"), 16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        lp.setMargins(dp(56), dp(4), 0, dp(8));
        sp.setLayoutParams(lp);
        sp.setPadding(dp(14), 0, dp(10), 0);
        String current = prefs.getString(key, fallback);
        for (int i = 0; i < items.length; i++) {
            if (items[i].equals(current)) sp.setSelection(i);
        }
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view,
                                                 int pos, long id) {
                prefs.edit().putString(key, items[pos]).apply();
                FreeBudsWidget.refreshAll(MainActivity.this);
                if (!suppressSpinner && action != null) action.onPick(items[pos]);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        return sp;
    }

    private void addSlider(LinearLayout root, final String label, final String key) {
        final TextView tv = sub("");
        final SeekBar bar = new SeekBar(this);
        bar.setMax(100);
        int cur = prefs.getInt(key, -1);
        bar.setProgress(cur >= 0 ? cur : 0);
        tv.setText(cur >= 0 ? label + ": " + cur + "%" : label + ": not set");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (!fromUser) return;
                tv.setText(label + ": " + p + "%");
                prefs.edit().putInt(key, p)
                        .putLong("synced_at", System.currentTimeMillis()).apply();
                FreeBudsWidget.refreshAll(MainActivity.this);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(tv);
        root.addView(bar);
    }

    private Button controlButton(String label, final int keyCode) {
        Button b = pillButton(label, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, dp(48), 1f);
        lp.setMargins(dp(4), dp(6), dp(4), dp(4));
        b.setLayoutParams(lp);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am == null) return;
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
            }
        });
        return b;
    }

    private Button volumeButton(String label, final int dir) {
        Button b = pillButton(label, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, dp(48), 1f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(6));
        b.setLayoutParams(lp);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir,
                            AudioManager.FLAG_SHOW_UI);
                }
            }
        });
        return b;
    }
}
