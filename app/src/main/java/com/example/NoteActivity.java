package com.example;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * NoteActivity shows every collected Google Drive link and YouTube video link
 * (in the order they were copied), one link per line, with a copy-all button per section.
 */
public class NoteActivity extends Activity implements LinkStore.Listener {

    private TextView mTvDriveTitle;
    private TextView mTvDriveLinks;
    private TextView mTvYoutubeTitle;
    private TextView mTvYoutubeLinks;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_note);

        mTvDriveTitle = findViewById(R.id.tv_drive_title);
        mTvDriveLinks = findViewById(R.id.tv_drive_links);
        mTvYoutubeTitle = findViewById(R.id.tv_youtube_title);
        mTvYoutubeLinks = findViewById(R.id.tv_youtube_links);

        findViewById(R.id.btn_note_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_copy_drive).setOnClickListener(v -> copyAll(LinkStore.TYPE_DRIVE));
        findViewById(R.id.btn_copy_youtube).setOnClickListener(v -> copyAll(LinkStore.TYPE_YOUTUBE));
        findViewById(R.id.btn_clear_drive).setOnClickListener(v -> LinkStore.clear(this, LinkStore.TYPE_DRIVE));
        findViewById(R.id.btn_clear_youtube).setOnClickListener(v -> LinkStore.clear(this, LinkStore.TYPE_YOUTUBE));

        ClipboardWatcher.start(this);
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        LinkStore.addListener(this);
        refresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        LinkStore.removeListener(this);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            // Page is in front, so the clipboard can be read directly
            ClipboardWatcher.readClipboardNow(this, true);
        }
    }

    @Override
    public void onLinksChanged() {
        runOnUiThread(this::refresh);
    }

    private void refresh() {
        List<String> drive = LinkStore.getDriveLinks(this);
        List<String> youtube = LinkStore.getYoutubeLinks(this);

        mTvDriveTitle.setText("Google Drive Links, " + LinkStore.toBengaliDigits(drive.size()) + "\u099F\u09BF");
        mTvYoutubeTitle.setText("YouTube video Links, " + LinkStore.toBengaliDigits(youtube.size()) + "\u099F\u09BF");

        mTvDriveLinks.setText(drive.isEmpty() ? "-" : TextUtilsJoin.join("\n", drive));
        mTvYoutubeLinks.setText(youtube.isEmpty() ? "-" : TextUtilsJoin.join("\n", youtube));
    }

    private void copyAll(int type) {
        List<String> links = type == LinkStore.TYPE_DRIVE
                ? LinkStore.getDriveLinks(this)
                : LinkStore.getYoutubeLinks(this);
        if (links.isEmpty()) {
            Toast.makeText(this, "No links to copy", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("links", TextUtilsJoin.join("\n", links)));
            Toast.makeText(this, links.size() + " links copied", Toast.LENGTH_SHORT).show();
        }
    }

    /** Tiny join helper (String.join on a List needs API 26, minSdk is 24). */
    public static final class TextUtilsJoin {
        public static String join(String sep, List<String> items) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < items.size(); i++) {
                if (i > 0) sb.append(sep);
                sb.append(items.get(i));
            }
            return sb.toString();
        }
    }
}
