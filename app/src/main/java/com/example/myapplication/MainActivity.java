package com.example.myapplication;

import android.os.Bundle;

import com.example.myapplication.ui.home.HomeActivity;

/**
 * Compatibilidad con intents antiguos.
 * La navegación principal se mantiene en HomeActivity.
 */
public class MainActivity extends HomeActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }
}
