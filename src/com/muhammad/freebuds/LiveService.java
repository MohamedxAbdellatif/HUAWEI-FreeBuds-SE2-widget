package com.muhammad.freebuds;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.IBinder;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.UUID;

/**
 * Live battery reader for Huawei FreeBuds SE 2.
 *
 * Talks the Huawei SPP protocol (RFCOMM channel 1, as documented by the
 * OpenFreebuds project) directly to the buds:
 *   battery read/notify  cmd 01 08 / 01 27, param 2 = [left, right, case],
 *                        param 3 = charging flags
 *   wear state           cmd 2B 25, params 1/2 = worn L/R, 3/4 = in-case L/R
 *   EQ preset            read 2B 4A param 2, write 2B 49 param 1
 *   double-tap gestures  read 01 20, write 01 1F (param 1 = left, 2 = right)
 * Packets: 'Z' + length(2, BE) + 0x00 + cmd(2) + TLV params + CRC16-XMODEM.
 */
public class LiveService extends Service {
    public static final String ACTION_START = "com.muhammad.freebuds.LIVE_START";
    public static final String ACTION_STOP = "com.muhammad.freebuds.LIVE_STOP";
    public static final String ACTION_SET_EQ = "com.muhammad.freebuds.SET_EQ";
    public static final String ACTION_SET_GESTURE = "com.muhammad.freebuds.SET_GESTURE";

    private static final UUID SPP_UUID =
            UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final int NOTIF_ID = 42;
    private static final String CHANNEL = "freebuds_live";

    private volatile boolean running = false;
    private volatile BluetoothSocket socket;
    private volatile OutputStream out;
    private Thread worker;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_STOP.equals(action)) {
            running = false;
            closeSocket();
            prefs().edit().putBoolean("live_enabled", false)
                    .putBoolean("connected", false).apply();
            FreeBudsWidget.refreshAll(this);
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        prefs().edit().putBoolean("live_enabled", true).apply();
        startForeground(NOTIF_ID, buildNotification("Connecting to FreeBuds SE 2…"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);

        if (ACTION_SET_EQ.equals(action) && intent != null) {
            int id = intent.getIntExtra("eq_id", 1);
            prefs().edit().putInt("pending_eq", id).apply();
            sendPacket(0x2B, 0x49, new int[][]{{1, id}});
        }
        if (ACTION_SET_GESTURE.equals(action) && intent != null) {
            int side = intent.getIntExtra("side", 1);
            int code = intent.getIntExtra("code", 1);
            prefs().edit().putInt("pending_gesture_" + side, code).apply();
            sendPacket(0x01, 0x1F, new int[][]{{side, code}});
        }

        if (!running) {
            running = true;
            worker = new Thread(new Runnable() {
                @Override public void run() { loop(); }
            }, "freebuds-live");
            worker.start();
        }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        running = false;
        closeSocket();
        super.onDestroy();
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(FreeBudsWidget.PREFS, MODE_PRIVATE);
    }

    // ------------------------------------------------------------- main loop

    private void loop() {
        while (running) {
            try {
                BluetoothDevice device = findBuds();
                if (device == null) {
                    setStatus(false, "FreeBuds SE 2 not paired / Bluetooth off");
                    sleep(15000);
                    continue;
                }
                socket = connect(device);
                if (socket == null) {
                    setStatus(false, "Buds disconnected — open the case or take a bud out");
                    sleep(12000);
                    continue;
                }
                out = socket.getOutputStream();
                long now = System.currentTimeMillis();
                prefs().edit().putBoolean("connected", true)
                        .putLong("case_open_until", now + 120000).apply();
                notifyText("Connected — reading live battery");
                FreeBudsWidget.refreshAll(this);

                // Initial reads: battery, wear state, EQ, gestures
                sendRead(0x01, 0x08, new int[]{1, 2, 3});
                sendRead(0x2B, 0x25, new int[]{1, 2, 3, 4});
                sendRead(0x2B, 0x4A, new int[]{1, 2, 3});
                sendRead(0x01, 0x20, new int[]{1, 2});
                applyPending();

                Thread poller = startPoller();
                readLoop(socket.getInputStream());
                poller.interrupt();
            } catch (Exception e) {
                // fall through to reconnect
            } finally {
                closeSocket();
                out = null;
                if (running) {
                    setStatus(false, "Buds disconnected — open the case or take a bud out");
                }
            }
            sleep(8000);
        }
    }

    private Thread startPoller() {
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                while (running && socket != null && socket.isConnected()) {
                    try { Thread.sleep(45000); } catch (InterruptedException e) { return; }
                    sendRead(0x01, 0x08, new int[]{1, 2, 3});
                    sendRead(0x2B, 0x25, new int[]{1, 2, 3, 4});
                }
            }
        }, "freebuds-poll");
        t.start();
        return t;
    }

    private void setStatus(boolean connected, String text) {
        prefs().edit().putBoolean("connected", connected).apply();
        notifyText(text);
        FreeBudsWidget.refreshAll(this);
    }

    private BluetoothDevice findBuds() {
        try {
            BluetoothManager bm = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
            BluetoothAdapter adapter = bm != null ? bm.getAdapter() : null;
            if (adapter == null || !adapter.isEnabled()) return null;
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            BluetoothDevice fallback = null;
            for (BluetoothDevice d : bonded) {
                String name = d.getName();
                if (name == null) continue;
                String n = name.toLowerCase();
                if (n.contains("freebuds") && n.contains("se")) return d;
                if (n.contains("freebuds")) fallback = d;
            }
            return fallback;
        } catch (SecurityException e) {
            return null;
        }
    }

    private BluetoothSocket connect(BluetoothDevice device) {
        // 1) Standard SPP service record
        try {
            BluetoothSocket s = device.createRfcommSocketToServiceRecord(SPP_UUID);
            s.connect();
            return s;
        } catch (Exception ignored) {}
        // 2) Insecure SPP
        try {
            BluetoothSocket s = device.createInsecureRfcommSocketToServiceRecord(SPP_UUID);
            s.connect();
            return s;
        } catch (Exception ignored) {}
        // 3) Direct RFCOMM channel 1 (Huawei SPP port for SE 2)
        try {
            Method m = device.getClass().getMethod("createRfcommSocket", int.class);
            BluetoothSocket s = (BluetoothSocket) m.invoke(device, 1);
            s.connect();
            return s;
        } catch (Exception ignored) {}
        return null;
    }

    private void closeSocket() {
        try { if (socket != null) socket.close(); } catch (Exception ignored) {}
        socket = null;
    }

    private void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }

    // ------------------------------------------------------------- protocol

    private void applyPending() {
        SharedPreferences p = prefs();
        if (p.contains("pending_eq")) {
            sendPacket(0x2B, 0x49, new int[][]{{1, p.getInt("pending_eq", 1)}});
            p.edit().remove("pending_eq").apply();
        }
        for (int side = 1; side <= 2; side++) {
            String key = "pending_gesture_" + side;
            if (p.contains(key)) {
                sendPacket(0x01, 0x1F, new int[][]{{side, p.getInt(key, 1)}});
                p.edit().remove(key).apply();
            }
        }
    }

    private synchronized void sendRaw(byte[] packet) {
        try {
            if (out != null) {
                out.write(packet);
                out.flush();
            }
        } catch (Exception ignored) {}
    }

    private void sendRead(int cmdHi, int cmdLo, int[] paramTypes) {
        int[][] params = new int[paramTypes.length][];
        for (int i = 0; i < paramTypes.length; i++) {
            params[i] = new int[]{paramTypes[i], Integer.MIN_VALUE}; // empty value
        }
        sendRaw(buildPacket(cmdHi, cmdLo, params));
    }

    private void sendPacket(int cmdHi, int cmdLo, int[][] params) {
        sendRaw(buildPacket(cmdHi, cmdLo, params));
    }

    static byte[] buildPacket(int cmdHi, int cmdLo, int[][] params) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(cmdHi);
        body.write(cmdLo);
        for (int[] p : params) {
            body.write(p[0]);
            if (p[1] == Integer.MIN_VALUE) {
                body.write(0);
            } else {
                body.write(1);
                body.write(p[1] & 0xFF);
            }
        }
        byte[] b = body.toByteArray();
        ByteArrayOutputStream pkt = new ByteArrayOutputStream();
        pkt.write('Z');
        int len = b.length + 1;
        pkt.write((len >> 8) & 0xFF);
        pkt.write(len & 0xFF);
        pkt.write(0);
        pkt.write(b, 0, b.length);
        byte[] head = pkt.toByteArray();
        int crc = crc16Xmodem(head);
        pkt.write((crc >> 8) & 0xFF);
        pkt.write(crc & 0xFF);
        return pkt.toByteArray();
    }

    static int crc16Xmodem(byte[] data) {
        int crc = 0;
        for (byte value : data) {
            crc ^= (value & 0xFF) << 8;
            for (int i = 0; i < 8; i++) {
                crc = (crc & 0x8000) != 0 ? ((crc << 1) ^ 0x1021) : (crc << 1);
                crc &= 0xFFFF;
            }
        }
        return crc;
    }

    private void readLoop(InputStream in) throws Exception {
        byte[] buf = new byte[1024];
        ByteArrayOutputStream acc = new ByteArrayOutputStream();
        int n;
        while (running && (n = in.read(buf)) != -1) {
            acc.write(buf, 0, n);
            byte[] data = acc.toByteArray();
            int pos = 0;
            while (pos < data.length) {
                if (data[pos] != 'Z') { pos++; continue; }
                if (data.length - pos < 4) break;
                int len = ((data[pos + 1] & 0xFF) << 8) | (data[pos + 2] & 0xFF);
                int total = len + 5;
                if (len < 3 || total > 4096) { pos++; continue; }
                if (data.length - pos < total) break;
                handlePacket(data, pos, len);
                pos += total;
            }
            acc.reset();
            if (pos < data.length) acc.write(data, pos, data.length - pos);
        }
    }

    private void handlePacket(byte[] data, int off, int len) {
        int cmdHi = data[off + 4] & 0xFF;
        int cmdLo = data[off + 5] & 0xFF;
        int end = off + len + 3;
        // Parse TLV params into a small map (type -> bytes)
        java.util.HashMap<Integer, byte[]> params = new java.util.HashMap<Integer, byte[]>();
        int p = off + 6;
        while (p + 2 <= end) {
            int type = data[p] & 0xFF;
            int plen = data[p + 1] & 0xFF;
            if (p + 2 + plen > end) break;
            byte[] v = new byte[plen];
            System.arraycopy(data, p + 2, v, 0, plen);
            params.put(type, v);
            p += 2 + plen;
        }

        if (cmdHi == 0x01 && (cmdLo == 0x08 || cmdLo == 0x27)) {
            onBattery(params);
        } else if (cmdHi == 0x2B && cmdLo == 0x25) {
            onWear(params);
        } else if (cmdHi == 0x2B && cmdLo == 0x4A) {
            byte[] cur = params.get(2);
            if (cur != null && cur.length == 1) {
                prefs().edit().putString("eq", eqName(cur[0] & 0xFF)).apply();
                FreeBudsWidget.refreshAll(this);
            }
        } else if (cmdHi == 0x01 && cmdLo == 0x20) {
            SharedPreferences.Editor e = prefs().edit();
            byte[] l = params.get(1);
            byte[] r = params.get(2);
            if (l != null && l.length == 1) e.putString("leftGesture", gestureName(l[0]));
            if (r != null && r.length == 1) e.putString("rightGesture", gestureName(r[0]));
            e.apply();
            FreeBudsWidget.refreshAll(this);
        }
    }

    private void onBattery(java.util.HashMap<Integer, byte[]> params) {
        byte[] levels = params.get(2);
        if (levels == null || levels.length < 3) return;
        int left = levels[0] & 0xFF;
        int right = levels[1] & 0xFF;
        int caseLevel = levels[2] & 0xFF;
        byte[] charging = params.get(3);
        boolean lc = false, rc = false, cc = false;
        if (charging != null && charging.length >= 3) {
            lc = charging[0] == 1;
            rc = charging[1] == 1;
            cc = charging[2] == 1;
        } else if (charging != null && charging.length == 1) {
            lc = rc = cc = charging[0] == 1;
        }
        SharedPreferences.Editor e = prefs().edit();
        e.putInt("left", left <= 100 ? left : -1);
        e.putInt("right", right <= 100 ? right : -1);
        e.putInt("case", caseLevel <= 100 ? caseLevel : -1);
        e.putBoolean("leftCharging", lc);
        e.putBoolean("rightCharging", rc);
        e.putBoolean("caseCharging", cc);
        e.putBoolean("connected", true);
        e.putLong("live_at", System.currentTimeMillis());
        e.putLong("synced_at", System.currentTimeMillis());
        // Both buds charging in the case while connected = case is open
        if (lc && rc) {
            e.putLong("case_open_until", System.currentTimeMillis() + 120000);
        }
        e.apply();
        notifyText(batterySummary(left, right, caseLevel));
        FreeBudsWidget.refreshAll(this);
    }

    private void onWear(java.util.HashMap<Integer, byte[]> params) {
        byte[] p1 = params.get(1), p2 = params.get(2);
        byte[] p3 = params.get(3), p4 = params.get(4);
        if (p1 == null || p2 == null || p1.length != 1 || p2.length != 1) return;
        SharedPreferences.Editor e = prefs().edit();
        e.putBoolean("wearKnown", true);
        e.putBoolean("leftWorn", p1[0] == 1);
        e.putBoolean("rightWorn", p2[0] == 1);
        if (p3 != null && p3.length == 1) e.putBoolean("leftInCase", p3[0] == 1);
        if (p4 != null && p4.length == 1) e.putBoolean("rightInCase", p4[0] == 1);
        e.apply();
        FreeBudsWidget.refreshAll(this);
    }

    private String batterySummary(int l, int r, int c) {
        StringBuilder sb = new StringBuilder("Live · ");
        if (l <= 100) sb.append("L ").append(l).append("%  ");
        if (r <= 100) sb.append("R ").append(r).append("%  ");
        if (c <= 100) sb.append("Case ").append(c).append("%");
        return sb.toString().trim();
    }

    static String eqName(int id) {
        switch (id) {
            case 2: return "Bass boost";
            case 3: return "Treble boost";
            case 9: return "Voices";
            default: return "Default";
        }
    }

    static int eqId(String name) {
        if ("Bass boost".equals(name)) return 2;
        if ("Treble boost".equals(name)) return 3;
        if ("Voices".equals(name)) return 9;
        return 1;
    }

    static String gestureName(int code) {
        switch (code) {
            case 1: return "Play / Pause";
            case 2: return "Next track";
            case 7: return "Previous track";
            case 0: return "Voice assistant";
            default: return "Off";
        }
    }

    static int gestureCode(String name) {
        if ("Play / Pause".equals(name)) return 1;
        if ("Next track".equals(name)) return 2;
        if ("Previous track".equals(name)) return 7;
        if ("Voice assistant".equals(name)) return 0;
        return -1;
    }

    // ------------------------------------------------------------- notification

    private Notification buildNotification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(
                    CHANNEL, "FreeBuds live battery", NotificationManager.IMPORTANCE_LOW));
        }
        PendingIntent open = PendingIntent.getActivity(this, 1,
                new Intent(this, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setContentTitle("FreeBuds SE 2")
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentIntent(open)
                .setOngoing(true)
                .build();
    }

    private void notifyText(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_ID, buildNotification(text));
    }
}
