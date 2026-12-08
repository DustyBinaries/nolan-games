package com.nolan.draw;

import android.app.Activity;
import android.os.Bundle;

public class MainActivity extends Activity {
    private DrawView view;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        view = new DrawView(this);
        setContentView(view);
    }

    @Override
    protected void onPause() {
        super.onPause();
        view.save();
    }
}
