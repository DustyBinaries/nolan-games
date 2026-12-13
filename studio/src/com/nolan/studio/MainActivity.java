package com.nolan.studio;

import android.app.Activity;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Bundle;
import android.view.KeyEvent;

public class MainActivity extends Activity {
    private final Song song = new Song();
    private Engine engine;
    private StudioView view;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        String saved = getSharedPreferences("studio", 0).getString("song", null);
        if (saved != null) song.load(saved);
        Engine.buildSamples();
        engine = new Engine(song);
        view = new StudioView(this, song, engine);
        setContentView(view);
    }

    @Override
    protected void onResume() {
        super.onResume();
        engine.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        engine.stop();
        view.onStopped();
        SharedPreferences.Editor e = getSharedPreferences("studio", 0).edit();
        e.putString("song", song.save());
        e.commit();
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent ev) {
        if (code == KeyEvent.KEYCODE_MENU) { view.clearPattern(); return true; }
        return super.onKeyDown(code, ev);
    }
}
