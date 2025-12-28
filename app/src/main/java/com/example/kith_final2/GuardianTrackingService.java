package com.example.kith_final2;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertisingSet;
import android.bluetooth.le.AdvertisingSetCallback;
import android.bluetooth.le.AdvertisingSetParameters;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Base64;
import android.util.Log;
import android.util.SparseArray;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public class GuardianTrackingService extends Service {

    private long lastTimestamp = 0;
    private long lastAdvertisingTime = 0;
    private static final String TAG = "UnifiedTrackingService";
    private static final String CHANNEL_ID = "tracking_channel";
    private static final String ALARM_CHANNEL_ID = "panic_alarm_channel";
    private static final int NOTIFICATION_ID = 1001;
    private static final int PANIC_NOTIFICATION_ID = 999;

    // Update intervals
    private static final int ADVERTISING_UPDATE_INTERVAL_MS = 500; // Changed from 200
    private static final int LOCATION_UPDATE_INTERVAL_MS = 200;

    // BLE Components
    private BluetoothAdapter bluetoothAdapter;
    private BluetoothLeAdvertiser advertiser;
    private BluetoothLeScanner scanner;

    // Advertising
    private AdvertisingSet currentAdvertisingSet;
    private AdvertisingSetCallback advertisingCallback;
    private byte[] lastAdvertisedPayload;

    // Scanning - CRITICAL: Use ConcurrentHashMap for thread-safe multi-device tracking
    private ScanCallback scanCallback;
    private final List<ScanFilter> scanFilters = new ArrayList<>();
    private final ConcurrentHashMap<String, Long> lastSeenTimestamps = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Integer> devicePacketCounts = new ConcurrentHashMap<>();

    // Location
    private FusedLocationProviderClient fusedLocationClient;
    private LocationCallback locationCallback;
    private Location currentLocation;

    // Repository and data
    private GlobalRepository repository;
    private String myGuardianId;
    private String myDeviceId;
    private String deviceType;

    // Handlers
    private Handler handler;
    private Runnable advertisingRunnable;

    // Stats
    private long advertisingCount = 0;
    private long scanCount = 0;
    private long processedPackets = 0;

    // Panic control
    private long lastPanicTime = 0;
    private static final long PANIC_COOLDOWN_MS = 500;
    private Ringtone panicRingtone;

    @Override
    public void onCreate() {
        super.onCreate();

        handler = new Handler(Looper.getMainLooper());
        repository = GlobalRepository.getInstance(this);

        myGuardianId = repository.getGuardianId().getValue();
        myDeviceId = repository.getDeviceId().getValue();
        deviceType = repository.getDeviceType().getValue();

        try {
            if (myDeviceId != null && !myDeviceId.isEmpty()) {
                byte testByte = (byte) Integer.parseInt(myDeviceId, 16);
                Log.d(TAG, "Device ID parsed as byte: " + String.format("%02X", testByte & 0xFF));
            }
        } catch (Exception e) {
            Log.e(TAG, "Error parsing device ID: " + e.getMessage());
        }

        Log.d(TAG, "=====================");
        Log.d(TAG, "=== Service Created ===");
        Log.d(TAG, "Device Type: " + deviceType);
        Log.d(TAG, "Guardian ID: " + myGuardianId);
        Log.d(TAG, "Device ID: " + myDeviceId);
        Log.d(TAG, "Shared Key: " + (repository.getSharedKey().getValue() != null ?
                repository.getSharedKey().getValue().substring(0, 16) + "..." : "NONE"));
        Log.d(TAG, "=====================");

        initializeBluetooth();
        initializeLocation();
        createNotificationChannels();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d(TAG, "Service started in " + deviceType + " mode");

        startForeground(NOTIFICATION_ID, createNotification("Initializing..."));

        startLocationTracking();

        if ("Guardian".equals(deviceType)) {
            startScanning();
            Log.d(TAG, "Guardian mode: Scanning only (no advertising)");
        } else if ("Ward".equals(deviceType)) {
            startAdvertising();
            Log.d(TAG, "Ward mode: Advertising only (no scanning)");
        }

        return START_STICKY;
    }

    private void initializeBluetooth() {
        BluetoothManager btManager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        if (btManager != null) {
            bluetoothAdapter = btManager.getAdapter();
            if (bluetoothAdapter != null && bluetoothAdapter.isEnabled()) {
                advertiser = bluetoothAdapter.getBluetoothLeAdvertiser();
                scanner = bluetoothAdapter.getBluetoothLeScanner();
                Log.d(TAG, "Bluetooth initialized successfully");
            } else {
                Log.e(TAG, "Bluetooth not available or disabled");
            }
        }
    }

    private void initializeLocation() {
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);

        locationCallback = new LocationCallback() {
            @Override
            public void onLocationResult(@NonNull LocationResult locationResult) {
                if (locationResult != null) {
                    currentLocation = locationResult.getLastLocation();
                    if (currentLocation != null) {
                        repository.setLastKnownLocation(currentLocation);

                        Log.d(TAG, String.format("[%s] Location: %.9f, %.9f (±%.1fm)",
                                deviceType,
                                currentLocation.getLatitude(),
                                currentLocation.getLongitude(),
                                currentLocation.getAccuracy()));
                    }
                }
            }
        };
    }

    private void startLocationTracking() {
        if (ActivityCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Log.e(TAG, "Location permission not granted");
            return;
        }

        LocationRequest locationRequest = new LocationRequest.Builder(
                Priority.PRIORITY_HIGH_ACCURACY, LOCATION_UPDATE_INTERVAL_MS)
                .setMinUpdateIntervalMillis(500)
                .setWaitForAccurateLocation(false)
                .build();

        fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                Looper.getMainLooper());

        Log.d(TAG, "[" + deviceType + "] Location tracking started");
    }

    private void startAdvertising() {
        if (!"Ward".equals(deviceType)) {
            Log.d(TAG, "Not a Ward - skipping advertising");
            return;
        }

        if (advertiser == null) {
            Log.e(TAG, "Advertiser not available");
            return;
        }

        advertisingRunnable = new Runnable() {
            @Override
            public void run() {
                try {
                    boolean isPanic = Boolean.TRUE.equals(repository.getIsPanic().getValue());
                    byte[] payload = createAdvertisingPayload();

                    // CHANGED: Always send every 500ms, regardless of location change
                    // This ensures Guardian always has fresh "last seen" timestamps
                    updateAdvertising(payload);
                    lastAdvertisedPayload = payload;
                    advertisingCount++;
                    lastAdvertisingTime = System.currentTimeMillis();

                    String status = String.format("Ward Advertising - Packets: %d (500ms)", advertisingCount);
                    if (isPanic) {
                        status += " | 🚨 PANIC";
                    }
                    updateNotification(status);

                } catch (Exception e) {
                    Log.e(TAG, "Error in advertising loop", e);
                }

                // CHANGED: Fixed 500ms interval (faster than before)
                handler.postDelayed(this, ADVERTISING_UPDATE_INTERVAL_MS);
            }
        };

        handler.post(advertisingRunnable);
        Log.d(TAG, "[" + deviceType + "] Advertising started (500ms interval)");
    }

    private byte[] createAdvertisingPayload() throws Exception {
        byte deviceId = 0x00;

        Log.d(TAG, "Creating advertising payload with myDeviceId: " + myDeviceId);

        try {
            if (myDeviceId != null && !myDeviceId.isEmpty()) {
                String cleanDeviceId = myDeviceId.trim();
                if (cleanDeviceId.length() > 2) {
                    cleanDeviceId = cleanDeviceId.substring(cleanDeviceId.length() - 2);
                } else if (cleanDeviceId.length() < 2) {
                    cleanDeviceId = String.format("%02X", Integer.parseInt(cleanDeviceId, 16));
                }

                deviceId = (byte) Integer.parseInt(cleanDeviceId, 16);
                Log.d(TAG, "Device ID parsed: " + cleanDeviceId + " -> byte: " + String.format("%02X", deviceId & 0xFF));
            } else {
                Log.e(TAG, "Device ID is null or empty, using default: 0x00");
            }
        } catch (NumberFormatException e) {
            Log.e(TAG, "Invalid Device ID format: " + myDeviceId + ", using default: 0x00");
            deviceId = 0x00;
        }

        // NEW: Use 16 bytes for high-precision GPS (8 bytes lat + 8 bytes lon)
        ByteBuffer locationBuffer = ByteBuffer.allocate(16);
        if (currentLocation != null) {
            locationBuffer.putDouble(currentLocation.getLatitude());  // 8 bytes
            locationBuffer.putDouble(currentLocation.getLongitude()); // 8 bytes
        } else {
            locationBuffer.putDouble(0.0);
            locationBuffer.putDouble(0.0);
        }
        byte[] locationData = locationBuffer.array();

        byte[] encryptedLocation = encryptLocation(locationData);

        // Timestamp (3 bytes) - seconds in 24 hours
        long currentTimeSeconds = System.currentTimeMillis() / 1000L;
        long timestamp = currentTimeSeconds % (24 * 3600);

        Log.d(TAG, "Current time seconds: " + currentTimeSeconds);
        Log.d(TAG, "24-hour timestamp: " + timestamp + " (" + (timestamp / 3600) + "h " +
                ((timestamp % 3600) / 60) + "m " + (timestamp % 60) + "s)");

        ByteBuffer tbuf = ByteBuffer.allocate(3);
        tbuf.put((byte) ((timestamp >> 16) & 0xFF));
        tbuf.put((byte) ((timestamp >> 8) & 0xFF));
        tbuf.put((byte) (timestamp & 0xFF));
        byte[] ts = tbuf.array();

        Log.d(TAG, "Timestamp bytes: " + bytesToHex(ts));

        boolean isPanic = Boolean.TRUE.equals(repository.getIsPanic().getValue());
        byte panicByte = (byte) (isPanic ? 0x01 : 0x00);

        // NEW: Total = 1 + 16 + 3 + 1 = 21 bytes (well under 30 byte limit)
        ByteBuffer payload = ByteBuffer.allocate(1 + encryptedLocation.length + 3 + 1);
        payload.put(deviceId);
        payload.put(encryptedLocation, 0, encryptedLocation.length);
        payload.put(ts, 0, 3);
        payload.put(panicByte);

        byte[] payloadBytes = payload.array();

        Log.d(TAG, "Created advertising payload: " + bytesToHex(payloadBytes) + " (length: " + payloadBytes.length + " bytes)");

        if (currentLocation != null) {
            Log.d(TAG, String.format("HIGH-PRECISION Location: lat=%.9f, lon=%.9f, panic=%b, ts=%d",
                    currentLocation.getLatitude(), currentLocation.getLongitude(), isPanic, timestamp));
        }

        return payloadBytes;
    }


    private byte[] encryptLocation(byte[] locationData) throws Exception {
        String sharedKeyB64 = repository.getSharedKey().getValue();

        if (sharedKeyB64 == null || sharedKeyB64.isEmpty()) {
            Log.w(TAG, "No shared key available, sending unencrypted");
            return locationData;
        }

        byte[] sharedKeyBytes = Base64.decode(sharedKeyB64, Base64.NO_WRAP);

        byte[] aesKey = new byte[16];
        System.arraycopy(sharedKeyBytes, 0, aesKey, 0, Math.min(16, sharedKeyBytes.length));

        Log.d(TAG, "Encrypting with shared key (first 16 hex): " + bytesToHex(aesKey).substring(0, Math.min(32, bytesToHex(aesKey).length())));

        SecretKeySpec key = new SecretKeySpec(aesKey, "AES");
        Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");

        byte[] iv = new byte[16];
        for (int i = 0; i < 16; i++) {
            iv[i] = (byte) 0x42;
        }
        IvParameterSpec ivSpec = new IvParameterSpec(iv);

        cipher.init(Cipher.ENCRYPT_MODE, key, ivSpec);
        return cipher.doFinal(locationData);
    }

    private void updateAdvertising(byte[] payload) {
        Log.d(TAG, "Advertising payload size: " + (payload != null ? payload.length : 0) + " bytes");

        if (advertiser == null)
            return;

        if (ActivityCompat.checkSelfPermission(this,
                Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED) {
            Log.e(TAG, "Bluetooth advertise permission not granted");
            return;
        }

        if (currentAdvertisingSet != null) {
            try {
                advertiser.stopAdvertisingSet(advertisingCallback);
                currentAdvertisingSet = null;

                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            } catch (Exception e) {
                Log.e(TAG, "Error stopping advertising", e);
            }
        }

        int companyId = 0x1234;
        try {
            if (myGuardianId != null && !myGuardianId.isEmpty()) {
                companyId = Integer.parseInt(myGuardianId, 16) & 0xFFFF;
            }
        } catch (NumberFormatException e) {
            Log.w(TAG, "Invalid guardian id, using default");
        }

        AdvertisingSetParameters params = new AdvertisingSetParameters.Builder()
                .setLegacyMode(true)
                .setConnectable(false)
                .setScannable(true)
                .setInterval(AdvertisingSetParameters.INTERVAL_LOW)
                .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH)
                .setPrimaryPhy(BluetoothDevice.PHY_LE_1M)
                .setSecondaryPhy(BluetoothDevice.PHY_LE_1M)
                .build();

        AdvertiseData advData = new AdvertiseData.Builder()
                .addManufacturerData(companyId, payload)
                .setIncludeTxPowerLevel(false)
                .build();

        advertisingCallback = new AdvertisingSetCallback() {
            @Override
            public void onAdvertisingSetStarted(AdvertisingSet advertisingSet, int txPower, int status) {
                if (status == AdvertisingSetCallback.ADVERTISE_SUCCESS) {
                    currentAdvertisingSet = advertisingSet;
                    Log.d(TAG, "[" + deviceType + "] Advertising packet #" + advertisingCount + " sent (len=" + (payload != null ? payload.length : 0) + ")");
                } else {
                    Log.e(TAG, "[" + deviceType + "] Advertising start failed, status=" + status);
                    currentAdvertisingSet = null;

                    switch (status) {
                        case AdvertisingSetCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS:
                            Log.e(TAG, "Too many advertisers - waiting before retry");
                            handler.postDelayed(() -> {
                                currentAdvertisingSet = null;
                                lastAdvertisingTime = 0;
                            }, 2000);
                            break;
                        case AdvertisingSetCallback.ADVERTISE_FAILED_DATA_TOO_LARGE:
                            Log.e(TAG, "Data too large - payload size: " + (payload != null ? payload.length : 0));
                            break;
                    }
                }
            }

            @Override
            public void onAdvertisingSetStopped(AdvertisingSet advertisingSet) {
                Log.d(TAG, "[" + deviceType + "] Advertising stopped");
                currentAdvertisingSet = null;
            }
        };

        try {
            if (advertisingCallback != null) {
                try {
                    advertiser.stopAdvertisingSet(advertisingCallback);
                } catch (Exception e) {
                    // Ignore
                }
            }

            advertiser.startAdvertisingSet(params, advData, null, null, null, advertisingCallback);
        } catch (Exception e) {
            Log.e(TAG, "Failed to start advertising", e);
            currentAdvertisingSet = null;
        }
    }

    private void startScanning() {
        if (!"Guardian".equals(deviceType)) {
            Log.d(TAG, "Not a Guardian - skipping scanning");
            return;
        }

        if (scanner == null) {
            Log.e(TAG, "Scanner not available");
            return;
        }

        if (ActivityCompat.checkSelfPermission(this,
                Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
            Log.e(TAG, "Bluetooth scan permission not granted");
            return;
        }

        setupScanFilters();

        ScanSettings settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setPhy(ScanSettings.PHY_LE_ALL_SUPPORTED)
                .setReportDelay(0)
                .build();

        scanCallback = new ScanCallback() {
            @Override
            public void onScanResult(int callbackType, ScanResult result) {
                processScanResult(result);
            }

            @Override
            public void onBatchScanResults(List<ScanResult> results) {
                for (ScanResult result : results) {
                    processScanResult(result);
                }
            }

            @Override
            public void onScanFailed(int errorCode) {
                Log.e(TAG, "Scan failed: " + errorCode);
            }
        };

        scanner.startScan(scanFilters, settings, scanCallback);
        Log.d(TAG, "[" + deviceType + "] Scanning started for Guardian ID: " + myGuardianId);
    }

    private void setupScanFilters() {
        scanFilters.clear();

        try {
            if (myGuardianId != null && !myGuardianId.isEmpty()) {
                int guardianIdInt = Integer.parseInt(myGuardianId, 16) & 0xFFFF;

                ScanFilter filter = new ScanFilter.Builder()
                        .setManufacturerData(guardianIdInt, new byte[] {})
                        .build();

                scanFilters.add(filter);
                Log.d(TAG, "============================================");
                Log.d(TAG, "SCAN FILTER SETUP:");
                Log.d(TAG, "Filtering for Guardian ID: 0x" + myGuardianId + " (int: " + guardianIdInt + ")");
                Log.d(TAG, "My Device ID: " + myDeviceId);
                Log.d(TAG, "NOTE: Filtering by MANUFACTURER ID only, not by device ID");
                Log.d(TAG, "Will receive ALL devices from this guardian group");
                Log.d(TAG, "============================================");
            } else {
                Log.w(TAG, "No guardian ID set, scanning without filters");
            }
        } catch (NumberFormatException e) {
            Log.e(TAG, "Invalid Guardian ID format", e);
        }
    }

    private void processScanResult(ScanResult result) {
        scanCount++;

        BluetoothDevice device = result.getDevice();
        String deviceAddress = device != null ? device.getAddress() : "N/A";
        String deviceNameFromScan = device != null ? device.getName() : "N/A";
        int rssi = result.getRssi();

        Log.d(TAG, "============================================");
        Log.d(TAG, "SCAN RESULT #" + scanCount + ":");
        Log.d(TAG, "Device Address: " + deviceAddress);
        Log.d(TAG, "Device Name (from scan): " + deviceNameFromScan);
        Log.d(TAG, "RSSI: " + rssi + "dBm");
        Log.d(TAG, "Timestamp: " + result.getTimestampNanos() + "ns");

        try {
            ScanRecord record = result.getScanRecord();
            if (record == null) {
                Log.d(TAG, "No scan record - skipping");
                Log.d(TAG, "============================================");
                return;
            }

            SparseArray<byte[]> mfgData = record.getManufacturerSpecificData();
            if (mfgData == null || mfgData.size() == 0) {
                Log.d(TAG, "No manufacturer data - skipping");
                Log.d(TAG, "============================================");
                return;
            }

            Log.d(TAG, "Manufacturer Data Found (" + mfgData.size() + " entries):");
            for (int i = 0; i < mfgData.size(); i++) {
                int manufacturerId = mfgData.keyAt(i);
                byte[] payload = mfgData.valueAt(i);
                Log.d(TAG, "  - Manufacturer ID: 0x" + Integer.toHexString(manufacturerId) +
                        " (decimal: " + manufacturerId + "), Payload length: " +
                        (payload != null ? payload.length : 0) + " bytes");

                if (payload != null) {
                    Log.d(TAG, "    Payload hex: " + bytesToHex(payload));
                }
            }

            int guardianIdInt = 0;
            try {
                if (myGuardianId != null && !myGuardianId.isEmpty()) {
                    guardianIdInt = Integer.parseInt(myGuardianId, 16) & 0xFFFF;
                }
            } catch (NumberFormatException e) {
                // Use default
            }

            byte[] payload = mfgData.get(guardianIdInt);
            if (payload == null) {
                Log.d(TAG, "No payload for our Guardian ID (0x" + Integer.toHexString(guardianIdInt) + ") - skipping");
                Log.d(TAG, "============================================");
                return;
            }

            Log.d(TAG, "FOUND OUR GUARDIAN ID (0x" + Integer.toHexString(guardianIdInt) + ")!");
            Log.d(TAG, "Payload length: " + payload.length + " bytes");
            Log.d(TAG, "Payload hex: " + bytesToHex(payload));

            // NEW: Check for 21-byte format (1 + 16 + 3 + 1)
            boolean isNewFormat = (payload.length == 21);
            if (!isNewFormat) {
                Log.d(TAG, "Unexpected payload length: " + payload.length + " (expected: 21) - skipping");
                Log.d(TAG, "============================================");
                return;
            }

            ByteBuffer buffer = ByteBuffer.wrap(payload);

            byte deviceIdByte = buffer.get();
            String scannedDeviceId = String.format("%02X", deviceIdByte & 0xFF);

            Log.d(TAG, "SCANNED Device ID byte: " + String.format("%02X", deviceIdByte & 0xFF));
            Log.d(TAG, "SCANNED Device ID string: " + scannedDeviceId);
            Log.d(TAG, "MY Device ID: " + myDeviceId);

            if (scannedDeviceId.equalsIgnoreCase(myDeviceId)) {
                Log.d(TAG, "Ignoring - this is our own device advertisement");
                Log.d(TAG, "============================================");
                return;
            }

            // NEW: Extract 16 bytes for encrypted location
            byte[] encryptedLocation = new byte[16];
            buffer.get(encryptedLocation);

            // Read 3-byte timestamp
            int timestamp24h = 0;
            if (buffer.remaining() >= 4) {
                byte b1 = buffer.get();
                byte b2 = buffer.get();
                byte b3 = buffer.get();
                timestamp24h = ((b1 & 0xFF) << 16) | ((b2 & 0xFF) << 8) | (b3 & 0xFF);

                if (timestamp24h == 0) {
                    Log.w(TAG, "WARNING: Device " + scannedDeviceId + " sent timestamp 0 - using current time");
                    timestamp24h = (int) (System.currentTimeMillis() / 1000L % (24 * 3600));
                }
            }

            long currentTimeSeconds = System.currentTimeMillis() / 1000L;
            long currentDayStart = currentTimeSeconds - (currentTimeSeconds % (24 * 3600));
            long timestamp = currentDayStart + timestamp24h;

            boolean isPanic = false;
            if (buffer.hasRemaining()) {
                byte panicByte = buffer.get();
                isPanic = (panicByte == 0x01);
            }

            // CRITICAL: Always update last seen timestamp for this device
            // This ensures "last seen" is accurate even when receiving same packet
            lastSeenTimestamps.put(scannedDeviceId, System.currentTimeMillis());
            devicePacketCounts.put(scannedDeviceId, devicePacketCounts.getOrDefault(scannedDeviceId, 0) + 1);

            Log.d(TAG, "--------------------------------------------");
            Log.d(TAG, "PARSED PAYLOAD DETAILS:");
            Log.d(TAG, "DeviceID: " + scannedDeviceId);
            Log.d(TAG, "Panic: " + isPanic);
            Log.d(TAG, "Timestamp (24h): " + timestamp24h);
            Log.d(TAG, "Timestamp (full): " + timestamp + " (" + formatTimestamp(timestamp) + ")");
            Log.d(TAG, "RSSI: " + rssi + "dBm");
            Log.d(TAG, "Packet count for this device: " + devicePacketCounts.get(scannedDeviceId));

            String deviceName = repository.getNameById(scannedDeviceId);
            if (deviceName == null) {
                deviceName = "Device " + scannedDeviceId;
                repository.addToNameDictionary(scannedDeviceId, deviceName);
                Log.d(TAG, "Added new device to tracking: " + deviceName);
            }

            if ("Ward".equals(deviceType)) {
                processAsWard(scannedDeviceId, deviceName, encryptedLocation, timestamp, isPanic);
            } else {
                processAsGuardian(scannedDeviceId, deviceName, encryptedLocation, timestamp, isPanic);
            }

            Map<String, DeviceInfo> deviceInfoMap = repository.getDeviceInfoDictionary().getValue();
            if (deviceInfoMap != null) {
                Log.d(TAG, "Currently tracking " + deviceInfoMap.size() + " device(s)");

                for (String deviceId : deviceInfoMap.keySet()) {
                    DeviceInfo info = deviceInfoMap.get(deviceId);
                    if (info != null) {
                        String name = repository.getNameById(deviceId);
                        long age = System.currentTimeMillis() / 1000 - info.getTimestamp();
                        Log.d(TAG, String.format("  - %s (%s): %.6f, %.6f (age: %ds)",
                                deviceId, (name != null ? name : "unnamed"),
                                info.getLatitude(), info.getLongitude(), age));
                    }
                }
            }

            Log.d(TAG, "============================================");

        } catch (Exception e) {
            Log.e(TAG, "Error processing scan result", e);
            Log.d(TAG, "============================================");
        }
    }

    private void processAsWard(String deviceId, String deviceName, byte[] encryptedLocation,
                               long timestamp, boolean isPanic) {
        try {
            Log.d(TAG, "[Ward] Processing data from device: " + deviceName);

            String encryptedHex = bytesToHex(encryptedLocation);

            repository.addToLocationDictionary(deviceId, "encrypted_data", encryptedHex);
            repository.addToLocationDictionary(deviceId, "timestamp", String.valueOf(timestamp));
            repository.addToLocationDictionary(deviceId, "lastUpdate", String.valueOf(System.currentTimeMillis()));
            repository.addToLocationDictionary(deviceId, "isPanic", String.valueOf(isPanic));

            repository.updateDeviceInfo(deviceId, 0.0f, 0.0f, 999.0f, timestamp);

            processedPackets++;

            Log.d(TAG, "[Ward] Stored encrypted data for " + deviceName);

            if (isPanic) {
                triggerPanicAlert(deviceId, deviceName);
            }

        } catch (Exception e) {
            Log.e(TAG, "Error processing as Ward", e);
        }
    }

    private void processAsGuardian(String deviceId, String deviceName, byte[] encryptedLocation,
                                   long timestamp, boolean isPanic) {
        try {
            Log.d(TAG, "[Guardian] Processing data from device: " + deviceName + " (ID: " + deviceId + ")");

            byte[] locationBytes = decryptLocation(encryptedLocation);

            if (locationBytes == null) {
                Log.e(TAG, "[Guardian] Failed to decrypt location data for device: " + deviceId);

                String encryptedHex = bytesToHex(encryptedLocation);
                repository.addToLocationDictionary(deviceId, "encrypted_data", encryptedHex);
                repository.addToLocationDictionary(deviceId, "timestamp", String.valueOf(timestamp));
                repository.addToLocationDictionary(deviceId, "lastUpdate", String.valueOf(System.currentTimeMillis()));
                repository.addToLocationDictionary(deviceId, "isPanic", String.valueOf(isPanic));

                repository.updateDeviceInfo(deviceId, 0.0f, 0.0f, 999.0f, timestamp);
                return;
            }

            // NEW: Expect 16 bytes (8 lat + 8 lon)
            if (locationBytes.length >= 16) {
                ByteBuffer locBuffer = ByteBuffer.wrap(locationBytes);
                double latitude = locBuffer.getDouble();
                double longitude = locBuffer.getDouble();

                String decryptedReadable = String.format(Locale.US, "%.9f, %.9f", latitude, longitude);

                Log.d(TAG, "BEFORE updateDeviceInfo for device: " + deviceId);
                Log.d(TAG, "  New data - lat: " + latitude + ", lon: " + longitude + ", ts: " + timestamp);

                DeviceInfo existingInfo = repository.getDeviceInfo(deviceId);
                if (existingInfo != null) {
                    Log.d(TAG, "  Existing data - lat: " + existingInfo.getLatitude() +
                            ", lon: " + existingInfo.getLongitude() +
                            ", acc: " + existingInfo.getAccuracy() +
                            ", ts: " + existingInfo.getTimestamp());
                    Log.d(TAG, "  Timestamp comparison: new(" + timestamp + ") vs old(" +
                            existingInfo.getTimestamp() + ") = " +
                            (timestamp > existingInfo.getTimestamp() ? "NEWER" : "OLDER or SAME"));
                } else {
                    Log.d(TAG, "  No existing data for this device");
                }

                // Use a default accuracy since we don't transmit it anymore
                float accuracy = 10.0f; // Assume 10m accuracy for high-precision GPS

                storeLocationData(deviceId, (float)latitude, (float)longitude, accuracy, timestamp);
                repository.updateDeviceInfo(deviceId, latitude, longitude, accuracy, timestamp);

                DeviceInfo updatedInfo = repository.getDeviceInfo(deviceId);
                if (updatedInfo != null) {
                    Log.d(TAG, "AFTER updateDeviceInfo for device: " + deviceId);
                    Log.d(TAG, "  Updated data - lat: " + updatedInfo.getLatitude() +
                            ", lon: " + updatedInfo.getLongitude() +
                            ", acc: " + updatedInfo.getAccuracy() +
                            ", ts: " + updatedInfo.getTimestamp());
                }

                repository.addToLocationDictionary(deviceId, "decrypted_data", decryptedReadable);
                repository.addToLocationDictionary(deviceId, "isPanic", String.valueOf(isPanic));
                repository.addToLocationDictionary(deviceId, "lastUpdate", String.valueOf(System.currentTimeMillis()));
                repository.addToLocationDictionary(deviceId, "timestamp", String.valueOf(timestamp));

                processedPackets++;

                Log.d(TAG, "============================================");
                Log.d(TAG, "[Guardian] DECRYPTED HIGH-PRECISION LOCATION DATA for device: " + deviceName);
                Log.d(TAG, "Device ID: " + deviceId);
                Log.d(TAG, "Latitude: " + String.format("%.9f", latitude));
                Log.d(TAG, "Longitude: " + String.format("%.9f", longitude));
                Log.d(TAG, "Accuracy: " + String.format("%.0f", accuracy) + "m (default)");
                Log.d(TAG, "Timestamp: " + timestamp + " (" + formatTimestamp(timestamp) + ")");
                Log.d(TAG, "Data age: " + ((int)(System.currentTimeMillis() / 1000) - timestamp) + " seconds");
                Log.d(TAG, "Readable: " + decryptedReadable);
                Log.d(TAG, "============================================");

                Map<String, DeviceInfo> deviceInfoMap = repository.getDeviceInfoDictionary().getValue();
                int trackedDevices = deviceInfoMap != null ? deviceInfoMap.size() : 0;
                updateNotification(String.format("[%s] Scanning - Found: %d | Tracking: %d device%s",
                        deviceType, scanCount, trackedDevices,
                        trackedDevices != 1 ? "s" : ""));

            } else {
                Log.e(TAG, "Decrypted data too short for device " + deviceId + ": " + locationBytes.length + " bytes");
            }

            if (isPanic) {
                triggerPanicAlert(deviceId, deviceName);
            }

        } catch (Exception e) {
            Log.e(TAG, "Error processing as Guardian for device " + deviceId, e);
        }
    }

    private byte[] decryptLocation(byte[] encryptedData) {
        try {
            String sharedKeyB64 = repository.getSharedKey().getValue();

            if (sharedKeyB64 == null || sharedKeyB64.isEmpty()) {
                Log.e(TAG, "No shared key available for decryption");
                return null;
            }

            byte[] sharedKeyBytes = Base64.decode(sharedKeyB64, Base64.NO_WRAP);

            byte[] aesKey = new byte[16];
            System.arraycopy(sharedKeyBytes, 0, aesKey, 0, Math.min(16, sharedKeyBytes.length));

            Log.d(TAG, "Decrypting with shared key (first 16 hex): " + bytesToHex(aesKey).substring(0, Math.min(32, bytesToHex(aesKey).length())));

            SecretKeySpec key = new SecretKeySpec(aesKey, "AES");
            Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");

            byte[] iv = new byte[16];
            for (int i = 0; i < 16; i++) {
                iv[i] = (byte) 0x42;
            }
            IvParameterSpec ivSpec = new IvParameterSpec(iv);

            cipher.init(Cipher.DECRYPT_MODE, key, ivSpec);
            byte[] decrypted = cipher.doFinal(encryptedData);

            Log.d(TAG, "Decryption successful - " + decrypted.length + " bytes");
            return decrypted;

        } catch (Exception e) {
            Log.e(TAG, "Decryption failed", e);
            return null;
        }
    }

    private void triggerPanicAlert(String deviceId, String deviceName) {
        long now = System.currentTimeMillis();
        if (now - lastPanicTime < PANIC_COOLDOWN_MS) {
            return;
        }
        lastPanicTime = now;

        Log.e(TAG, "🚨🚨🚨 PANIC TRIGGERED BY " + deviceName + " (" + deviceId + ") 🚨🚨🚨");

        Vibrator vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrator != null && vibrator.hasVibrator()) {
            long[] pattern = {
                    0, 500, 200, 500, 200, 500, 200, 500, 200, 500,
                    200, 500, 200, 500, 200, 500, 200, 500
            };

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1));
            } else {
                vibrator.vibrate(pattern, -1);
            }
        }

        try {
            Uri alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (alarmUri == null) {
                alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            }

            if (panicRingtone != null && panicRingtone.isPlaying()) {
                panicRingtone.stop();
            }

            panicRingtone = RingtoneManager.getRingtone(getApplicationContext(), alarmUri);

            if (panicRingtone != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    panicRingtone.setVolume(1.0f);
                }

                AudioManager audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                if (audioManager != null) {
                    int maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM);
                    audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxVolume, 0);
                }

                panicRingtone.play();

                handler.postDelayed(() -> {
                    if (panicRingtone != null && panicRingtone.isPlaying()) {
                        panicRingtone.stop();
                    }
                }, 10000);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error playing alarm", e);
        }

        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            Intent fullScreenIntent = new Intent(this, RunActivity.class);
            fullScreenIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

            PendingIntent fullScreenPendingIntent = PendingIntent.getActivity(
                    this, 0, fullScreenIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );

            NotificationCompat.Builder builder = new NotificationCompat.Builder(this, ALARM_CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_warning)
                    .setContentTitle("🚨 EMERGENCY PANIC ALERT 🚨")
                    .setContentText("URGENT: " + deviceName + " has triggered a panic alert!")
                    .setStyle(new NotificationCompat.BigTextStyle()
                            .bigText("EMERGENCY ALERT from " + deviceName + " (ID: " + deviceId + ")\n\n" +
                                    "This person needs immediate assistance!\n" +
                                    "Check their location NOW!"))
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setCategory(NotificationCompat.CATEGORY_ALARM)
                    .setAutoCancel(false)
                    .setOngoing(true)
                    .setVibrate(new long[] { 1000, 1000, 1000, 1000 })
                    .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                    .setFullScreenIntent(fullScreenPendingIntent, true)
                    .setColor(0xFFFF0000);

            manager.notify(PANIC_NOTIFICATION_ID, builder.build());
        }
    }

    private void storeLocationData(String deviceId, float lat, float lng, float accuracy, long timestamp) {
        repository.addToLocationDictionary(deviceId, "latitude", String.valueOf(lat));
        repository.addToLocationDictionary(deviceId, "longitude", String.valueOf(lng));
        repository.addToLocationDictionary(deviceId, "accuracy", String.valueOf(accuracy));
        repository.addToLocationDictionary(deviceId, "timestamp", String.valueOf(timestamp));
        repository.addToLocationDictionary(deviceId, "lastUpdate", String.valueOf(System.currentTimeMillis()));
    }

    private void createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Tracking Service",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Unified tracking service for Guardian and Ward modes");

            NotificationChannel alarmChannel = new NotificationChannel(
                    ALARM_CHANNEL_ID,
                    "Panic Alerts",
                    NotificationManager.IMPORTANCE_HIGH);
            alarmChannel.setDescription("Emergency panic alerts");
            alarmChannel.enableVibration(true);
            alarmChannel.setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
            );
            alarmChannel.setBypassDnd(true);
            alarmChannel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);

            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
                manager.createNotificationChannel(alarmChannel);
            }
        }
    }

    private void updateNotification(String status) {
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, createNotification(status));
        }
    }

    private Notification createNotification(String status) {
        Intent notificationIntent = new Intent(this, RunActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this, 0, notificationIntent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        String title = "";
        if ("Guardian".equals(deviceType)) {
            title = "Guardian Mode: Scanning for Wards";
        } else {
            title = "Ward Mode: Advertising Location";
        }

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(status)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();

        Log.d(TAG, "[" + deviceType + "] Service destroyed");

        if (panicRingtone != null && panicRingtone.isPlaying()) {
            panicRingtone.stop();
        }

        if (handler != null && advertisingRunnable != null) {
            handler.removeCallbacks(advertisingRunnable);
        }

        if ("Guardian".equals(deviceType) && scanner != null && scanCallback != null) {
            try {
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN)
                        == PackageManager.PERMISSION_GRANTED) {
                    scanner.stopScan(scanCallback);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error stopping scan", e);
            }
        }

        if ("Ward".equals(deviceType) && advertiser != null && advertisingCallback != null) {
            try {
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_ADVERTISE)
                        == PackageManager.PERMISSION_GRANTED) {
                    advertiser.stopAdvertisingSet(advertisingCallback);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error stopping advertising", e);
            }
        }

        if (fusedLocationClient != null && locationCallback != null) {
            fusedLocationClient.removeLocationUpdates(locationCallback);
        }
    }

    private String formatTimestamp(long timestamp) {
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
            Date date = new Date(timestamp * 1000L);
            return sdf.format(date);
        } catch (Exception e) {
            return "Invalid timestamp";
        }
    }

    private byte[] hexStringToBytes(String hex) {
        if (hex == null || hex.isEmpty())
            return new byte[0];
        String s = hex.trim();
        if (s.length() % 2 != 0)
            s = "0" + s;
        int len = s.length();
        byte[] out = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            out[i / 2] = (byte) Integer.parseInt(s.substring(i, i + 2), 16);
        }
        return out;
    }

    private String bytesToHex(byte[] bytes) {
        if (bytes == null || bytes.length == 0)
            return "";
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format("%02X", b & 0xFF));
        }
        return sb.toString();
    }

    public void forceShutdown() {
        Log.d(TAG, "Force shutdown requested");

        // Stop all operations
        if (handler != null && advertisingRunnable != null) {
            handler.removeCallbacks(advertisingRunnable);
        }

        // Stop scanning if active
        if ("Guardian".equals(deviceType) && scanner != null && scanCallback != null) {
            try {
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN)
                        == PackageManager.PERMISSION_GRANTED) {
                    scanner.stopScan(scanCallback);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error stopping scan during shutdown", e);
            }
        }

        // Stop advertising if active
        if ("Ward".equals(deviceType) && advertiser != null && advertisingCallback != null) {
            try {
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_ADVERTISE)
                        == PackageManager.PERMISSION_GRANTED) {
                    advertiser.stopAdvertisingSet(advertisingCallback);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error stopping advertising during shutdown", e);
            }
        }

        // Stop location updates
        if (fusedLocationClient != null && locationCallback != null) {
            fusedLocationClient.removeLocationUpdates(locationCallback);
        }

        // Stop panic alarm if playing
        if (panicRingtone != null && panicRingtone.isPlaying()) {
            panicRingtone.stop();
        }

        // Stop foreground service
        stopForeground(true);
        stopSelf();

        Log.d(TAG, "Service force shutdown completed");
    }
    // Add this inner class at the end of GuardianTrackingService class:
    public class LocalBinder extends Binder {
        public GuardianTrackingService getService() {
            return GuardianTrackingService.this;
        }
    }

    private final IBinder binder = new LocalBinder();

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }
}