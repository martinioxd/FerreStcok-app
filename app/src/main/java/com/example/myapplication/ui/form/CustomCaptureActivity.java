package com.example.myapplication.ui.form;

import android.content.pm.ActivityInfo;
import android.os.Bundle;

import com.journeyapps.barcodescanner.CaptureActivity;

/**
 * Actividad de captura ZXing que permite orientación vertical y horizontal
 * (el usuario decide según la rotación del dispositivo).
 */
public class CustomCaptureActivity extends CaptureActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER);
    }
}
