package com.example.kith_final2;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomnavigation.BottomNavigationView;

public class RunActivity extends AppCompatActivity {

    private static final String TAG = "RunActivity";

    private PairingFragment pairingFragment;
    private TrackingFragment trackingFragment;
    private SettingsFragment settingsFragment;
    private Button startServiceBtn;
    private Button stopServiceBtn;
    private TextView modeIndicator;

    private boolean serviceRunning = false;
    private GlobalDataViewModel viewModel;

    private String deviceType = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_run);

        viewModel = new ViewModelProvider(this).get(GlobalDataViewModel.class);

        // Get device type
        deviceType = viewModel.getDeviceType().getValue();
        if (deviceType == null) deviceType = "";

        Log.d(TAG, "RunActivity started in mode: " + deviceType);

        pairingFragment = new PairingFragment();
        trackingFragment = new TrackingFragment();
        settingsFragment = new SettingsFragment();

        startServiceBtn = findViewById(R.id.start_service_btn);
        stopServiceBtn = findViewById(R.id.stop_service_btn);

        BottomNavigationView bottomNav = findViewById(R.id.bottom_navigation);

        // Configure UI based on device type
        setupUIForDeviceType();

        // Load default fragment
        loadFragment(pairingFragment); // Start on tracking tab

        // Service control buttons
        startServiceBtn.setOnClickListener(v -> startTrackingService());
        stopServiceBtn.setOnClickListener(v -> stopTrackingService());

        updateServiceButtons();

        // Bottom navigation
        bottomNav.setOnItemSelectedListener(item -> {
            Fragment selected = null;

            int id = item.getItemId();

            if (id == R.id.nav_pairing) {
                // Only Guardian can access pairing
                if ("Guardian".equals(deviceType)) {
                    selected = pairingFragment;
                } else {
                    Toast.makeText(this, "Pairing is only available for Guardian devices",
                            Toast.LENGTH_SHORT).show();
                    return false;
                }
            } else if (id == R.id.nav_tracking) {
                selected = trackingFragment;
            } else if (id == R.id.nav_settings) {
                selected = settingsFragment;
            }

            if (selected != null) {
                loadFragment(selected);
            }

            return true;
        });

        // Auto-start service for Ward devices
        if ("Ward".equals(deviceType)) {
            Log.d(TAG, "Ward device detected - auto-starting service");
            startTrackingService();
        }
    }

    private void setupUIForDeviceType() {
        if (modeIndicator == null) return;

        if ("Guardian".equals(deviceType)) {
            modeIndicator.setText("🛡️ Guardian Mode");
            modeIndicator.setBackgroundColor(0xFF4CAF50); // Green
            Log.d(TAG, "UI configured for Guardian mode");
        } else if ("Ward".equals(deviceType)) {
            modeIndicator.setText("📍 Ward Mode");
            modeIndicator.setBackgroundColor(0xFF2196F3); // Blue
            Log.d(TAG, "UI configured for Ward mode");

            // For Ward, hide pairing tab
            BottomNavigationView bottomNav = findViewById(R.id.bottom_navigation);
            if (bottomNav != null) {
                bottomNav.getMenu().findItem(R.id.nav_pairing).setVisible(false);
            }
        } else {
            modeIndicator.setText("⚠️ Unknown Mode");
            modeIndicator.setBackgroundColor(0xFFFFC107); // Amber
            Log.w(TAG, "Device type not set!");
        }
    }

    private void startTrackingService() {
        // Verify we have required data
        String guardianId = viewModel.getGuardianId().getValue();
        String deviceId = viewModel.getDeviceId().getValue();

        if (guardianId == null || guardianId.isEmpty()) {
            Toast.makeText(this, "Guardian ID not set! Please restart.", Toast.LENGTH_LONG).show();
            return;
        }

        if (deviceId == null || deviceId.isEmpty()) {
            Toast.makeText(this, "Device ID not set! Please restart.", Toast.LENGTH_LONG).show();
            return;
        }

        Log.d(TAG, "Starting GuardianTrackingService as " + deviceType);
        Log.d(TAG, "  Guardian ID: " + guardianId);
        Log.d(TAG, "  Device ID: " + deviceId);

        Intent serviceIntent = new Intent(this, GuardianTrackingService.class);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(this, serviceIntent);
        } else {
            startService(serviceIntent);
        }

        serviceRunning = true;
        updateServiceButtons();

        String message = "Guardian".equals(deviceType) ?
                "Guardian tracking service started" :
                "Ward tracking service started";
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void stopTrackingService() {
        Intent serviceIntent = new Intent(this, GuardianTrackingService.class);
        stopService(serviceIntent);

        serviceRunning = false;
        updateServiceButtons();

        Toast.makeText(this, "Tracking service stopped", Toast.LENGTH_SHORT).show();
    }

    private void updateServiceButtons() {
        startServiceBtn.setEnabled(!serviceRunning);
        stopServiceBtn.setEnabled(serviceRunning);

        startServiceBtn.setAlpha(serviceRunning ? 0.5f : 1.0f);
        stopServiceBtn.setAlpha(serviceRunning ? 1.0f : 0.5f);

        // Update button text based on mode
        if ("Guardian".equals(deviceType)) {
            startServiceBtn.setText("Start Guardian Service");
            stopServiceBtn.setText("Stop Guardian Service");
        } else if ("Ward".equals(deviceType)) {
            startServiceBtn.setText("Start Ward Service");
            stopServiceBtn.setText("Stop Ward Service");
        }
    }

    private void loadFragment(Fragment fragment) {
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragment_container, fragment)
                .commit();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Log.d(TAG, "RunActivity destroyed - Service continues running in background");
    }
}