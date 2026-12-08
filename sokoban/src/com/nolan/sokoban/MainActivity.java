package com.nolan.sokoban;

import android.app.Activity;
import android.os.Bundle;

public class MainActivity extends Activity {
    private SokobanView view;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        view = new SokobanView(this);
        setContentView(view);
    }

    @Override
    protected void onPause() {
        super.onPause();
        view.pause();
    }
}
