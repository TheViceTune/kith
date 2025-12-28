package com.example.kith_final2;

import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

public class SettingsFragment extends Fragment {

    private GlobalDataViewModel viewModel;
    private EditText inputNear, inputMedium, inputFar;
    private GuardianTrackingService trackingService;
    private boolean isServiceBound = false;

    private static final String TAG = "SettingsFragment";

    private ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            GuardianTrackingService.LocalBinder binder = (GuardianTrackingService.LocalBinder) service;
            trackingService = binder.getService();
            isServiceBound = true;
            Log.d(TAG, "Service connected");
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            isServiceBound = false;
            trackingService = null;
            Log.d(TAG, "Service disconnected");
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_settings, container, false);

        viewModel = new ViewModelProvider(requireActivity()).get(GlobalDataViewModel.class);

        inputNear = view.findViewById(R.id.inputNear);
        inputMedium = view.findViewById(R.id.inputMedium);
        inputFar = view.findViewById(R.id.inputFar);
        Button submitBtn = view.findViewById(R.id.submitSettingsBtn);
        Button resetBtn = view.findViewById(R.id.resetAppBtn);

        // Load current settings
        loadExistingSettings();

        // Handle submit button click
        submitBtn.setOnClickListener(v -> saveSettings());

        // Handle reset button click
        resetBtn.setOnClickListener(v -> showResetConfirmationDialog());

        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        // Bind to the tracking service if it's running
        Intent intent = new Intent(requireContext(), GuardianTrackingService.class);
        requireContext().bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE);
    }

    @Override
    public void onPause() {
        super.onPause();
        // Unbind from service
        if (isServiceBound) {
            requireContext().unbindService(serviceConnection);
            isServiceBound = false;
        }
    }

    private void loadExistingSettings() {
        String near = viewModel.getSettingValue("near_distance");
        String medium = viewModel.getSettingValue("medium_distance");
        String far = viewModel.getSettingValue("far_distance");

        if (near != null) inputNear.setText(near);
        if (medium != null) inputMedium.setText(medium);
        if (far != null) inputFar.setText(far);

        Log.d(TAG, "Loaded settings: Near=" + near + ", Medium=" + medium + ", Far=" + far);
    }

    private void saveSettings() {
        String near = inputNear.getText().toString().trim();
        String medium = inputMedium.getText().toString().trim();
        String far = inputFar.getText().toString().trim();

        if (!near.isEmpty()) viewModel.addToSettings("near_distance", near);
        if (!medium.isEmpty()) viewModel.addToSettings("medium_distance", medium);
        if (!far.isEmpty()) viewModel.addToSettings("far_distance", far);

        Log.d(TAG, "Saved settings:");
        Log.d(TAG, "near_distance = " + near);
        Log.d(TAG, "medium_distance = " + medium);
        Log.d(TAG, "far_distance = " + far);
    }

    private void showResetConfirmationDialog() {
        new AlertDialog.Builder(requireContext())
                .setTitle("Reset App")
                .setMessage("Are you sure you want to reset the app? This will:\n\n" +
                        "• Delete ALL data (settings, device info, locations)\n" +
                        "• Stop all running services\n" +
                        "• Return to the initial setup screen\n\n" +
                        "This action cannot be undone!")
                .setPositiveButton("RESET", (dialog, which) -> performFullReset())
                .setNegativeButton("Cancel", null)
                .setIcon(android.R.drawable.ic_dialog_alert)
                .show();
    }

    private void performFullReset() {
        Log.d(TAG, "Performing full app reset...");

        // 1. Stop the tracking service if it's running
        stopTrackingService();

        // 2. Clear all data in GlobalRepository
        viewModel.clearAllData();

        // 3. Force stop any other services
        requireContext().stopService(new Intent(requireContext(), GuardianTrackingService.class));

        // 4. Navigate back to MainActivity (which should show initial setup)
        Intent intent = new Intent(requireContext(), MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);

        // 5. Optional: Kill the current activity
        if (getActivity() != null) {
            getActivity().finish();
        }
    }

    private void stopTrackingService() {
        if (isServiceBound && trackingService != null) {
            // If we're bound to the service, call its shutdown method
            trackingService.forceShutdown();
        }

        // Always try to stop the service
        Intent serviceIntent = new Intent(requireContext(), GuardianTrackingService.class);
        requireContext().stopService(serviceIntent);
    }
}