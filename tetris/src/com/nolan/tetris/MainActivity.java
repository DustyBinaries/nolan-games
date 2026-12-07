package com.nolan.tetris;

import android.app.Activity;
import android.os.Bundle;

public class MainActivity extends Activity {
    private TetrisView view;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        view = new TetrisView(this);
        setContentView(view);
    }

    @Override
    protected void onPause() {
        super.onPause();
        view.pause();
    }
}
