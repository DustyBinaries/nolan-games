package com.nolan.flappy;

import android.app.Activity;
import android.os.Bundle;

public class MainActivity extends Activity {
    private FlappyView view;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        view = new FlappyView(this);
        setContentView(view);
    }

    @Override
    protected void onPause() {
        super.onPause();
        view.pause();
    }
}
