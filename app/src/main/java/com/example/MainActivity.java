package com.example;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

import rikka.shizuku.Shizuku;

/**
 * MainActivity handles onboarding, permission validation for Overlay
 * and Accessibility services, floating widget lifecycle management,
 * configuration persistence, an in-app test simulator, and full reset/force-stop.
 */
public class MainActivity extends Activity
        implements AutoClickAccessibilityService.AutoClickListener, LinkStore.Listener {

    private static final String TAG = "MainActivity";
    private static final int REQUEST_CODE_OVERLAY = 1002;
    private static final int REQUEST_CODE_POST_NOTIFICATIONS = 1003;
    private static final String KEY_TEST_CLICKS = "test_button_clicks";

    // Permissions UI
    private ImageView mIvOverlayStatusIcon;
    private TextView mTvOverlayStatus;
    private Button mBtnGrantOverlay;

    private ImageView mIvAccessibilityStatusIcon;
    private TextView mTvAccessibilityStatus;
    private Button mBtnEnableAccessibility;

    private TextView mTvEngineStatusBadge;

    // Overlay Controls
    private Button mBtnStartOverlay;
    private Button mBtnDismissOverlay;

    // Test Simulator
    private Button mBtnTestTarget;
    private TextView mTvTestStats;
    private TextView mTvLastClickInfo;
    private int mTestButtonClicks = 0;

    // Settings
    private EditText mEtTargetPhrase;
    private EditText mEtClickInterval;
    private Button mBtnSaveConfig;

    // Link Notes
    private ImageButton mBtnNotePaste;
    private Button mBtnOpenNote;
    private TextView mTvNoteCounts;

    // Shizuku
    private static final int REQUEST_CODE_SHIZUKU = 2001;
    private TextView mTvShizukuStatus;
    private TextView mTvShizukuLog;
    private Button mBtnShizukuPermission;
    private Button mBtnShizukuApply;
    private CheckBox mCbShizukuAuto;
    private boolean mShizukuBusy = false;
    private boolean mAutoAppliedThisLaunch = false;

    private final Shizuku.OnBinderReceivedListener mShizukuBinderListener =
            () -> runOnUiThread(this::refreshShizukuState);
    private final Shizuku.OnBinderDeadListener mShizukuDeadListener =
            () -> runOnUiThread(this::refreshShizukuState);
    private final Shizuku.OnRequestPermissionResultListener mShizukuPermListener =
            (requestCode, grantResult) -> runOnUiThread(() -> {
                refreshShizukuState();
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    applyShizukuBoost();
                }
            });

    // Clear Data & Force Stop
    private Button mBtnClearForceStop;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        loadSavedPreferences();
        bindViews();
        setupClickListeners();
        requestNotificationPermissionIfNeeded();
        ClipboardWatcher.start(this);

        try {
            Shizuku.addBinderReceivedListenerSticky(mShizukuBinderListener);
            Shizuku.addBinderDeadListener(mShizukuDeadListener);
            Shizuku.addRequestPermissionResultListener(mShizukuPermListener);
        } catch (Throwable t) {
            Log.w(TAG, "Shizuku listeners failed", t);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            Shizuku.removeBinderReceivedListener(mShizukuBinderListener);
            Shizuku.removeBinderDeadListener(mShizukuDeadListener);
            Shizuku.removeRequestPermissionResultListener(mShizukuPermListener);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPermissionStates();
        AutoClickAccessibilityService.addListener(this);
        LinkStore.addListener(this);
        updateNoteCounts();
        refreshShizukuState();
        if (mCbShizukuAuto.isChecked() && !mAutoAppliedThisLaunch && ShizukuHelper.hasPermission()) {
            mAutoAppliedThisLaunch = true;
            applyShizukuBoost();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        AutoClickAccessibilityService.removeListener(this);
        LinkStore.removeListener(this);
    }

    private void loadSavedPreferences() {
        SharedPreferences prefs = getSharedPreferences(AutoClickAccessibilityService.PREFS_NAME, MODE_PRIVATE);
        String savedPhrase = prefs.getString(
                AutoClickAccessibilityService.KEY_TARGET_PHRASE,
                AutoClickAccessibilityService.DEFAULT_TARGET_PHRASE
        );
        long savedInterval = prefs.getLong(
                AutoClickAccessibilityService.KEY_CLICK_INTERVAL,
                AutoClickAccessibilityService.DEFAULT_CLICK_INTERVAL_MS
        );
        mTestButtonClicks = prefs.getInt(KEY_TEST_CLICKS, 0);

        AutoClickAccessibilityService.setTargetPhrase(savedPhrase);
        AutoClickAccessibilityService.setClickIntervalMs(savedInterval);
    }

    private void bindViews() {
        mTvEngineStatusBadge = findViewById(R.id.tv_engine_status_badge);

        mIvOverlayStatusIcon = findViewById(R.id.iv_overlay_status_icon);
        mTvOverlayStatus = findViewById(R.id.tv_overlay_status);
        mBtnGrantOverlay = findViewById(R.id.btn_grant_overlay);

        mIvAccessibilityStatusIcon = findViewById(R.id.iv_accessibility_status_icon);
        mTvAccessibilityStatus = findViewById(R.id.tv_accessibility_status);
        mBtnEnableAccessibility = findViewById(R.id.btn_enable_accessibility);

        mBtnStartOverlay = findViewById(R.id.btn_start_overlay);
        mBtnDismissOverlay = findViewById(R.id.btn_dismiss_overlay);

        mBtnTestTarget = findViewById(R.id.btn_test_target);
        mTvTestStats = findViewById(R.id.tv_test_stats);
        mTvLastClickInfo = findViewById(R.id.tv_last_click_info);

        mEtTargetPhrase = findViewById(R.id.et_target_phrase);
        mEtClickInterval = findViewById(R.id.et_click_interval);
        mBtnSaveConfig = findViewById(R.id.btn_save_config);
        mBtnClearForceStop = findViewById(R.id.btn_clear_force_stop);
        mTvShizukuStatus = findViewById(R.id.tv_shizuku_status);
        mTvShizukuLog = findViewById(R.id.tv_shizuku_log);
        mBtnShizukuPermission = findViewById(R.id.btn_shizuku_permission);
        mBtnShizukuApply = findViewById(R.id.btn_shizuku_apply);
        mCbShizukuAuto = findViewById(R.id.cb_shizuku_auto);
        mCbShizukuAuto.setChecked(getSharedPreferences(AutoClickAccessibilityService.PREFS_NAME, MODE_PRIVATE)
                .getBoolean(ShizukuHelper.PREF_AUTO_APPLY, false));
        mBtnNotePaste = findViewById(R.id.btn_note_paste);
        mBtnOpenNote = findViewById(R.id.btn_open_note);
        mTvNoteCounts = findViewById(R.id.tv_note_counts);

        // Populate initial settings & test state
        String targetPhrase = AutoClickAccessibilityService.getTargetPhrase();
        mEtTargetPhrase.setText(targetPhrase);
        mEtClickInterval.setText(String.valueOf(AutoClickAccessibilityService.getClickIntervalMs()));
        mBtnTestTarget.setText(targetPhrase);
        mTvTestStats.setText("Clicks: " + mTestButtonClicks);
    }

    private void setupClickListeners() {
        // Overlay permission action
        mBtnGrantOverlay.setOnClickListener(v -> openOverlayPermissionSettings());

        // Accessibility service action
        mBtnEnableAccessibility.setOnClickListener(v -> openAccessibilitySettings());

        // Floating Overlay controls
        mBtnStartOverlay.setOnClickListener(v -> startFloatingWidget());
        mBtnDismissOverlay.setOnClickListener(v -> dismissFloatingWidget());

        // Test button listener (handles both auto-clicks and manual taps)
        mBtnTestTarget.setOnClickListener(v -> {
            mTestButtonClicks++;
            getSharedPreferences(AutoClickAccessibilityService.PREFS_NAME, MODE_PRIVATE)
                    .edit()
                    .putInt(KEY_TEST_CLICKS, mTestButtonClicks)
                    .apply();
            mTvTestStats.setText("Clicks: " + mTestButtonClicks);
            mTvLastClickInfo.setText("Target clicked! Total test clicks: " + mTestButtonClicks);
            animateTargetClick(v);
        });

        // Note menu: tap the note icon to paste the latest clipboard link into the note
        mBtnNotePaste.setOnClickListener(v -> pasteClipboardToNote());
        mBtnOpenNote.setOnClickListener(v -> startActivity(new Intent(this, NoteActivity.class)));

        // Shizuku boost
        mBtnShizukuPermission.setOnClickListener(v -> onShizukuPermissionClicked());
        mBtnShizukuApply.setOnClickListener(v -> applyShizukuBoost());
        mCbShizukuAuto.setOnCheckedChangeListener((b, checked) ->
                getSharedPreferences(AutoClickAccessibilityService.PREFS_NAME, MODE_PRIVATE)
                        .edit().putBoolean(ShizukuHelper.PREF_AUTO_APPLY, checked).apply());

        // Save custom settings
        mBtnSaveConfig.setOnClickListener(v -> applySettings());

        // Clear all app data and force stop
        mBtnClearForceStop.setOnClickListener(v -> clearAllDataAndForceStop());
    }

    private void refreshShizukuState() {
        if (mTvShizukuStatus == null) return;
        if (!ShizukuHelper.isInstalled(this)) {
            mTvShizukuStatus.setText("NOT INSTALLED");
            mTvShizukuStatus.setTextColor(getColor(R.color.accent_amber));
            mBtnShizukuPermission.setText("Get Shizuku");
        } else if (!ShizukuHelper.isRunning()) {
            mTvShizukuStatus.setText("NOT RUNNING");
            mTvShizukuStatus.setTextColor(getColor(R.color.accent_amber));
            mBtnShizukuPermission.setText("Open Shizuku");
        } else if (!ShizukuHelper.hasPermission()) {
            mTvShizukuStatus.setText("PERMISSION NEEDED");
            mTvShizukuStatus.setTextColor(getColor(R.color.accent_amber));
            mBtnShizukuPermission.setText("Allow Shizuku");
        } else {
            int uid = ShizukuHelper.getShizukuUid();
            mTvShizukuStatus.setText(uid == 0 ? "CONNECTED (ROOT)" : "CONNECTED (SHELL)");
            mTvShizukuStatus.setTextColor(getColor(R.color.accent_emerald));
            mBtnShizukuPermission.setText("Shizuku Ready");
        }
        mBtnShizukuApply.setEnabled(ShizukuHelper.hasPermission() && !mShizukuBusy);
        mBtnShizukuApply.setAlpha(mBtnShizukuApply.isEnabled() ? 1f : 0.5f);
    }

    private void onShizukuPermissionClicked() {
        if (!ShizukuHelper.isInstalled(this) || !ShizukuHelper.isRunning()) {
            ShizukuHelper.openShizukuApp(this);
            Toast.makeText(this, "Start Shizuku, then come back and tap again", Toast.LENGTH_LONG).show();
            return;
        }
        if (ShizukuHelper.hasPermission()) {
            Toast.makeText(this, "Shizuku permission already granted", Toast.LENGTH_SHORT).show();
            return;
        }
        if (ShizukuHelper.shouldShowRationale()) {
            ShizukuHelper.openShizukuApp(this);
            Toast.makeText(this, "Allow this app inside Shizuku -> Authorized apps", Toast.LENGTH_LONG).show();
            return;
        }
        ShizukuHelper.requestPermission(REQUEST_CODE_SHIZUKU);
    }

    private void applyShizukuBoost() {
        if (!ShizukuHelper.hasPermission() || mShizukuBusy) {
            return;
        }
        mShizukuBusy = true;
        mTvShizukuLog.setText("Applying...");
        refreshShizukuState();
        final Context appCtx = getApplicationContext();
        new Thread(() -> {
            final String report = ShizukuHelper.applyBoost(appCtx);
            runOnUiThread(() -> {
                mShizukuBusy = false;
                mTvShizukuLog.setText(report);
                refreshShizukuState();
                refreshPermissionStates();
            });
        }).start();
    }

    private void pasteClipboardToNote() {
        int added = ClipboardWatcher.readClipboardNow(this);
        if (added > 0) {
            Toast.makeText(this, added + " link added to note", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "No new Google Drive / YouTube link in clipboard", Toast.LENGTH_SHORT).show();
        }
        updateNoteCounts();
    }

    private void updateNoteCounts() {
        if (mTvNoteCounts != null) {
            mTvNoteCounts.setText("G:" + LinkStore.getDriveCount(this) + "   Y:" + LinkStore.getYoutubeCount(this));
        }
    }

    @Override
    public void onLinksChanged() {
        runOnUiThread(this::updateNoteCounts);
    }

    private void refreshPermissionStates() {
        boolean overlayGranted = hasOverlayPermission();
        boolean accessibilityGranted = isAccessibilityServiceEnabled(this, AutoClickAccessibilityService.class);

        // Update Overlay Status
        if (overlayGranted) {
            mIvOverlayStatusIcon.setImageResource(R.drawable.ic_check_circle);
            mTvOverlayStatus.setText(R.string.status_granted);
            mTvOverlayStatus.setTextColor(getColor(R.color.accent_emerald));
            mBtnGrantOverlay.setEnabled(false);
            mBtnGrantOverlay.setText("Active");
            mBtnGrantOverlay.setAlpha(0.6f);
        } else {
            mIvOverlayStatusIcon.setImageResource(R.drawable.ic_warning);
            mTvOverlayStatus.setText(R.string.status_action_required);
            mTvOverlayStatus.setTextColor(getColor(R.color.accent_amber));
            mBtnGrantOverlay.setEnabled(true);
            mBtnGrantOverlay.setText("Grant");
            mBtnGrantOverlay.setAlpha(1.0f);
        }

        // Update Accessibility Status
        if (accessibilityGranted) {
            mIvAccessibilityStatusIcon.setImageResource(R.drawable.ic_check_circle);
            mTvAccessibilityStatus.setText(R.string.status_granted);
            mTvAccessibilityStatus.setTextColor(getColor(R.color.accent_emerald));
            mBtnEnableAccessibility.setEnabled(false);
            mBtnEnableAccessibility.setText("Active");
            mBtnEnableAccessibility.setAlpha(0.6f);
        } else {
            mIvAccessibilityStatusIcon.setImageResource(R.drawable.ic_warning);
            mTvAccessibilityStatus.setText(R.string.status_action_required);
            mTvAccessibilityStatus.setTextColor(getColor(R.color.accent_amber));
            mBtnEnableAccessibility.setEnabled(true);
            mBtnEnableAccessibility.setText("Enable");
            mBtnEnableAccessibility.setAlpha(1.0f);
        }

        // Update Overall Badge
        boolean isRunning = AutoClickAccessibilityService.isAutoClickRunning();
        if (isRunning) {
            mTvEngineStatusBadge.setText("RUNNING");
            mTvEngineStatusBadge.setTextColor(getColor(R.color.accent_emerald));
            mTvEngineStatusBadge.setBackgroundResource(R.drawable.bg_badge_granted);
        } else if (accessibilityGranted && overlayGranted) {
            mTvEngineStatusBadge.setText("READY");
            mTvEngineStatusBadge.setTextColor(getColor(R.color.accent_cyan));
            mTvEngineStatusBadge.setBackgroundResource(R.drawable.bg_badge_granted);
        } else {
            mTvEngineStatusBadge.setText("SETUP REQUIRED");
            mTvEngineStatusBadge.setTextColor(getColor(R.color.accent_amber));
            mTvEngineStatusBadge.setBackgroundResource(R.drawable.bg_badge_required);
        }
    }

    private boolean hasOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return Settings.canDrawOverlays(this);
        }
        return true;
    }

    private void openOverlayPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                Intent intent = new Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())
                );
                startActivityForResult(intent, REQUEST_CODE_OVERLAY);
            } catch (Exception e) {
                Log.w(TAG, "Failed to open package-specific overlay settings, opening general overlay list", e);
                Intent fallback = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
                startActivityForResult(fallback, REQUEST_CODE_OVERLAY);
            }
        } else {
            Toast.makeText(this, "Overlay permission not required on this Android version", Toast.LENGTH_SHORT).show();
        }
    }

    private void openAccessibilitySettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            startActivity(intent);
            Toast.makeText(this, "Find 'AutoClicker' and toggle it ON", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Log.e(TAG, "Cannot open accessibility settings", e);
            Toast.makeText(this, "Please open device Settings -> Accessibility", Toast.LENGTH_SHORT).show();
        }
    }

    private void startFloatingWidget() {
        if (!hasOverlayPermission()) {
            Toast.makeText(this, "Please grant Overlay Permission first!", Toast.LENGTH_SHORT).show();
            openOverlayPermissionSettings();
            return;
        }

        Intent serviceIntent = new Intent(this, FloatingWidgetService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent);
        } else {
            startService(serviceIntent);
        }
        Toast.makeText(this, "Floating widget launched!", Toast.LENGTH_SHORT).show();
    }

    private void dismissFloatingWidget() {
        Intent serviceIntent = new Intent(this, FloatingWidgetService.class);
        stopService(serviceIntent);
        Toast.makeText(this, "Floating widget dismissed", Toast.LENGTH_SHORT).show();
    }

    private void applySettings() {
        String phrase = mEtTargetPhrase.getText().toString().trim();
        if (phrase.isEmpty()) {
            Toast.makeText(this, "Target phrase cannot be empty", Toast.LENGTH_SHORT).show();
            return;
        }

        String intervalStr = mEtClickInterval.getText().toString().trim();
        long interval = AutoClickAccessibilityService.DEFAULT_CLICK_INTERVAL_MS;
        try {
            interval = Long.parseLong(intervalStr);
            if (interval < 50) interval = 50;
        } catch (NumberFormatException ignored) {
        }

        AutoClickAccessibilityService.setTargetPhrase(phrase);
        AutoClickAccessibilityService.setClickIntervalMs(interval);

        getSharedPreferences(AutoClickAccessibilityService.PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putString(AutoClickAccessibilityService.KEY_TARGET_PHRASE, phrase)
                .putLong(AutoClickAccessibilityService.KEY_CLICK_INTERVAL, interval)
                .apply();

        mBtnTestTarget.setText(phrase);

        Toast.makeText(this, "Settings applied: Target '" + phrase + "' at " + interval + "ms", Toast.LENGTH_SHORT).show();
    }

    /**
     * Clears all app data (preferences, cache, files, runtime engine state)
     * and immediately force-stops the application.
     */
    private void clearAllDataAndForceStop() {
        // 1. Halt auto-click engine and reset in-memory state
        AutoClickAccessibilityService.resetAllState();

        // 2. Stop floating widget overlay service
        stopService(new Intent(this, FloatingWidgetService.class));

        LinkStore.clearAll(this);

        // 3. Clear SharedPreferences synchronously
        getSharedPreferences(AutoClickAccessibilityService.PREFS_NAME, MODE_PRIVATE)
                .edit()
                .clear()
                .commit();

        // 4. Delete internal/external app files, cache, and databases
        deleteRecursively(getCacheDir());
        deleteRecursively(getCodeCacheDir());
        deleteRecursively(getFilesDir());
        deleteRecursively(getNoBackupFilesDir());
        deleteRecursively(getExternalCacheDir());
        deleteRecursively(getExternalFilesDir(null));

        File dataDir = getFilesDir() != null ? getFilesDir().getParentFile() : null;
        if (dataDir != null && dataDir.exists()) {
            deleteRecursively(new File(dataDir, "shared_prefs"));
            deleteRecursively(new File(dataDir, "databases"));
        }

        Toast.makeText(this, "All app data cleared. Force stopping...", Toast.LENGTH_SHORT).show();

        // 5. Ask Android ActivityManager to clear all user data and kill app process
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                am.clearApplicationUserData();
            }
        } catch (Exception e) {
            Log.w(TAG, "clearApplicationUserData fallback triggered", e);
        }

        // 6. Ensure task is removed and process is forcefully terminated
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                finishAndRemoveTask();
            } else {
                finishAffinity();
            }
        } catch (Exception ignored) {
        }

        Process.killProcess(Process.myPid());
        System.exit(0);
    }

    private void deleteRecursively(File fileOrDir) {
        if (fileOrDir == null || !fileOrDir.exists()) {
            return;
        }
        if (fileOrDir.isDirectory()) {
            File[] children = fileOrDir.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        fileOrDir.delete();
    }

    private void animateTargetClick(View view) {
        view.animate()
                .scaleX(0.94f)
                .scaleY(0.94f)
                .setDuration(70)
                .withEndAction(() -> view.animate().scaleX(1.0f).scaleY(1.0f).setDuration(70).start())
                .start();
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_CODE_POST_NOTIFICATIONS);
            }
        }
    }

    public static boolean isAccessibilityServiceEnabled(Context context, Class<?> accessibilityService) {
        ComponentName expectedComponentName = new ComponentName(context, accessibilityService);
        String enabledServicesSetting = Settings.Secure.getString(
                context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        );
        if (enabledServicesSetting == null) return false;

        TextUtils.SimpleStringSplitter colonSplitter = new TextUtils.SimpleStringSplitter(':');
        colonSplitter.setString(enabledServicesSetting);

        while (colonSplitter.hasNext()) {
            String componentNameString = colonSplitter.next();
            ComponentName enabledName = ComponentName.unflattenFromString(componentNameString);
            if (enabledName != null && enabledName.equals(expectedComponentName)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void onRunningStateChanged(boolean isRunning) {
        runOnUiThread(this::refreshPermissionStates);
    }

    @Override
    public void onClickPerformed(int totalClicks, String targetText, int x, int y) {
        runOnUiThread(() -> {
            mTvLastClickInfo.setText("Auto-click dispatched at (" + x + ", " + y + ") [Total: " + totalClicks + "]");
        });
    }

    @Override
    public void onClickCountReset() {
        runOnUiThread(() -> {
            mTestButtonClicks = 0;
            getSharedPreferences(AutoClickAccessibilityService.PREFS_NAME, MODE_PRIVATE)
                    .edit()
                    .putInt(KEY_TEST_CLICKS, 0)
                    .apply();
            mTvTestStats.setText("Clicks: 0");
            mTvLastClickInfo.setText("Counter reset — next auto-click will count from 1");
        });
    }
}
