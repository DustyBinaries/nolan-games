package com.nolan.pacman;

import android.app.Activity;
import android.os.Bundle;

public class MainActivity extends Activity {
    private PacmanView view;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        view = new PacmanView(this);
        setContentView(view);
    }

    @Override
    protected void onPause() {
        super.onPause();
        view.pause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        view.release();
    }
}
