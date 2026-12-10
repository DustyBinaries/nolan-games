package com.nolan.bomber;

import android.app.Activity;
import android.os.Bundle;

public class MainActivity extends Activity {
    private BomberView view;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        view = new BomberView(this);
        setContentView(view);
    }

    @Override
    protected void onPause() {
        super.onPause();
        view.pause();
    }
}
