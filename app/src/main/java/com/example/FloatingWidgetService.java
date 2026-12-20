package com.example;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

/**
 * FloatingWidgetService manages the draggable on-screen overlay window,
 * featuring interactive Play and Stop buttons and real-time click telemetry.
 */
public class FloatingWidgetService extends Service
        implements AutoClickAccessibilityService.AutoClickListener, LinkStore.Listener {

    private static final String TAG = "FloatingWidgetService";
    private static final String CHANNEL_ID = "channel_floating_widget";
    private static final int NOTIFICATION_ID = 1001;

    private static boolean sIsWidgetVisible = false;

    private WindowManager mWindowManager;
    private View mFloatingView;
    private WindowManager.LayoutParams mParams;

    private TextView mTvStatus;
    private View mViewStatusDot;
    private TextView mTvCounter;
    private ImageButton mBtnPlay;
    private ImageButton mBtnStop;
    private ImageButton mBtnReset;
    private ImageButton mBtnNote;
    private TextView mTvDriveCount;
    private TextView mTvYoutubeCount;

    public static boolean isWidgetVisible() {
        return sIsWidgetVisible;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sIsWidgetVisible = true;

        startForegroundServiceWithNotification();
        initFloatingOverlay();

        AutoClickAccessibilityService.addListener(this);

        // Keep the note collecting links from the clipboard while the widget is alive
        ClipboardWatcher.start(this);
        LinkStore.addListener(this);
        updateLinkCounters();
    }

    private void startForegroundServiceWithNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Floating Controller Service",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Shows the persistent floating controller overlay");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }

        Intent openAppIntent = new Intent(this, MainActivity.class);
        openAppIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this,
                0,
                openAppIntent,
                PendingIntent.FLAG_IMMUTABLE
        );

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }

        Notification notification = builder
                .setContentTitle("AutoClicker Active")
                .setContentText("Floating overlay is ready on screen")
                .setSmallIcon(R.drawable.ic_touch_app)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build();

        try {
            if (Build.VERSION.SDK_INT >= 34) { // Android 14+
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to startForeground with specialUse type, proceeding with standard startForeground", e);
            try {
                startForeground(NOTIFICATION_ID, notification);
            } catch (Exception ex) {
                Log.e(TAG, "Foreground start failed", ex);
            }
        }
    }

    private void initFloatingOverlay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Log.e(TAG, "Cannot draw overlays: permission missing");
            stopSelf();
            return;
        }

        mWindowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (mWindowManager == null) {
            stopSelf();
            return;
        }

        // Inflate the floating layout
        LayoutInflater inflater = LayoutInflater.from(this);
        mFloatingView = inflater.inflate(R.layout.floating_widget, null);

        // Window Layout Parameters
        int layoutType;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            layoutType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        } else {
            layoutType = WindowManager.LayoutParams.TYPE_PHONE;
        }

        mParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );

        mParams.gravity = Gravity.TOP | Gravity.START;
        mParams.x = 100;
        mParams.y = 350;

        // Find Views
        mTvStatus = mFloatingView.findViewById(R.id.tv_floating_status);
        mViewStatusDot = mFloatingView.findViewById(R.id.view_status_dot);
        mTvCounter = mFloatingView.findViewById(R.id.tv_floating_counter);
        mBtnPlay = mFloatingView.findViewById(R.id.btn_floating_play);
        mBtnStop = mFloatingView.findViewById(R.id.btn_floating_stop);
        mBtnReset = mFloatingView.findViewById(R.id.btn_floating_reset);
        mBtnNote = mFloatingView.findViewById(R.id.btn_floating_note);
        mTvDriveCount = mFloatingView.findViewById(R.id.tv_floating_drive_count);
        mTvYoutubeCount = mFloatingView.findViewById(R.id.tv_floating_youtube_count);
        ImageButton btnClose = mFloatingView.findViewById(R.id.btn_floating_close);
        View dragHandle = mFloatingView.findViewById(R.id.layout_drag_handle);

        // Configure Initial State
        updateUiState(AutoClickAccessibilityService.isAutoClickRunning());
        mTvCounter.setText(String.valueOf(AutoClickAccessibilityService.getTotalClicks()));

        // Button Click Handlers
        mBtnPlay.setOnClickListener(v -> onPlayClicked());
        mBtnStop.setOnClickListener(v -> onStopClicked());
        mBtnReset.setOnClickListener(v -> onResetClicked());
        mBtnNote.setOnClickListener(v -> openNotePage());
        mTvDriveCount.setOnClickListener(v -> copyLinks(LinkStore.TYPE_DRIVE));
        mTvYoutubeCount.setOnClickListener(v -> copyLinks(LinkStore.TYPE_YOUTUBE));
        mFloatingView.findViewById(R.id.btn_floating_clear_links).setOnClickListener(v -> {
            LinkStore.clearAll(this);
            Toast.makeText(this, "All links deleted", Toast.LENGTH_SHORT).show();
        });
        btnClose.setOnClickListener(v -> stopSelf());

        // Drag/Move Listener for floating repositioning
        setupDragListener(dragHandle);

        try {
            mWindowManager.addView(mFloatingView, mParams);
        } catch (Exception e) {
            Log.e(TAG, "Error adding view to WindowManager", e);
            stopSelf();
        }
    }

    private void openNotePage() {
        Intent intent = new Intent(this, NoteActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "Cannot open note page", e);
        }
    }

    private void copyLinks(int type) {
        java.util.List<String> links = type == LinkStore.TYPE_DRIVE
                ? LinkStore.getDriveLinks(this)
                : LinkStore.getYoutubeLinks(this);
        String name = type == LinkStore.TYPE_DRIVE ? "Google Drive" : "YouTube";
        if (links.isEmpty()) {
            Toast.makeText(this, "No " + name + " links yet", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("links", NoteActivity.TextUtilsJoin.join("\n", links)));
            Toast.makeText(this, links.size() + " " + name + " links copied", Toast.LENGTH_SHORT).show();
        }
    }

    private void updateLinkCounters() {
        final int drive = LinkStore.getDriveCount(this);
        final int youtube = LinkStore.getYoutubeCount(this);
        if (mFloatingView != null) {
            mFloatingView.post(() -> {
                if (mTvDriveCount != null) mTvDriveCount.setText("G:" + drive);
                if (mTvYoutubeCount != null) mTvYoutubeCount.setText("Y:" + youtube);
            });
        }
    }

    @Override
    public void onLinksChanged() {
        updateLinkCounters();
    }

    private void onPlayClicked() {
        if (!AutoClickAccessibilityService.isServiceConnected()) {
            Toast.makeText(this, "Please enable Accessibility Service first in Settings!", Toast.LENGTH_LONG).show();
            Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            return;
        }

        AutoClickAccessibilityService.startAutoClick();
        Toast.makeText(this, "Scanning for '" + AutoClickAccessibilityService.getTargetPhrase() + "'...", Toast.LENGTH_SHORT).show();
    }

    private void onStopClicked() {
        AutoClickAccessibilityService.stopAutoClick();
        Toast.makeText(this, "Auto-click halted", Toast.LENGTH_SHORT).show();
    }

    private void onResetClicked() {
        AutoClickAccessibilityService.resetClickCount();
        if (mTvCounter != null) {
            mTvCounter.setText("0");
        }
        Toast.makeText(this, "Counter reset — next click starts from 1", Toast.LENGTH_SHORT).show();
    }

    private void updateUiState(boolean isRunning) {
        if (mTvStatus != null) {
            mTvStatus.setText(isRunning ? "ACTIVE" : "IDLE");
            mTvStatus.setTextColor(isRunning ? getColor(R.color.accent_emerald) : getColor(R.color.text_secondary));
        }
        if (mViewStatusDot != null) {
            mViewStatusDot.setBackgroundResource(isRunning ? R.drawable.bg_status_dot_active : R.drawable.bg_status_dot_inactive);
        }
    }

    private void setupDragListener(View targetView) {
        targetView.setOnTouchListener(new View.OnTouchListener() {
            private int initialX;
            private int initialY;
            private float initialTouchX;
            private float initialTouchY;
            private boolean isMoving = false;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = mParams.x;
                        initialY = mParams.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        isMoving = false;
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        float deltaX = event.getRawX() - initialTouchX;
                        float deltaY = event.getRawY() - initialTouchY;

                        if (Math.abs(deltaX) > 8 || Math.abs(deltaY) > 8) {
                            isMoving = true;
                        }

                        mParams.x = initialX + (int) deltaX;
                        mParams.y = initialY + (int) deltaY;

                        if (mFloatingView != null && mFloatingView.isAttachedToWindow()) {
                            mWindowManager.updateViewLayout(mFloatingView, mParams);
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                        return true;
                }
                return false;
            }
        });
    }

    @Override
    public void onRunningStateChanged(boolean isRunning) {
        if (mFloatingView != null) {
            mFloatingView.post(() -> updateUiState(isRunning));
        }
    }

    @Override
    public void onClickPerformed(int totalClicks, String targetText, int x, int y) {
        if (mFloatingView != null) {
            mFloatingView.post(() -> {
                if (mTvCounter != null) {
                    mTvCounter.setText(String.valueOf(totalClicks));
                }
            });
        }
    }

    @Override
    public void onClickCountReset() {
        if (mFloatingView != null) {
            mFloatingView.post(() -> {
                if (mTvCounter != null) {
                    mTvCounter.setText("0");
                }
            });
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        sIsWidgetVisible = false;
        AutoClickAccessibilityService.removeListener(this);
        LinkStore.removeListener(this);

        if (mFloatingView != null && mWindowManager != null) {
            try {
                if (mFloatingView.isAttachedToWindow()) {
                    mWindowManager.removeView(mFloatingView);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error removing floating view", e);
            }
            mFloatingView = null;
        }

        stopForeground(true);
        Log.i(TAG, "FloatingWidgetService destroyed.");
    }
}
