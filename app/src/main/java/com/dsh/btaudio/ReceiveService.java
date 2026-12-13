package com.dsh.btaudio;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;

/**
 * B 端：连上 A 端，接收 PCM 并实时播放。
 */
public class ReceiveService extends Service {
    static final UUID SVC = SendService.SVC;
    static final int SR = 16000;
    static final int CHUNK = 3200;

    private Thread worker;
    private volatile boolean running;

    /** 弹窗让用户选已配对的 A 端设备。 */
    public static void pickDevice(Activity act) {
        if (Build.VERSION.SDK_INT >= 31 &&
                act.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            act.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 2001);
            return;
        }
        BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
        if (ad == null) return;
        Set<BluetoothDevice> bonded = ad.getBondedDevices();
        ArrayList<BluetoothDevice> list = new ArrayList<>(bonded);
        if (list.isEmpty()) {
            new AlertDialog.Builder(act).setMessage("没有已配对的设备，请先在系统设置里配对").setPositiveButton("好", null).show();
            return;
        }
        String[] names = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            names[i] = list.get(i).getName() != null ? list.get(i).getName() : list.get(i).getAddress();
        }
        new AlertDialog.Builder(act)
                .setTitle("选择 A 端设备")
                .setItems(names, (d, which) -> start(act, list.get(which)))
                .show();
    }

    static void start(Context c, BluetoothDevice dev) {
        Intent i = new Intent(c, ReceiveService.class)
                .putExtra("addr", dev.getAddress());
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(2, buildNotification());
        if (worker != null) return START_NOT_STICKY;
        String addr = intent == null ? null : intent.getStringExtra("addr");
        if (addr == null) { stopSelf(); return START_NOT_STICKY; }
        running = true;
        worker = new Thread(() -> loop(addr), "recv-loop");
        worker.start();
        return START_NOT_STICKY;
    }

    private void loop(String addr) {
        BluetoothSocket sock = null;
        AudioTrack track = null;
        try {
            BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
            BluetoothDevice dev = ad.getRemoteDevice(addr);
            sock = dev.createRfcommSocketToServiceRecord(SVC);
            ad.cancelDiscovery();
            sock.connect();

            int minBuf = AudioTrack.getMinBufferSize(SR,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SR)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setBufferSizeInBytes(Math.max(minBuf, CHUNK * 4))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            track.play();

            InputStream in = sock.getInputStream();
            byte[] buf = new byte[CHUNK];
            while (running) {
                int n = in.read(buf);
                if (n < 0) break;
                track.write(buf, 0, n);
            }
        } catch (Exception e) {
            Log.e("btaudio", "recv loop failed", e);
        } finally {
            try { if (track != null) { track.stop(); track.release(); } } catch (Exception ignored) {}
            try { if (sock != null) sock.close(); } catch (Exception ignored) {}
            stopSelf();
        }
    }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel ch = new NotificationChannel("btaudio", "蓝牙传音", NotificationManager.IMPORTANCE_LOW);
        nm.createNotificationChannel(ch);
        return new Notification.Builder(this, "btaudio")
                .setContentTitle("正在接收音频")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .build();
    }

    @Override
    public void onDestroy() {
        running = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) { return null; }
}
