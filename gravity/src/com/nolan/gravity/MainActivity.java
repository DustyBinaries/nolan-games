package com.nolan.gravity;

import android.app.Activity;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;

public class MainActivity extends Activity implements SensorEventListener {
    private GravityView view;
    private SensorManager sensors;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        view = new GravityView(this);
        setContentView(view);
    }

    @Override
    protected void onPause() {
        super.onPause();
        sensors.unregisterListener(this);
        view.pause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Sensor acc = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (acc != null) sensors.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME);
        view.resume();
    }

    public void onSensorChanged(SensorEvent e) {
        view.setTilt(e.values[0], e.values[1]);
    }

    public void onAccuracyChanged(Sensor s, int accuracy) {}
}
