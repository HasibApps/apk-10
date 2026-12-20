package com.example;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONArray;

/**
 * LinkStore keeps the ordered Google Drive and YouTube video links collected from the
 * clipboard. Links are persisted in SharedPreferences so the note page survives restarts.
 */
public final class LinkStore {

    private static final String TAG = "LinkStore";
    private static final String PREFS = "link_notes_prefs";
    private static final String KEY_DRIVE = "drive_links";
    private static final String KEY_YOUTUBE = "youtube_links";
    private static final String KEY_IGNORED = "ignored_links";

    public static final int TYPE_NONE = 0;
    public static final int TYPE_DRIVE = 1;
    public static final int TYPE_YOUTUBE = 2;

    public interface Listener {
        void onLinksChanged();
    }

    // Any http(s) URL inside the copied text
    private static final Pattern URL_PATTERN = Pattern.compile("https?://[^\\s\"'<>]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern DRIVE_PATTERN = Pattern.compile(
            "^https?://(drive|docs)\\.google\\.com/.+", Pattern.CASE_INSENSITIVE);
    private static final Pattern YOUTUBE_PATTERN = Pattern.compile(
            "^https?://((www|m|music)\\.)?(youtube\\.com/(watch|shorts|live|embed)|youtu\\.be/).+",
            Pattern.CASE_INSENSITIVE);

    private static final List<Listener> sListeners = new CopyOnWriteArrayList<>();
    private static final List<String> sDrive = new ArrayList<>();
    private static final List<String> sYoutube = new ArrayList<>();
    // Links deleted by the user. Passive clipboard reads (page opened) must not bring them back.
    private static final Set<String> sIgnored = new HashSet<>();
    private static boolean sLoaded = false;

    private LinkStore() {
    }

    public static void addListener(Listener l) {
        if (l != null && !sListeners.contains(l)) {
            sListeners.add(l);
        }
    }

    public static void removeListener(Listener l) {
        sListeners.remove(l);
    }

    private static synchronized void ensureLoaded(Context ctx) {
        if (sLoaded) return;
        SharedPreferences prefs = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        readInto(prefs.getString(KEY_DRIVE, "[]"), sDrive);
        readInto(prefs.getString(KEY_YOUTUBE, "[]"), sYoutube);
        List<String> ign = new ArrayList<>();
        readInto(prefs.getString(KEY_IGNORED, "[]"), ign);
        sIgnored.clear();
        sIgnored.addAll(ign);
        sLoaded = true;
    }

    private static void readInto(String json, List<String> target) {
        target.clear();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                target.add(arr.getString(i));
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not parse stored links", e);
        }
    }

    private static void persist(Context ctx) {
        SharedPreferences.Editor ed = ctx.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        ed.putString(KEY_DRIVE, new JSONArray(sDrive).toString());
        ed.putString(KEY_YOUTUBE, new JSONArray(sYoutube).toString());
        ed.putString(KEY_IGNORED, new JSONArray(new ArrayList<>(sIgnored)).toString());
        ed.apply();
    }

    public static int classify(String url) {
        if (url == null) return TYPE_NONE;
        if (DRIVE_PATTERN.matcher(url).matches()) return TYPE_DRIVE;
        if (YOUTUBE_PATTERN.matcher(url).matches()) return TYPE_YOUTUBE;
        return TYPE_NONE;
    }

    /**
     * Extracts every Google Drive / YouTube video link from the given clipboard text
     * (in order) and appends the ones that are not already stored.
     *
     * @return number of newly added links
     */
    public static int ingestText(Context ctx, CharSequence text) {
        return ingestText(ctx, text, false);
    }

    /**
     * @param passive true when the text was only found by looking at the clipboard (not a new
     *                copy action). Passive reads never re-add links the user has deleted.
     */
    public static int ingestText(Context ctx, CharSequence text, boolean passive) {
        if (text == null || text.length() == 0) return 0;
        ensureLoaded(ctx);
        int added = 0;
        synchronized (LinkStore.class) {
            Matcher m = URL_PATTERN.matcher(text);
            while (m.find()) {
                String url = stripTrailingPunctuation(m.group());
                int type = classify(url);
                if (type != TYPE_NONE && sIgnored.contains(url)) {
                    if (passive) continue;
                    sIgnored.remove(url); // user copied it again on purpose
                }
                if (type == TYPE_DRIVE && !sDrive.contains(url)) {
                    sDrive.add(url);
                    added++;
                } else if (type == TYPE_YOUTUBE && !sYoutube.contains(url)) {
                    sYoutube.add(url);
                    added++;
                }
            }
            if (added > 0) {
                persist(ctx);
            }
        }
        if (added > 0) {
            notifyChanged();
        }
        return added;
    }

    private static String stripTrailingPunctuation(String url) {
        int end = url.length();
        while (end > 0 && ".,;:!?)]}".indexOf(url.charAt(end - 1)) >= 0) {
            end--;
        }
        return url.substring(0, end);
    }

    public static synchronized List<String> getDriveLinks(Context ctx) {
        ensureLoaded(ctx);
        return new ArrayList<>(sDrive);
    }

    public static synchronized List<String> getYoutubeLinks(Context ctx) {
        ensureLoaded(ctx);
        return new ArrayList<>(sYoutube);
    }

    public static synchronized int getDriveCount(Context ctx) {
        ensureLoaded(ctx);
        return sDrive.size();
    }

    public static synchronized int getYoutubeCount(Context ctx) {
        ensureLoaded(ctx);
        return sYoutube.size();
    }

    public static void clear(Context ctx, int type) {
        ensureLoaded(ctx);
        synchronized (LinkStore.class) {
            if (type == TYPE_DRIVE) {
                sIgnored.addAll(sDrive);
                sDrive.clear();
            } else if (type == TYPE_YOUTUBE) {
                sIgnored.addAll(sYoutube);
                sYoutube.clear();
            }
            persist(ctx);
        }
        notifyChanged();
    }

    public static void clearAll(Context ctx) {
        ensureLoaded(ctx);
        synchronized (LinkStore.class) {
            sIgnored.addAll(sDrive);
            sIgnored.addAll(sYoutube);
            sDrive.clear();
            sYoutube.clear();
            persist(ctx);
        }
        notifyChanged();
    }

    private static void notifyChanged() {
        for (Listener l : sListeners) {
            try {
                l.onLinksChanged();
            } catch (Exception e) {
                Log.e(TAG, "Listener error", e);
            }
        }
    }

    /** Converts digits to Bengali numerals (15 -> ১৫). */
    public static String toBengaliDigits(int number) {
        String s = String.valueOf(number);
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c >= '0' && c <= '9') sb.append((char) ('\u09E6' + (c - '0')));
            else sb.append(c);
        }
        return sb.toString();
    }
}
