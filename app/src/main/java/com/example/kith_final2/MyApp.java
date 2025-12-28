package com.example.kith_final2;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModelStore;
import androidx.lifecycle.ViewModelStoreOwner;

public class MyApp extends Application implements ViewModelStoreOwner {

    private static MyApp instance;
    private ViewModelStore appViewModelStore;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;

        // Create a store that survives for the whole app lifetime
        appViewModelStore = new ViewModelStore();

        // Initialize repository early
        GlobalRepository.getInstance(this);
    }

    public static MyApp getInstance() {
        return instance;
    }

    // Required so we can use this Application as a ViewModel owner
    @NonNull
    @Override
    public ViewModelStore getViewModelStore() {
        return appViewModelStore;
    }
}