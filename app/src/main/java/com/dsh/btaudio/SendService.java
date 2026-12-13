package com.dsh.btaudio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import java.io.OutputStream;
import java.util.UUID;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;

/**
 * A 端：抓取本机媒体播放的声音（含送到耳机的），编码成 PCM 经 RFCOMM 发给 B 端。
 */
public class SendService extends Service {
    public static final String ACTION_START = "send.start";
    public static final String EXTRA_RESULT = "result";
    public static final String EXTRA_DATA = "data";
    static final UUID SVC = UUID.fromString("8f0a1c62-7d2e-4f1a-9b1c-3d5e6f7a8b90");
    static final int SR = 16000;
    static final int CHUNK = 3200; // 100ms

    private Thread worker;
    private volatile boolean running;

    public static void start(Context c, int result, Intent data) {
        Intent i = new Intent(c, SendService.class)
                .setAction(ACTION_START)
                .putExtra(EXTRA_RESULT, result)
                .putExtra(EXTRA_DATA, data);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        if (worker != null) return START_NOT_STICKY;
        startForeground(1, buildNotification());
        int result = intent.getIntExtra(EXTRA_RESULT, 0);
        Intent data = intent.getParcelableExtra(EXTRA_DATA);
        MediaProjection mp = ((MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE))
                .getMediaProjection(result, data);
        running = true;
        worker = new Thread(() -> loop(mp), "send-loop");
        worker.start();
        return START_NOT_STICKY;
    }

    private void loop(MediaProjection mp) {
        try {
            AudioPlaybackCaptureConfiguration cfg =
                    new AudioPlaybackCaptureConfiguration.Builder(mp)
                            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                            .addMatchingUsage(AudioAttributes.USAGE_GAME)
                            .build();
            AudioFormat fmt = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SR)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .build();
            AudioRecord rec = new AudioRecord.Builder()
                    .setAudioFormat(fmt)
                    .setAudioPlaybackCaptureConfig(cfg)
                    .setBufferSizeInBytes(CHUNK * 4)
                    .build();

            BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
            if (ad == null) { stopSelf(); return; }
            BluetoothServerSocket srv = ad.listenUsingRfcommWithServiceRecord("btaudio", SVC);
            rec.startRecording();

            while (running) {
                BluetoothSocket sock;
                try {
                    sock = srv.accept(1000); // 1 秒超时，方便停止
                } catch (Exception e) {
                    continue;
                }
                if (sock == null) continue;
                OutputStream out = sock.getOutputStream();
                byte[] buf = new byte[CHUNK];
                while (running) {
                    int n = rec.read(buf, 0, buf.length);
                    if (n > 0) {
                        out.write(buf, 0, n);
                        out.flush();
                    }
                }
                try { sock.close(); } catch (Exception ignored) {}
            }
            rec.stop();
            rec.release();
            srv.close();
        } catch (Exception e) {
            Log.e("btaudio", "send loop failed", e);
        } finally {
            stopSelf();
        }
    }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel ch = new NotificationChannel("btaudio", "蓝牙传音", NotificationManager.IMPORTANCE_LOW);
        nm.createNotificationChannel(ch);
        return new Notification.Builder(this, "btaudio")
                .setContentTitle("正在采集并发送音频")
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
