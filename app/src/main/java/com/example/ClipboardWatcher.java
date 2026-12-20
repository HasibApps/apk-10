package com.example;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;

/**
 * ClipboardWatcher listens for clipboard changes all the time and sends every new
 * Google Drive / YouTube video link to {@link LinkStore}.
 *
 * Android 10+ only lets the focused app read the clipboard. So when the clipboard changes
 * while another app is in front, a 1x1 invisible overlay window is shown for a split second:
 * it takes window focus, reads the clipboard and removes itself.
 */
public final class ClipboardWatcher {

    private static final String TAG = "ClipboardWatcher";
    private static ClipboardWatcher sInstance;

    private final Context mAppContext;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final ClipboardManager mClipboard;
    private View mFocusView;
    private boolean mStarted = false;

    private final ClipboardManager.OnPrimaryClipChangedListener mListener = this::onClipChanged;

    private ClipboardWatcher(Context ctx) {
        mAppContext = ctx.getApplicationContext();
        mClipboard = (ClipboardManager) mAppContext.getSystemService(Context.CLIPBOARD_SERVICE);
    }

    public static synchronized void start(Context ctx) {
        if (sInstance == null) {
            sInstance = new ClipboardWatcher(ctx);
        }
        sInstance.startInternal();
    }

    public static synchronized void stop() {
        if (sInstance != null) {
            sInstance.stopInternal();
        }
    }

    private void startInternal() {
        if (mStarted || mClipboard == null) return;
        mClipboard.addPrimaryClipChangedListener(mListener);
        mStarted = true;
        Log.i(TAG, "Clipboard watcher started");
    }

    private void stopInternal() {
        if (!mStarted || mClipboard == null) return;
        mClipboard.removePrimaryClipChangedListener(mListener);
        removeFocusView();
        mStarted = false;
    }

    private void onClipChanged() {
        // 1) Direct read (works on Android 9-, or when this app happens to be focused)
        if (readClipboardNow(mAppContext) > 0) return;
        // 2) Background read: borrow window focus for a moment
        mHandler.postDelayed(this::readWithFocusWindow, 60);
    }

    /**
     * Reads the clipboard right now and stores any detected links.
     * Safe to call from an Activity that currently has focus.
     *
     * @return number of newly added links
     */
    public static int readClipboardNow(Context ctx) {
        return readClipboardNow(ctx, false);
    }

    /** @param passive true if this is only a look at the clipboard (e.g. page got focus). */
    public static int readClipboardNow(Context ctx, boolean passive) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return 0;
            ClipData clip = cm.getPrimaryClip();
            if (clip == null) return 0;
            int added = 0;
            for (int i = 0; i < clip.getItemCount(); i++) {
                CharSequence text = clip.getItemAt(i).coerceToText(ctx);
                added += LinkStore.ingestText(ctx, text, passive);
            }
            return added;
        } catch (Exception e) {
            Log.w(TAG, "Clipboard read failed", e);
            return 0;
        }
    }

    private void readWithFocusWindow() {
        if (mFocusView != null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(mAppContext)) return;

        final WindowManager wm = (WindowManager) mAppContext.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;

        final View view = new View(mAppContext) {
            @Override
            public void onWindowFocusChanged(boolean hasWindowFocus) {
                super.onWindowFocusChanged(hasWindowFocus);
                if (hasWindowFocus) {
                    readClipboardNow(mAppContext);
                    mHandler.post(ClipboardWatcher.this::removeFocusView);
                }
            }
        };

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                1, 1, type,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
                PixelFormat.TRANSLUCENT);
        lp.gravity = android.view.Gravity.TOP | android.view.Gravity.START;

        try {
            wm.addView(view, lp);
            mFocusView = view;
            // Safety: always remove the helper window
            mHandler.postDelayed(this::removeFocusView, 800);
        } catch (Exception e) {
            Log.w(TAG, "Could not add focus window", e);
        }
    }

    private void removeFocusView() {
        if (mFocusView == null) return;
        try {
            WindowManager wm = (WindowManager) mAppContext.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null && mFocusView.isAttachedToWindow()) {
                wm.removeView(mFocusView);
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not remove focus window", e);
        }
        mFocusView = null;
    }
}
