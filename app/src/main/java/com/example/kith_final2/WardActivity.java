package com.example.kith_final2;

import android.content.Intent;
import android.location.Location;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class WardActivity extends AppCompatActivity {
    private static final String TAG = "WardActivity";

    private GlobalDataViewModel viewModel;

    // UI Elements
    private TextView statusText;
    private TextView locationText;
    private TextView statsText;
    private Button startAdvertisingBtn;
    private Button stopAdvertisingBtn;
    private Button panicBtn;

    private boolean isServiceRunning = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_ward);

        viewModel = new ViewModelProvider(this).get(GlobalDataViewModel.class);

        // Verify Data
        verifyWardData();

        // Initialize UI
        statusText = findViewById(R.id.wardStatusText);
        locationText = findViewById(R.id.wardLocationText);
        statsText = findViewById(R.id.wardStatsText);
        startAdvertisingBtn = findViewById(R.id.startAdvertisingButton);
        stopAdvertisingBtn = findViewById(R.id.stopAdvertisingButton);
        panicBtn = findViewById(R.id.panicButton);

        // Setup Buttons
        startAdvertisingBtn.setOnClickListener(v -> startService());
        stopAdvertisingBtn.setOnClickListener(v -> stopService());

        panicBtn.setOnClickListener(v -> {
            boolean currentPanic = Boolean.TRUE.equals(viewModel.getIsPanic().getValue());
            viewModel.setIsPanic(!currentPanic);
        });

        // Observers
        setupObservers();

        // Initial UI State
        updateButtons();
    }

    private void verifyWardData() {
        String deviceId = viewModel.getDeviceId().getValue();
        String guardianId = viewModel.getGuardianId().getValue();

        if (deviceId == null || deviceId.isEmpty() || guardianId == null || guardianId.isEmpty()) {
            Toast.makeText(this, "Missing ward data!", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private void setupObservers() {
        // Observe Panic State to update UI
        viewModel.getIsPanic().observe(this, isPanic -> {
            if (isPanic) {
                panicBtn.setText("⚠️ STOP PANIC ⚠️");
                statusText.setText("🚨 PANIC ALERT ACTIVE 🚨");
                panicBtn.setBackgroundColor(0xFFFF0000); // Red
            } else {
                panicBtn.setText("🚨 PANIC ALERT 🚨");
                updateStatusText(); // Restore normal status
                panicBtn.setBackgroundColor(0xFFE0E0E0); // Default-ish or rely on xml style
            }
        });

        // Observe Location for UI updates
        viewModel.getLastKnownLocation().observe(this, location -> {
            if (location != null) {
                updateLocationDisplay(location);
                if (isServiceRunning && !Boolean.TRUE.equals(viewModel.getIsPanic().getValue())) {
                    statusText.setText("✅ Broadcasting Location...");
                }
            }
        });
    }

    private void startService() {
        Intent serviceIntent = new Intent(this, GuardianTrackingService.class);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(this, serviceIntent);
        } else {
            startService(serviceIntent);
        }

        isServiceRunning = true;
        updateButtons();
        statusText.setText("Starting service...");
        Toast.makeText(this, "Ward Service Started", Toast.LENGTH_SHORT).show();
    }

    private void stopService() {
        Intent serviceIntent = new Intent(this, GuardianTrackingService.class);
        stopService(serviceIntent);

        isServiceRunning = false;
        updateButtons();
        statusText.setText("Service Stopped");
        Toast.makeText(this, "Ward Service Stopped", Toast.LENGTH_SHORT).show();
    }

    private void updateButtons() {
        startAdvertisingBtn.setEnabled(!isServiceRunning);
        stopAdvertisingBtn.setEnabled(isServiceRunning);

        // Disable start if running
        startAdvertisingBtn.setAlpha(isServiceRunning ? 0.5f : 1.0f);
        stopAdvertisingBtn.setAlpha(isServiceRunning ? 1.0f : 0.5f);
    }

    private void updateStatusText() {
        if (isServiceRunning) {
            statusText.setText("✅ Broadcasting Location...");
        } else {
            statusText.setText("⏸️ Service Stopped");
        }
    }

    private void updateLocationDisplay(Location location) {
        if (location != null) {
            String lat = String.format(Locale.US, "%.8f", location.getLatitude());
            String lng = String.format(Locale.US, "%.8f", location.getLongitude());
            String acc = String.format(Locale.US, "%.1f", location.getAccuracy());
            String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(location.getTime()));

            String locationInfo = String.format(Locale.US,
                    "📍 CURRENT LOCATION\n" +
                            "Latitude: %s\n" +
                            "Longitude: %s\n" +
                            "Accuracy: %s meters\n" +
                            "Updated: %s",
                    lat, lng, acc, time);

            locationText.setText(locationInfo);

            if (statsText != null) {
                statsText.setText("Service active: " + (isServiceRunning ? "YES" : "NO"));
            }
        }
    }
}