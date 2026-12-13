package com.dsh.btaudio;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int REQ_PROJECTION = 1001;
    private static final int REQ_PERM = 1002;
    private TextView status;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        status = findViewById(R.id.status);

        findViewById(R.id.btnSender).setOnClickListener(v -> askPermissionThenProjection());
        findViewById(R.id.btnReceiver).setOnClickListener(v -> ReceiveService.pickDevice(this));
        findViewById(R.id.btnStop).setOnClickListener(v -> {
            stopService(new Intent(this, SendService.class));
            stopService(new Intent(this, ReceiveService.class));
            status.setText("已停止");
        });
    }

    private void askPermissionThenProjection() {
        if (Build.VERSION.SDK_INT >= 31) {
            String[] perms = {Manifest.permission.RECORD_AUDIO, Manifest.permission.BLUETOOTH_CONNECT};
            for (String p : perms) {
                if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(perms, REQ_PERM);
                    return;
                }
            }
        }
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJECTION);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code == REQ_PERM) askPermissionThenProjection();
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == REQ_PROJECTION) {
            if (result == RESULT_OK && data != null) {
                SendService.start(this, result, data);
                status.setText("A 端已启动：正在采集并等待 B 端连接");
            } else {
                Toast.makeText(this, "需要录屏授权才能采集声音", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
