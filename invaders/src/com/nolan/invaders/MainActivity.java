package com.nolan.invaders;

import android.app.Activity;
import android.os.Bundle;

public class MainActivity extends Activity {
    private InvadersView view;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        view = new InvadersView(this);
        setContentView(view);
    }

    @Override
    protected void onPause() {
        super.onPause();
        view.pause();
    }
}
