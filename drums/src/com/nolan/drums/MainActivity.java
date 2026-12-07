package com.nolan.drums;

import android.app.Activity;
import android.media.AudioManager;
import android.os.Bundle;

public class MainActivity extends Activity {
    private DrumView view;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        view = new DrumView(this);
        setContentView(view);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        view.release();
    }
}
