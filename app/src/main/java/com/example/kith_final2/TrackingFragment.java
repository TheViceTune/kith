package com.example.kith_final2;

import android.app.AlertDialog;
import android.graphics.Color;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.cardview.widget.CardView;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class TrackingFragment extends Fragment {

    private static final String TAG = "TrackingFragment";
    private static final long ALERT_THRESHOLD_MS = 10000; // 10 seconds

    private GlobalDataViewModel viewModel;
    private LinearLayout trackingListContainer;
    private TextView noDataText;
    private TextView myLocationText; // NEW: For displaying Guardian's own location

    private Handler handler = new Handler(Looper.getMainLooper());
    private Runnable updateRunnable;

    // Track which devices have triggered alerts
    private Set<String> alertedDevices = new HashSet<>();

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_tracking, container, false);

        viewModel = new ViewModelProvider(requireActivity()).get(GlobalDataViewModel.class);

        trackingListContainer = view.findViewById(R.id.tracking_list_container);
        noDataText = view.findViewById(R.id.no_data_text);
        myLocationText = view.findViewById(R.id.my_location_text); // NEW: Get reference to location TextView

        // NEW: Observe Guardian's own location
        viewModel.getLastKnownLocation().observe(getViewLifecycleOwner(), location -> {
            updateMyLocationDisplay(location);
        });

        // Observe tracked devices
        viewModel.getDeviceInfoDictionary().observe(getViewLifecycleOwner(), deviceInfoMap -> {
            updateTrackingDisplay(deviceInfoMap);
        });

        startPeriodicRefresh();

        return view;
    }

    private void startPeriodicRefresh() {
        updateRunnable = new Runnable() {
            @Override
            public void run() {
                Map<String, DeviceInfo> deviceInfoMap = viewModel.getDeviceInfoDictionary().getValue();
                if (deviceInfoMap != null) {
                    updateTrackingDisplay(deviceInfoMap);
                }
                // Also update own location
                Location myLoc = viewModel.getLastKnownLocation().getValue();
                if (myLoc != null) {
                    updateMyLocationDisplay(myLoc);
                }
                handler.postDelayed(this, 1000);
            }
        };
        handler.post(updateRunnable);
    }

    private void updateMyLocationDisplay(Location location) {
        if (myLocationText == null) return;

        if (location != null) {
            String deviceType = viewModel.getDeviceType().getValue();
            String deviceName = "Guardian".equals(deviceType) ? "GUARDIAN" : "WARD";

            long ageMs = System.currentTimeMillis() - location.getTime();
            long ageSec = ageMs / 1000;

            String ageStr;
            if (ageSec < 60) {
                ageStr = ageSec + "s ago";
            } else if (ageSec < 3600) {
                ageStr = (ageSec / 60) + "m ago";
            } else {
                ageStr = (ageSec / 3600) + "h ago";
            }

            SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss", Locale.US);
            String timeFormatted = sdf.format(new Date(location.getTime()));

            String myLocationInfo = String.format(Locale.US,
                    "📍 YOUR LOCATION (%s)\n\n" +
                            "Latitude:  %.9f\n" +
                            "Longitude: %.9f\n" +
                            "Accuracy:  ±%.1fm\n" +
                            "Updated:   %s (%s)",
                    deviceName,
                    location.getLatitude(),
                    location.getLongitude(),
                    location.getAccuracy(),
                    timeFormatted,
                    ageStr);

            myLocationText.setText(myLocationInfo);
            myLocationText.setVisibility(View.VISIBLE);

            // Color code based on age
            if (ageSec < 5) {
                myLocationText.setBackgroundColor(0xFFE8F5E9); // Light green
            } else if (ageSec < 30) {
                myLocationText.setBackgroundColor(0xFFFFF9C4); // Light yellow
            } else {
                myLocationText.setBackgroundColor(0xFFFFCDD2); // Light red
            }
        } else {
            myLocationText.setText("📍 YOUR LOCATION\n\nWaiting for GPS fix...\nMake sure location services are enabled.");
            myLocationText.setVisibility(View.VISIBLE);
            myLocationText.setBackgroundColor(0xFFEEEEEE);
        }
    }

    private void updateTrackingDisplay(Map<String, DeviceInfo> deviceInfoMap) {
        trackingListContainer.removeAllViews();

        Map<String, String> nameDict = viewModel.getNameDictionary().getValue();
        Map<String, Map<String, String>> locationDict = viewModel.getLocationDictionary().getValue();

        List<String> allDeviceIds = new ArrayList<>();
        if (nameDict != null && !nameDict.isEmpty()) {
            allDeviceIds.addAll(nameDict.keySet());
        }

        if (allDeviceIds.isEmpty()) {
            noDataText.setVisibility(View.VISIBLE);
            trackingListContainer.setVisibility(View.GONE);
            return;
        }

        noDataText.setVisibility(View.GONE);
        trackingListContainer.setVisibility(View.VISIBLE);

        for (String deviceId : allDeviceIds) {
            final String finalDeviceId = deviceId;
            final String name = nameDict != null ? nameDict.get(deviceId) : "Device " + deviceId;
            final DeviceInfo deviceInfo = deviceInfoMap != null ? deviceInfoMap.get(deviceId) : null;
            final Map<String, String> deviceData = locationDict != null ? locationDict.get(deviceId) : null;
            final String isPanic = deviceData != null ? deviceData.get("isPanic") : null;

            View cardView = getLayoutInflater().inflate(
                    R.layout.item_tracking_card,
                    trackingListContainer,
                    false);

            CardView card = (CardView) cardView;
            TextView nameText = cardView.findViewById(R.id.tracking_name_text);
            TextView locationText = cardView.findViewById(R.id.tracking_location_text);
            TextView statusText = cardView.findViewById(R.id.tracking_status_text);

            String displayName = name;
            if (isPanic != null && isPanic.equals("true")) {
                displayName = name + " 🚨";
            }
            nameText.setText(displayName);

            String locationStr;
            long timeSinceUpdate = Long.MAX_VALUE;
            DistanceStatus distStatus = null;

            if (deviceInfo != null && deviceInfo.getLatitude() != 0.0 && deviceInfo.getLongitude() != 0.0) {
                double latVal = deviceInfo.getLatitude();
                double lonVal = deviceInfo.getLongitude();
                float accVal = deviceInfo.getAccuracy();

                String distanceStr = "";

                Location myLoc = viewModel.getLastKnownLocation().getValue();
                if (myLoc != null) {
                    float[] results = new float[1];
                    Location.distanceBetween(myLoc.getLatitude(), myLoc.getLongitude(),
                            latVal, lonVal, results);
                    float distanceMeters = results[0];

                    distStatus = classifyDistance(distanceMeters);

                    distanceStr = String.format(
                            Locale.US,
                            "\n📏 Distance: %.1fm  •  %s",
                            distanceMeters,
                            getStatusLabel(distStatus)
                    );
                }

                // NEW: Get raw full-precision coordinates from location dictionary
                String latRaw = null;
                String lonRaw = null;
                if (deviceData != null) {
                    latRaw = deviceData.get("latitude_raw");
                    lonRaw = deviceData.get("longitude_raw");
                }

                // Build location display with FULL precision
                StringBuilder locBuilder = new StringBuilder();

                // Show raw packet data if available
                if (latRaw != null && lonRaw != null) {
                    locBuilder.append("📦 PACKET DATA (Full Precision):\n");
                    locBuilder.append("Lat: ").append(latRaw).append("\n");
                    locBuilder.append("Lon: ").append(lonRaw).append("\n\n");
                }

                // Show standard coordinates
                locBuilder.append("📍 Location:\n");
                locBuilder.append(String.format(Locale.US, "%.9f, %.9f\n", latVal, lonVal));
                locBuilder.append(String.format(Locale.US, "±%.1fm accuracy", accVal));
                locBuilder.append(distanceStr);

                // Add decrypted data display if available
                if (deviceData != null) {
                    String decryptedReadable = deviceData.get("decrypted_data");
                    if (decryptedReadable != null && !decryptedReadable.isEmpty()) {
                        locBuilder.append("\n\n🔓 Decrypted: ").append(decryptedReadable);
                    }
                }

                locationStr = locBuilder.toString();

                // Calculate time since last update
                long updateTime = deviceInfo.getTimestamp() * 1000L;
                timeSinceUpdate = System.currentTimeMillis() - updateTime;
            } else {
                locationStr = "Location: Unknown\nWaiting for signal...";
            }

            locationText.setText(locationStr);

            // Apply distance color if available
            if (distStatus != null) {
                int distanceColor = getStatusColor(distStatus);
                locationText.setTextColor(distanceColor);
            } else {
                locationText.setTextColor(Color.BLACK);
            }

            long updateTime;
            long deviceTimestamp = 0;
            String statusTextStr;
            boolean isStale = false;

            if (deviceInfo != null && deviceInfo.getTimestamp() > 0) {
                updateTime = deviceInfo.getTimestamp() * 1000L;
                deviceTimestamp = deviceInfo.getTimestamp();

                long ageMs = System.currentTimeMillis() - updateTime;
                long ageSec = ageMs / 1000;

                // Check if device is stale (>10s without update)
                isStale = ageMs > ALERT_THRESHOLD_MS;

                if (ageSec < 60) {
                    statusTextStr = ageSec + "s ago";
                } else if (ageSec < 3600) {
                    statusTextStr = (ageSec / 60) + "m ago";
                } else {
                    statusTextStr = (ageSec / 3600) + "h ago";
                }

                int color;
                if (isStale) {
                    color = 0xFFFF0000; // Red - no signal
                    card.setCardBackgroundColor(0xFFFFCDD2); // Light red background

                    // Trigger alert if not already alerted
                    if (!alertedDevices.contains(finalDeviceId)) {
                        triggerNoSignalAlert(finalDeviceId, name);
                        alertedDevices.add(finalDeviceId);
                    }
                } else {
                    card.setCardBackgroundColor(Color.WHITE); // Normal background
                    alertedDevices.remove(finalDeviceId); // Clear alert state

                    if (ageSec < 10) {
                        color = 0xFF4CAF50; // Green - fresh
                    } else if (ageSec < 30) {
                        color = 0xFFFFC107; // Yellow - recent
                    } else if (ageSec < 60) {
                        color = 0xFFFF9800; // Orange - getting old
                    } else {
                        color = 0xFFF44336; // Red - stale
                    }
                }

                statusText.setText("Last seen: " + statusTextStr);
                statusText.setTextColor(color);

                if (deviceTimestamp > 0) {
                    SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss", Locale.US);
                    String timeFormatted = sdf.format(new Date(deviceTimestamp * 1000L));
                    statusText.append("\nData time: " + timeFormatted);
                }
            } else {
                statusText.setText("Never scanned");
                statusText.setTextColor(0xFF757575);
            }

            cardView.setOnClickListener(v -> {
                showRadarDialog(finalDeviceId, name, deviceData, deviceInfo);
            });

            trackingListContainer.addView(cardView);
        }
    }

    private void triggerNoSignalAlert(String deviceId, String deviceName) {
        Toast.makeText(requireContext(),
                "⚠️ No signal from " + deviceName + " for 10+ seconds!",
                Toast.LENGTH_LONG).show();
    }

    private void showRadarDialog(String deviceId, String name, Map<String, String> deviceData, DeviceInfo deviceInfo) {
        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext());
        View radarView = getLayoutInflater().inflate(R.layout.dialog_radar, null);

        RadarView radarDisplay = radarView.findViewById(R.id.radar_view);
        TextView infoText = radarView.findViewById(R.id.radar_info_text);

        Location myLoc = viewModel.getLastKnownLocation().getValue();

        if (myLoc != null && deviceInfo != null && deviceInfo.getLatitude() != 0.0) {
            double targetLat = deviceInfo.getLatitude();
            double targetLon = deviceInfo.getLongitude();

            // Calculate distance
            float[] results = new float[2];
            Location.distanceBetween(
                    myLoc.getLatitude(), myLoc.getLongitude(),
                    targetLat, targetLon, results);

            float distance = results[0];
            float bearing = results[1];

            // Normalize bearing to 0-360
            if (bearing < 0) bearing += 360;

            // Update radar view
            radarDisplay.setTarget(bearing, distance);

            // Calculate direction text
            String direction = getDirectionFromBearing(bearing);

            // Build info text with FULL precision
            StringBuilder info = new StringBuilder();
            info.append(name).append("\n\n");

            // Show raw packet data if available
            if (deviceData != null) {
                String latRaw = deviceData.get("latitude_raw");
                String lonRaw = deviceData.get("longitude_raw");
                if (latRaw != null && lonRaw != null) {
                    info.append("📦 RAW PACKET DATA:\n");
                    info.append("Latitude:  ").append(latRaw).append("\n");
                    info.append("Longitude: ").append(lonRaw).append("\n\n");
                }
            }

            info.append("📍 Distance: ").append(String.format(Locale.US, "%.1f meters", distance)).append("\n");
            info.append("🧭 Direction: ").append(direction).append(" (").append(String.format(Locale.US, "%.0f°", bearing)).append(")\n\n");

            info.append("Your location:\n");
            info.append(String.format(Locale.US, "%.9f, %.9f\n\n", myLoc.getLatitude(), myLoc.getLongitude()));

            info.append("Target location:\n");
            info.append(String.format(Locale.US, "%.9f, %.9f\n\n", targetLat, targetLon));

            if (deviceData != null && "true".equals(deviceData.get("isPanic"))) {
                info.append("🚨 PANIC STATUS: ACTIVE 🚨\n");
            }

            // Calculate time since update
            long ageMs = System.currentTimeMillis() - (deviceInfo.getTimestamp() * 1000L);
            long ageSec = ageMs / 1000;
            info.append("\nData age: ").append(ageSec).append(" seconds");

            infoText.setText(info.toString());
        } else {
            infoText.setText(name + "\n\nLocation data not available.\n" +
                    "Ensure GPS is enabled and device is transmitting.");
            radarDisplay.setTarget(0, 0); // No target
        }

        builder.setView(radarView);
        builder.setTitle("Navigation Radar");
        builder.setPositiveButton("Close", null);

        AlertDialog dialog = builder.create();
        dialog.show();
    }

    private String getDirectionFromBearing(float bearing) {
        String[] directions = {"N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
                "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW"};
        int index = (int) ((bearing + 11.25) / 22.5) % 16;
        return directions[index];
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (handler != null && updateRunnable != null) {
            handler.removeCallbacks(updateRunnable);
        }
        alertedDevices.clear();
    }

    private float getThresholdValue(String key, float defaultValue) {
        String v = viewModel.getSettingValue(key);
        try {
            return v != null ? Float.parseFloat(v) : defaultValue;
        } catch (Exception e) {
            return defaultValue;
        }
    }

    private DistanceStatus classifyDistance(float distance) {
        float near = getThresholdValue("near_distance", 5f);
        float medium = getThresholdValue("medium_distance", 15f);
        float far = getThresholdValue("far_distance", 30f);

        if (distance <= near) return DistanceStatus.NEAR;
        if (distance <= medium) return DistanceStatus.MEDIUM;
        if (distance <= far) return DistanceStatus.FAR;
        return DistanceStatus.DANGEROUS;
    }

    private enum DistanceStatus {
        NEAR, MEDIUM, FAR, DANGEROUS
    }

    private int getStatusColor(DistanceStatus status) {
        switch (status) {
            case NEAR: return Color.parseColor("#4CAF50");    // Green
            case MEDIUM: return Color.parseColor("#FFC107");  // Yellow
            case FAR: return Color.parseColor("#FF9800");     // Orange
            case DANGEROUS: return Color.parseColor("#F44336"); // Red
        }
        return Color.BLACK;
    }

    private String getStatusLabel(DistanceStatus status) {
        switch (status) {
            case NEAR: return "SAFE";
            case MEDIUM: return "CLOSE";
            case FAR: return "ALERT";
            case DANGEROUS: return "DANGER";
        }
        return "";
    }

}