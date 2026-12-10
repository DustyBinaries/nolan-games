package com.nolan.tubo;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.VideoView;

/** Asks the server to prepare the video, polls until ready, then plays it. */
public class PlayerActivity extends Activity {
    private final Handler handler = new Handler();
    private VideoView video;
    private TextView status;
    private String id;
    private boolean stopped;
    private int tries;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        id = getIntent().getStringExtra("id");
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        video = new VideoView(this);
        video.setMediaController(new MediaController(this));
        root.addView(video, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.FILL_PARENT,
            ViewGroup.LayoutParams.FILL_PARENT, Gravity.CENTER));
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(18);
        status.setText("Preparando o video...");
        root.addView(status, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        setContentView(root);
        video.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() {
            public boolean onError(android.media.MediaPlayer mp, int what, int extra) {
                status.setText("Nao foi possivel tocar.");
                status.setVisibility(android.view.View.VISIBLE);
                return true;
            }
        });
        video.setOnCompletionListener(new android.media.MediaPlayer.OnCompletionListener() {
            public void onCompletion(android.media.MediaPlayer mp) { finish(); }
        });
        poll("prepare");
    }

    /** First call uses "prepare" (starts the job), later ones "status". */
    private void poll(final String kind) {
        new Thread(new Runnable() {
            public void run() {
                String s;
                try { s = Api.state(PlayerActivity.this, kind, id); } catch (Exception e) { s = "error: " + e; }
                final String state = s;
                handler.post(new Runnable() { public void run() { onState(state); } });
            }
        }).start();
    }

    private void onState(String s) {
        if (stopped) return;
        if (s.equals("ready")) {
            status.setVisibility(android.view.View.GONE);
            video.setVideoURI(android.net.Uri.parse(Api.server(this) + "/video/" + id + ".mp4"));
            video.start();
        } else if (s.startsWith("error")) {
            status.setText("Erro no servidor.");
        } else if (++tries > 600) {
            status.setText("Demorou demais.");
        } else {
            status.setText("Preparando o video" + "...".substring(0, 1 + tries % 3));
            handler.postDelayed(new Runnable() { public void run() { poll("status"); } }, 2000);
        }
    }

    @Override protected void onStop() {
        super.onStop();
        stopped = true;
        video.stopPlayback();
        finish();
    }
}
