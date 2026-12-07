package com.example.Flavor;

import android.app.Application;

/**
 * Application entry point that applies saved theme preference early.
 */
public class FlavorApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        AppPreferences.applyTheme(this);
    }
}
