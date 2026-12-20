package com.example;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;

import rikka.shizuku.Shizuku;

/**
 * ShizukuHelper lets the app run a few shell-level commands through Shizuku
 * (ADB shell power, or root if Shizuku itself was started with root) so Android
 * stops killing / restricting the app in the background.
 */
public final class ShizukuHelper {

    private static final String TAG = "ShizukuHelper";
    public static final String SHIZUKU_PACKAGE = "moe.shizuku.privileged.api";
    public static final String PREF_AUTO_APPLY = "shizuku_auto_apply";

    private ShizukuHelper() {
    }

    public static boolean isInstalled(Context ctx) {
        try {
            ctx.getPackageManager().getPackageInfo(SHIZUKU_PACKAGE, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isRunning() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean hasPermission() {
        try {
            return isRunning() && !Shizuku.isPreV11()
                    && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean shouldShowRationale() {
        try {
            return Shizuku.shouldShowRequestPermissionRationale();
        } catch (Throwable t) {
            return false;
        }
    }

    public static void requestPermission(int requestCode) {
        try {
            Shizuku.requestPermission(requestCode);
        } catch (Throwable t) {
            Log.w(TAG, "requestPermission failed", t);
        }
    }

    /** 0 = root, 2000 = ADB shell, -1 = unknown. */
    public static int getShizukuUid() {
        try {
            return Shizuku.getUid();
        } catch (Throwable t) {
            return -1;
        }
    }

    public static void openShizukuApp(Context ctx) {
        try {
            Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(SHIZUKU_PACKAGE);
            if (launch == null) {
                launch = new Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"));
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(launch);
        } catch (Exception e) {
            Log.w(TAG, "Cannot open Shizuku", e);
        }
    }

    /** Runs one shell command with Shizuku privileges and returns its output (must run off the main thread). */
    public static String run(String command) throws Exception {
        // Shizuku.newProcess is private since API 13, so it is called via reflection.
        Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        Process p = (Process) m.invoke(null, new String[]{"sh", "-c", command}, null, null);
        StringBuilder out = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            String line;
            while ((line = r.readLine()) != null) out.append(line).append('\n');
        }
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getErrorStream()))) {
            String line;
            while ((line = r.readLine()) != null) out.append(line).append('\n');
        }
        p.waitFor();
        return out.toString().trim();
    }

    /**
     * Grants the permissions / exemptions that keep the app alive in the background.
     * Must run off the main thread.
     *
     * @return short human readable report
     */
    public static String applyBoost(Context ctx) {
        final String pkg = ctx.getPackageName();
        String[][] steps = {
                {"Notifications", "pm grant " + pkg + " android.permission.POST_NOTIFICATIONS"},
                {"Secure settings access", "pm grant " + pkg + " android.permission.WRITE_SECURE_SETTINGS"},
                {"Clipboard in background", "pm grant " + pkg + " android.permission.READ_CLIPBOARD_IN_BACKGROUND"},
                {"Clipboard app-op", "appops set " + pkg + " READ_CLIPBOARD allow"},
                {"Draw over apps", "appops set " + pkg + " SYSTEM_ALERT_WINDOW allow"},
                {"Run in background", "appops set " + pkg + " RUN_IN_BACKGROUND allow"},
                {"Run any in background", "appops set " + pkg + " RUN_ANY_IN_BACKGROUND allow"},
                {"Battery optimisation off", "dumpsys deviceidle whitelist +" + pkg},
        };

        StringBuilder report = new StringBuilder();
        int ok = 0;
        for (String[] step : steps) {
            try {
                String out = run(step[1]);
                String lower = out.toLowerCase();
                boolean failed = lower.contains("exception") || lower.contains("error")
                        || lower.contains("unknown") || lower.contains("not a changeable")
                        || lower.contains("has not requested");
                if (failed) {
                    report.append("✗ ").append(step[0]).append('\n');
                } else {
                    ok++;
                    report.append("✓ ").append(step[0]).append('\n');
                }
            } catch (Throwable t) {
                report.append("✗ ").append(step[0]).append('\n');
                Log.w(TAG, "Step failed: " + step[0], t);
            }
        }

        // Make sure the accessibility (auto-click) service is switched on
        try {
            if (!MainActivity.isAccessibilityServiceEnabled(ctx, AutoClickAccessibilityService.class)) {
                String comp = new ComponentName(ctx, AutoClickAccessibilityService.class).flattenToString();
                String current = Settings.Secure.getString(ctx.getContentResolver(),
                        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
                String value = (current == null || current.trim().isEmpty()) ? comp : current + ":" + comp;
                run("settings put secure enabled_accessibility_services " + value);
                run("settings put secure accessibility_enabled 1");
                ok++;
                report.append("✓ Accessibility service switched on\n");
            } else {
                report.append("✓ Accessibility service already on\n");
            }
        } catch (Throwable t) {
            report.append("✗ Accessibility service\n");
            Log.w(TAG, "Accessibility enable failed", t);
        }

        report.append(ok).append(" step(s) applied");
        return report.toString();
    }
}
