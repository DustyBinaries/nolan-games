package com.nolan.breakout;

import android.app.Activity;
import android.os.Bundle;

public class MainActivity extends Activity {
    private BreakoutView view;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        view = new BreakoutView(this);
        setContentView(view);
    }

    @Override
    protected void onPause() {
        super.onPause();
        view.pause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        view.resume();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        view.release();
    }
}
