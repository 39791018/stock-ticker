package com.stockticker;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    private static final int OVERLAY_PERMISSION_REQUEST = 1001;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Button startBtn = findViewById(R.id.btnStart);
        Button stopBtn = findViewById(R.id.btnStop);

        startBtn.setOnClickListener(v -> checkPermissionAndStart());
        stopBtn.setOnClickListener(v -> {
            stopService(new Intent(this, TickerService.class));
            Toast.makeText(this, "跑马灯已关闭", Toast.LENGTH_SHORT).show();
        });

        // 如果已经启动中，直接打开悬浮窗权限设置提示
        if (checkOverlayPermission()) {
            startTickerService();
        }
    }

    private boolean checkOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return Settings.canDrawOverlays(this);
        }
        return true;
    }

    private void requestOverlayPermission() {
        new AlertDialog.Builder(this)
                .setTitle("需要悬浮窗权限")
                .setMessage("股票跑马灯需要悬浮窗权限才能在其它应用上层显示行情。\n\n请在弹出的设置页面中开启「允许显示在其他应用上层」。")
                .setPositiveButton("去开启", (d, w) -> {
                    Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName()));
                    startActivityForResult(intent, OVERLAY_PERMISSION_REQUEST);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void checkPermissionAndStart() {
        if (checkOverlayPermission()) {
            startTickerService();
        } else {
            requestOverlayPermission();
        }
    }

    private void startTickerService() {
        Intent intent = new Intent(this, TickerService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
        Toast.makeText(this, "跑马灯已启动", Toast.LENGTH_SHORT).show();
        // 自动最小化到后台
        moveTaskToBack(true);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == OVERLAY_PERMISSION_REQUEST) {
            if (checkOverlayPermission()) {
                startTickerService();
            } else {
                Toast.makeText(this, "未获得悬浮窗权限，无法启动", Toast.LENGTH_LONG).show();
            }
        }
    }
}
