package com.example;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * AutoClickAccessibilityService is the core engine responsible for scanning
 * the on-screen UI node hierarchy for target buttons (e.g. "Copy Link")
 * and executing a single high-speed synthetic touch gesture per appearance.
 */
public class AutoClickAccessibilityService extends AccessibilityService {

    private static final String TAG = "AutoClickService";

    public static final String PREFS_NAME = "autoclicker_prefs";
    public static final String KEY_TARGET_PHRASE = "target_phrase";
    public static final String KEY_CLICK_INTERVAL = "click_interval";
    public static final String DEFAULT_TARGET_PHRASE = "Copy Link";
    public static final long DEFAULT_CLICK_INTERVAL_MS = 200L;

    public static final String ACTION_START = "com.example.ACTION_START_AUTO_CLICK";
    public static final String ACTION_STOP = "com.example.ACTION_STOP_AUTO_CLICK";
    public static final String ACTION_UPDATE_CONFIG = "com.example.ACTION_UPDATE_CONFIG";
    public static final String EXTRA_TARGET = "extra_target";
    public static final String EXTRA_INTERVAL = "extra_interval";

    public interface AutoClickListener {
        void onRunningStateChanged(boolean isRunning);
        void onClickPerformed(int totalClicks, String targetText, int x, int y);
        void onClickCountReset();
    }

    private static AutoClickAccessibilityService sInstance = null;
    private static volatile boolean sIsRunning = false;
    private static volatile String sTargetPhrase = DEFAULT_TARGET_PHRASE;
    private static volatile long sClickIntervalMs = DEFAULT_CLICK_INTERVAL_MS;
    private static volatile int sTotalClicks = 0;

    private static final List<AutoClickListener> sListeners = new CopyOnWriteArrayList<>();

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private long mLastClickTimestamp = 0;
    private boolean mIsTargetCurrentlyClicked = false;
    private int mLastClickedWindowId = -1;
    private volatile boolean mGestureInFlight = false;
    private Vibrator mVibrator;

    private final Runnable mPeriodicScanner = new Runnable() {
        @Override
        public void run() {
            if (sIsRunning) {
                performScanAndClick();
                mHandler.postDelayed(this, Math.max(80, sClickIntervalMs / 2));
            }
        }
    };

    public static AutoClickAccessibilityService getInstance() {
        return sInstance;
    }

    public static boolean isServiceConnected() {
        return sInstance != null;
    }

    public static boolean isAutoClickRunning() {
        return sIsRunning;
    }

    public static String getTargetPhrase() {
        return sTargetPhrase;
    }

    public static void setTargetPhrase(String phrase) {
        if (phrase != null && !phrase.trim().isEmpty()) {
            sTargetPhrase = phrase.trim();
            if (sInstance != null) {
                sInstance.mIsTargetCurrentlyClicked = false;
                sInstance.mLastClickedWindowId = -1;
            }
        }
    }

    public static long getClickIntervalMs() {
        return sClickIntervalMs;
    }

    public static void setClickIntervalMs(long intervalMs) {
        if (intervalMs >= 50) {
            sClickIntervalMs = intervalMs;
        }
    }

    public static int getTotalClicks() {
        return sTotalClicks;
    }

    public static void resetClickCount() {
        sTotalClicks = 0;
        notifyClickCountReset();
    }

    public static synchronized void resetAllState() {
        sIsRunning = false;
        sTotalClicks = 0;
        sTargetPhrase = DEFAULT_TARGET_PHRASE;
        sClickIntervalMs = DEFAULT_CLICK_INTERVAL_MS;
        if (sInstance != null) {
            sInstance.mIsTargetCurrentlyClicked = false;
            sInstance.mLastClickedWindowId = -1;
            sInstance.mGestureInFlight = false;
            sInstance.stopScannerLoop();
        }
        notifyStateChanged(false);
        notifyClickCountReset();
    }

    public static void addListener(AutoClickListener listener) {
        if (listener != null && !sListeners.contains(listener)) {
            sListeners.add(listener);
            listener.onRunningStateChanged(sIsRunning);
        }
    }

    public static void removeListener(AutoClickListener listener) {
        if (listener != null) {
            sListeners.remove(listener);
        }
    }

    private static void notifyStateChanged(boolean isRunning) {
        for (AutoClickListener listener : sListeners) {
            try {
                listener.onRunningStateChanged(isRunning);
            } catch (Exception e) {
                Log.e(TAG, "Error notifying state change", e);
            }
        }
    }

    private static void notifyClickPerformed(int totalClicks, String targetText, int x, int y) {
        for (AutoClickListener listener : sListeners) {
            try {
                listener.onClickPerformed(totalClicks, targetText, x, y);
            } catch (Exception e) {
                Log.e(TAG, "Error notifying click event", e);
            }
        }
    }

    private static void notifyClickCountReset() {
        for (AutoClickListener listener : sListeners) {
            try {
                listener.onClickCountReset();
            } catch (Exception e) {
                Log.e(TAG, "Error notifying click count reset", e);
            }
        }
    }

    public static synchronized void startAutoClick() {
        sIsRunning = true;
        if (sInstance != null) {
            sInstance.mIsTargetCurrentlyClicked = false;
            sInstance.mLastClickedWindowId = -1;
            sInstance.mGestureInFlight = false;
            sInstance.startScannerLoop();
        }
        notifyStateChanged(true);
    }

    public static synchronized void stopAutoClick() {
        sIsRunning = false;
        if (sInstance != null) {
            sInstance.mIsTargetCurrentlyClicked = false;
            sInstance.mLastClickedWindowId = -1;
            sInstance.mGestureInFlight = false;
            sInstance.stopScannerLoop();
        }
        notifyStateChanged(false);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        sInstance = this;
        mVibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        loadSavedConfig();
        // Always-on link note: collect Google Drive / YouTube links copied to the clipboard
        ClipboardWatcher.start(getApplicationContext());
        Log.i(TAG, "AutoClickAccessibilityService connected successfully.");
        notifyStateChanged(sIsRunning);
    }

    private void loadSavedConfig() {
        try {
            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            String savedPhrase = prefs.getString(KEY_TARGET_PHRASE, DEFAULT_TARGET_PHRASE);
            long savedInterval = prefs.getLong(KEY_CLICK_INTERVAL, DEFAULT_CLICK_INTERVAL_MS);
            if (savedPhrase != null && !savedPhrase.trim().isEmpty()) {
                sTargetPhrase = savedPhrase.trim();
            }
            if (savedInterval >= 50) {
                sClickIntervalMs = savedInterval;
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not load saved config", e);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_START.equals(action)) {
                startAutoClick();
            } else if (ACTION_STOP.equals(action)) {
                stopAutoClick();
            } else if (ACTION_UPDATE_CONFIG.equals(action)) {
                String target = intent.getStringExtra(EXTRA_TARGET);
                if (target != null) {
                    setTargetPhrase(target);
                }
                long interval = intent.getLongExtra(EXTRA_INTERVAL, sClickIntervalMs);
                setClickIntervalMs(interval);
            }
        }
        return START_STICKY;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!sIsRunning || event == null) {
            return;
        }

        int eventType = event.getEventType();
        if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                || eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            performScanAndClick();
        }
    }

    private synchronized void startScannerLoop() {
        mHandler.removeCallbacks(mPeriodicScanner);
        mHandler.post(mPeriodicScanner);
    }

    private synchronized void stopScannerLoop() {
        mHandler.removeCallbacks(mPeriodicScanner);
    }

    /**
     * Scans active and interactive windows for a node matching the target phrase.
     * Fires exactly ONE click per appearance: once clicked, waits until the target
     * disappears from screen before clicking again when it reappears.
     */
    private synchronized void performScanAndClick() {
        if (!sIsRunning) {
            return;
        }

        long now = SystemClock.uptimeMillis();
        if (mGestureInFlight) {
            // Safety timeout in case callback wasn't received
            if (now - mLastClickTimestamp < 1200) {
                return;
            }
            mGestureInFlight = false;
        }

        AccessibilityNodeInfo foundTarget = null;
        int foundWindowId = -1;
        boolean scannedAnyWindow = false;

        AccessibilityNodeInfo rootNode = getRootInActiveWindow();
        if (rootNode != null) {
            scannedAnyWindow = true;
            foundTarget = findMatchingNode(rootNode, sTargetPhrase);
            if (foundTarget != null) {
                foundWindowId = rootNode.getWindowId();
                if (foundTarget != rootNode) {
                    rootNode.recycle();
                }
            } else {
                rootNode.recycle();
            }
        }

        // If not found in active root, inspect all interactive windows
        if (foundTarget == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                List<AccessibilityWindowInfo> windows = getWindows();
                if (windows != null) {
                    for (AccessibilityWindowInfo window : windows) {
                        if (window.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) {
                            continue;
                        }
                        AccessibilityNodeInfo windowRoot = window.getRoot();
                        if (windowRoot != null) {
                            scannedAnyWindow = true;
                            AccessibilityNodeInfo match = findMatchingNode(windowRoot, sTargetPhrase);
                            if (match != null) {
                                foundTarget = match;
                                foundWindowId = window.getId();
                                if (match != windowRoot) {
                                    windowRoot.recycle();
                                }
                                break;
                            }
                            windowRoot.recycle();
                        }
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Error querying windows", e);
            }
        }

        if (foundTarget != null) {
            try {
                // Only click if this target hasn't already been clicked during its current appearance
                // (or if it appeared in a brand-new window ID)
                boolean sameAppearance = mIsTargetCurrentlyClicked
                        && (foundWindowId == -1 || mLastClickedWindowId == -1 || foundWindowId == mLastClickedWindowId);

                if (sameAppearance) {
                    return;
                }

                // Respect minimum interval between separate appearances
                if (now - mLastClickTimestamp < sClickIntervalMs) {
                    return;
                }

                if (executeClickOnNode(foundTarget)) {
                    mIsTargetCurrentlyClicked = true;
                    mLastClickedWindowId = foundWindowId;
                }
            } finally {
                foundTarget.recycle();
            }
        } else if (scannedAnyWindow) {
            // Target disappeared from screen; arm for single click on next reappearance
            mIsTargetCurrentlyClicked = false;
            mLastClickedWindowId = -1;
        }
    }

    private AccessibilityNodeInfo findMatchingNode(AccessibilityNodeInfo node, String targetText) {
        if (node == null) return null;

        if (node.isVisibleToUser() && !isEditableInput(node)) {
            CharSequence text = node.getText();
            if (matchesTarget(text, targetText)) {
                return node;
            }

            CharSequence desc = node.getContentDescription();
            if (matchesTarget(desc, targetText)) {
                return node;
            }
        }

        int childCount = node.getChildCount();
        for (int i = 0; i < childCount; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                AccessibilityNodeInfo match = findMatchingNode(child, targetText);
                if (match != null) {
                    if (match != child) {
                        child.recycle();
                    }
                    return match;
                }
                child.recycle();
            }
        }
        return null;
    }

    private boolean isEditableInput(AccessibilityNodeInfo node) {
        if (node.isEditable()) {
            return true;
        }
        CharSequence className = node.getClassName();
        return className != null && "android.widget.EditText".contentEquals(className);
    }

    private boolean matchesTarget(CharSequence source, String target) {
        if (source == null || target == null) return false;
        String s = source.toString().trim().toLowerCase();
        String t = target.trim().toLowerCase();
        return !t.isEmpty() && (s.equals(t) || s.contains(t));
    }

    /**
     * Performs exactly ONE instant click via dispatchGesture (with native action fallback
     * only if gesture dispatch is unavailable or rejected).
     */
    private boolean executeClickOnNode(AccessibilityNodeInfo node) {
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);

        if (bounds.isEmpty() || bounds.width() <= 0 || bounds.height() <= 0) {
            return false;
        }

        final int x = bounds.centerX();
        final int y = bounds.centerY();

        mLastClickTimestamp = SystemClock.uptimeMillis();

        boolean clicked = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            clicked = dispatchClickGesture(x, y);
        }

        if (!clicked) {
            clicked = performNativeClick(node);
        }

        if (clicked) {
            triggerHapticFeedback();
            sTotalClicks++;
            Log.d(TAG, "Auto-clicked '" + sTargetPhrase + "' ONCE at (" + x + ", " + y + "). Total: " + sTotalClicks);
            notifyClickPerformed(sTotalClicks, sTargetPhrase, x, y);
        }

        return clicked;
    }

    private boolean performNativeClick(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo current = node;
        while (current != null) {
            if (current.isClickable()) {
                boolean result = current.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                if (current != node) {
                    current.recycle();
                }
                return result;
            }
            AccessibilityNodeInfo parent = current.getParent();
            if (current != node) {
                current.recycle();
            }
            current = parent;
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    private boolean dispatchClickGesture(int x, int y) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return false;
        }

        Path clickPath = new Path();
        clickPath.moveTo(x, y);

        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(clickPath, 0, 25);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(stroke)
                .build();

        mGestureInFlight = true;
        boolean dispatched = dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);
                mGestureInFlight = false;
                Log.v(TAG, "Gesture dispatch completed at (" + x + ", " + y + ")");
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);
                mGestureInFlight = false;
                Log.w(TAG, "Gesture dispatch cancelled at (" + x + ", " + y + ")");
            }
        }, null);

        if (!dispatched) {
            mGestureInFlight = false;
        }
        return dispatched;
    }

    private void triggerHapticFeedback() {
        if (mVibrator != null && mVibrator.hasVibrator()) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    mVibrator.vibrate(VibrationEffect.createOneShot(35, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    mVibrator.vibrate(35);
                }
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void onInterrupt() {
        Log.w(TAG, "AutoClickAccessibilityService interrupted.");
        sIsRunning = false;
        mIsTargetCurrentlyClicked = false;
        mGestureInFlight = false;
        stopScannerLoop();
        notifyStateChanged(false);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        sIsRunning = false;
        mIsTargetCurrentlyClicked = false;
        mGestureInFlight = false;
        stopScannerLoop();
        sInstance = null;
        Log.i(TAG, "AutoClickAccessibilityService destroyed.");
    }
}
