package com.stockticker;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class TickerService extends Service {

    private WindowManager windowManager;
    private FrameLayout floatView;
    private LinearLayout tickerContent;
    private TextView modeLabel;
    private Button modeBtn, closeBtn;

    private int currentMode = 1; // 1=滚动 2=两行 3=三行
    private List<StockApi.Stock> quotes = new ArrayList<>();
    private boolean isRunning = false;
    private Handler handler = new Handler(Looper.getMainLooper());
    private int floatViewX, floatViewY;
    private int initialX, initialY;
    private boolean isDragging = false;

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (isRunning) return START_STICKY;
        isRunning = true;
        showFloatingWindow();
        startFetchLoop();
        return START_STICKY;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    "ticker", "股票跑马灯", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("保持服务运行");
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.createNotificationChannel(channel);
            Notification notification = new Notification.Builder(this, "ticker")
                    .setContentTitle("股票跑马灯")
                    .setContentText("正在运行中")
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .build();
            startForeground(1, notification);
        }
    }

    private void showFloatingWindow() {
        if (floatView != null) return;

        floatView = new FrameLayout(this);
        floatView.setBackgroundColor(Color.TRANSPARENT);

        // 从布局文件加载
        LayoutInflater inflater = LayoutInflater.from(this);
        View content = inflater.inflate(R.layout.floating_window, floatView, true);

        tickerContent = content.findViewById(R.id.tickerContent);
        modeLabel = content.findViewById(R.id.modeLabel);
        modeBtn = content.findViewById(R.id.modeBtn);
        closeBtn = content.findViewById(R.id.closeBtn);

        modeBtn.setOnClickListener(v -> switchMode());
        closeBtn.setOnClickListener(v -> stopSelf());

        // 拖拽
        floatView.setOnTouchListener((v, event) -> {
            WindowManager.LayoutParams params = (WindowManager.LayoutParams) floatView.getLayoutParams();
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    initialX = (int) event.getRawX();
                    initialY = (int) event.getRawY();
                    floatViewX = params.x;
                    floatViewY = params.y;
                    isDragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    int dx = (int) (event.getRawX() - initialX);
                    int dy = (int) (event.getRawY() - initialY);
                    if (Math.abs(dx) > 10 || Math.abs(dy) > 10) isDragging = true;
                    params.x = floatViewX + dx;
                    params.y = floatViewY + dy;
                    windowManager.updateViewLayout(floatView, params);
                    return true;
                case MotionEvent.ACTION_UP:
                    if (isDragging) return true;
                    // 点击不触发拖拽时，切换模式或展示详情
                    return false;
            }
            return false;
        });

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ?
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY :
                        WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS |
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);

        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = 100; // 距离顶部100px
        windowManager.addView(floatView, params);
        updateModeDisplay();
    }

    private void switchMode() {
        currentMode = (currentMode % 3) + 1;
        updateModeDisplay();
    }

    private void updateModeDisplay() {
        String[] labels = {"", "1行滚动", "2行", "3行"};
        modeLabel.setText(labels[currentMode]);
        renderTicker();
    }

    private void renderTicker() {
        if (tickerContent == null) return;
        tickerContent.removeAllViews();

        if (currentMode == 1) {
            // 滚动模式：跑马灯
            ScrollView scrollView = new ScrollView(this);
            scrollView.setHorizontalScrollBarEnabled(false);
            scrollView.setVerticalScrollBarEnabled(false);
            // 用HorizontalScrollView？我们需要水平滚动
            // 实际上用LinearLayout水平排列，然后用ScrollView水平滚动
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (StockApi.Stock s : quotes) {
                row.addView(createStockView(s));
            }
            // 复制一份做无缝滚动
            for (StockApi.Stock s : quotes) {
                row.addView(createStockView(s));
            }
            // 自动滚动效果通过postDelayed实现
            // 简化处理：直接用HorizontalScrollView
            android.widget.HorizontalScrollView hScroll = new android.widget.HorizontalScrollView(this);
            hScroll.addView(row);
            hScroll.setHorizontalScrollBarEnabled(false);
            tickerContent.addView(hScroll);

            // 自动滚动
            handler.post(new Runnable() {
                @Override
                public void run() {
                    if (currentMode != 1 || !isRunning) return;
                    int scrollX = hScroll.getScrollX();
                    int maxScroll = row.getWidth() / 2; // 只滚到一半（无缝）
                    scrollX += 2;
                    if (scrollX >= maxScroll) scrollX = 0;
                    hScroll.scrollTo(scrollX, 0);
                    handler.postDelayed(this, 30); // ~30fps
                }
            });
        } else {
            // 多行模式
            int cols = currentMode == 2 ? 2 : 3;
            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            LinearLayout row = null;
            for (int i = 0; i < quotes.size(); i++) {
                if (i % cols == 0) {
                    row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    column.addView(row);
                }
                if (row != null) {
                    View sv = createStockView(quotes.get(i));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
                    sv.setLayoutParams(lp);
                    row.addView(sv);
                }
            }
            tickerContent.addView(column);
        }
    }

    private View createStockView(StockApi.Stock s) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(12, 4, 12, 4);
        layout.setBackgroundColor(Color.parseColor("#1A1A1F"));

        // 行1：名称 + 价格
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView nameTv = new TextView(this);
        nameTv.setText(s.name);
        nameTv.setTextColor(Color.parseColor("#CCCCCC"));
        nameTv.setTextSize(12);
        nameTv.setMaxWidth(80);
        nameTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nameTv.setSingleLine(true);

        TextView priceTv = new TextView(this);
        priceTv.setText(s.priceStr());
        priceTv.setTextColor(Color.WHITE);
        priceTv.setTextSize(13);
        priceTv.setTypeface(null, android.graphics.Typeface.BOLD);
        priceTv.setPadding(8, 0, 0, 0);

        row1.addView(nameTv);
        row1.addView(priceTv);
        layout.addView(row1);

        // 行2：涨跌幅
        TextView changeTv = new TextView(this);
        changeTv.setText(s.changePctStr());
        changeTv.setTextColor(s.isUp() ? Color.parseColor("#FF4444") : Color.parseColor("#00CC66"));
        changeTv.setTextSize(11);
        layout.addView(changeTv);

        // 点击弹出详情
        layout.setOnClickListener(v -> showDetail(s));

        return layout;
    }

    private void showDetail(StockApi.Stock s) {
        // 用Dialog显示详情
        android.app.AlertDialog.Builder builder = new android.app.AlertDialog.Builder(this,
                android.R.style.Theme_Material_Dialog_NoActionBar);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 30, 40, 20);
        layout.setBackgroundColor(Color.parseColor("#1E1E24"));

        addDetailRow(layout, s.name + " (" + s.code + ")", 18, Color.WHITE, true);
        addDetailRow(layout, s.market, 12, Color.GRAY, false);
        addDetailRow(layout, "", 4, Color.TRANSPARENT, false);

        String changeColor = s.isUp() ? "#FF4444" : "#00CC66";
        addDetailRow(layout, s.priceStr(), 36, Color.WHITE, true);
        addDetailRow(layout, s.changeStr() + " (" + s.changePctStr() + ")", 16,
                Color.parseColor(changeColor), false);
        addDetailRow(layout, "", 8, Color.TRANSPARENT, false);

        // 网格
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        String[][] items = {
                {"开盘", s.open > 0 ? String.format("%.2f", s.open) : "--"},
                {"最高", s.high > 0 ? String.format("%.2f", s.high) : "--"},
                {"最低", s.low > 0 ? String.format("%.2f", s.low) : "--"},
                {"成交量", s.volStr()},
        };
        for (int i = 0; i < 2; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = 0; j < 2; j++) {
                int idx = i * 2 + j;
                if (idx < items.length) {
                    LinearLayout item = new LinearLayout(this);
                    item.setOrientation(LinearLayout.VERTICAL);
                    item.setBackgroundColor(Color.parseColor("#2A2A30"));
                    item.setPadding(16, 12, 16, 12);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
                    lp.setMargins(4, 4, 4, 4);
                    item.setLayoutParams(lp);

                    TextView label = new TextView(this);
                    label.setText(items[idx][0]);
                    label.setTextColor(Color.GRAY);
                    label.setTextSize(11);
                    TextView value = new TextView(this);
                    value.setText(items[idx][1]);
                    value.setTextColor(Color.WHITE);
                    value.setTextSize(14);
                    value.setTypeface(null, android.graphics.Typeface.BOLD);
                    item.addView(label);
                    item.addView(value);
                    row.addView(item);
                }
            }
            grid.addView(row);
        }
        layout.addView(grid);

        builder.setView(layout);
        builder.setPositiveButton("关闭", null);
        builder.show();
    }

    private void addDetailRow(LinearLayout parent, String text, int textSize, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(textSize / 3f); // sp
        if (bold) tv.setTypeface(null, android.graphics.Typeface.BOLD);
        parent.addView(tv);
    }

    private void startFetchLoop() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (!isRunning) return;
                fetchData();
                handler.postDelayed(this, 5000); // 每5秒刷新
            }
        });
    }

    private void fetchData() {
        new Thread(() -> {
            try {
                List<StockApi.Stock> data = StockApi.fetchQuotes();
                handler.post(() -> {
                    quotes = data;
                    renderTicker();
                });
            } catch (Exception e) {
                e.printStackTrace();
            }
        }).start();
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        if (floatView != null) {
            windowManager.removeView(floatView);
            floatView = null;
        }
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
