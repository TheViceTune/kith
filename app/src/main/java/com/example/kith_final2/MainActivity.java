package com.example.kith_final2;

import android.Manifest;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;

import org.json.JSONObject;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.crypto.KeyAgreement;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private Button confirmNameBtn;
    private GlobalDataViewModel viewModel;

    private KeyPair guardianKeyPair;
    private KeyPair wardKeyPair;

    // QR Scanner components
    private AlertDialog qrScanDialog;
    private ProcessCameraProvider cameraProvider;
    private BarcodeScanner barcodeScanner;
    private ExecutorService cameraExecutor;
    private PreviewView cameraPreview;
    private TextView scanStatusText;
    private boolean isScanning = false;

    // Bluetooth components
    private BluetoothAdapter bluetoothAdapter;
    private static final int REQUEST_ENABLE_BT = 1;

    private final ActivityResultLauncher<String[]> requestPermissionsLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(),
            permissions -> {
                boolean allGranted = true;
                List<String> deniedPermissions = new ArrayList<>();

                for (Map.Entry<String, Boolean> entry : permissions.entrySet()) {
                    if (!entry.getValue()) {
                        allGranted = false;
                        deniedPermissions.add(entry.getKey());
                    }
                }

                if (allGranted) {
                    Toast.makeText(MainActivity.this,
                            "All permissions granted!",
                            Toast.LENGTH_SHORT).show();
                    enableBluetooth();
                    enableUI();
                } else {
                    StringBuilder deniedMessage = new StringBuilder("Required permissions denied:\n");
                    for (String permission : deniedPermissions) {
                        deniedMessage.append(getPermissionName(permission)).append("\n");
                    }

                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle("Permissions Required")
                            .setMessage(deniedMessage.toString())
                            .setPositiveButton("Request Again", (dialog, which) -> {
                                requestAllPermissions();
                            })
                            .setNegativeButton("Exit", (dialog, which) -> {
                                finish();
                            })
                            .setCancelable(false)
                            .show();
                }
            });

    private final ActivityResultLauncher<String> requestCameraPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(),
            isGranted -> {
                if (isGranted) {
                    startCameraInDialog();
                } else {
                    Toast.makeText(MainActivity.this,
                            "Camera permission is required to scan QR codes",
                            Toast.LENGTH_LONG).show();
                    if (qrScanDialog != null && qrScanDialog.isShowing()) {
                        qrScanDialog.dismiss();
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        viewModel = new ViewModelProvider(this).get(GlobalDataViewModel.class);

        // Initialize Bluetooth
        BluetoothManager bluetoothManager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        if (bluetoothManager != null) {
            bluetoothAdapter = bluetoothManager.getAdapter();
        }

        cameraExecutor = Executors.newSingleThreadExecutor();
        BarcodeScannerOptions options = new BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build();
        barcodeScanner = BarcodeScanning.getClient(options);

        disableUI();

        if (checkAllPermissions()) {
            enableBluetooth();
            enableUI();
        } else {
            showPermissionExplanationDialog();
        }
    }

    private void enableBluetooth() {
        if (bluetoothAdapter == null) {
            Toast.makeText(this, "Bluetooth not supported on this device", Toast.LENGTH_LONG).show();
            return;
        }

        if (!bluetoothAdapter.isEnabled()) {
            Intent enableBtIntent = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED) {
                startActivityForResult(enableBtIntent, REQUEST_ENABLE_BT);
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_ENABLE_BT) {
            if (resultCode == RESULT_OK) {
                Toast.makeText(this, "Bluetooth enabled", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Bluetooth is required for this app", Toast.LENGTH_LONG).show();
            }
        }
    }

    private boolean checkAllPermissions() {
        List<String> requiredPermissions = getRequiredPermissions();

        for (String permission : requiredPermissions) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private List<String> getRequiredPermissions() {
        List<String> permissions = new ArrayList<>();

        permissions.add(Manifest.permission.CAMERA);
        permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
        permissions.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        permissions.add(Manifest.permission.BLUETOOTH);
        permissions.add(Manifest.permission.BLUETOOTH_ADMIN);
        permissions.add(Manifest.permission.VIBRATE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.add(Manifest.permission.BLUETOOTH_SCAN);
            permissions.add(Manifest.permission.BLUETOOTH_CONNECT);
            permissions.add(Manifest.permission.BLUETOOTH_ADVERTISE);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            permissions.add(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            permissions.add(Manifest.permission.FOREGROUND_SERVICE);
        }

        return permissions;
    }

    private void showPermissionExplanationDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Permissions Required")
                .setMessage("This app needs several permissions to function properly:\n\n" +
                        "• Camera: To scan QR codes for device pairing\n" +
                        "• Location: For BLE device discovery and geolocation\n" +
                        "• Bluetooth: For device communication and tracking\n" +
                        "• Notifications: For alerts and status updates\n" +
                        "• Vibrate: For panic alerts\n" +
                        "• Background Location: For continuous tracking\n" +
                        "• Foreground Service: To run tracking in background\n\n" +
                        "Please grant all permissions to use the app.")
                .setPositiveButton("Continue", (dialog, which) -> {
                    requestAllPermissions();
                })
                .setNegativeButton("Exit", (dialog, which) -> {
                    finish();
                })
                .setCancelable(false)
                .show();
    }

    private void requestAllPermissions() {
        List<String> permissionsToRequest = new ArrayList<>();
        List<String> requiredPermissions = getRequiredPermissions();

        for (String permission : requiredPermissions) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                permissionsToRequest.add(permission);
            }
        }

        if (!permissionsToRequest.isEmpty()) {
            String[] permissionsArray = permissionsToRequest.toArray(new String[0]);
            requestPermissionsLauncher.launch(permissionsArray);
        } else {
            enableBluetooth();
            enableUI();
            Toast.makeText(this, "All permissions already granted!", Toast.LENGTH_SHORT).show();
        }
    }

    private String getPermissionName(String permission) {
        switch (permission) {
            case Manifest.permission.CAMERA:
                return "Camera";
            case Manifest.permission.ACCESS_FINE_LOCATION:
                return "Precise Location";
            case Manifest.permission.ACCESS_COARSE_LOCATION:
                return "Approximate Location";
            case Manifest.permission.ACCESS_BACKGROUND_LOCATION:
                return "Background Location";
            case Manifest.permission.BLUETOOTH:
                return "Bluetooth";
            case Manifest.permission.BLUETOOTH_ADMIN:
                return "Bluetooth Admin";
            case Manifest.permission.BLUETOOTH_SCAN:
                return "Bluetooth Scan";
            case Manifest.permission.BLUETOOTH_CONNECT:
                return "Bluetooth Connect";
            case Manifest.permission.BLUETOOTH_ADVERTISE:
                return "Bluetooth Advertise";
            case Manifest.permission.POST_NOTIFICATIONS:
                return "Notifications";
            case Manifest.permission.VIBRATE:
                return "Vibrate";
            case Manifest.permission.FOREGROUND_SERVICE:
                return "Foreground Service";
            default:
                return permission;
        }
    }

    private void disableUI() {
        confirmNameBtn = findViewById(R.id.guardianConfirmButton);
        Button wardBtn = findViewById(R.id.wardConfirmButton);

        confirmNameBtn.setEnabled(false);
        confirmNameBtn.setAlpha(0.5f);

        wardBtn.setEnabled(false);
        wardBtn.setAlpha(0.5f);

        confirmNameBtn.setOnClickListener(null);
        wardBtn.setOnClickListener(null);
    }

    private void enableUI() {
        confirmNameBtn = findViewById(R.id.guardianConfirmButton);
        Button wardBtn = findViewById(R.id.wardConfirmButton);

        confirmNameBtn.setEnabled(true);
        confirmNameBtn.setAlpha(1.0f);

        wardBtn.setEnabled(true);
        wardBtn.setAlpha(1.0f);

        confirmNameBtn.setOnClickListener(v -> {
            viewModel.clearAllData();
            generateECDHKeys();
            generateGuardianId();
            generateSharedKey(); // CRITICAL FIX: Generate shared key for Guardian

            String guardianDeviceId = viewModel.generateUniqueId();
            viewModel.setDeviceId(guardianDeviceId);
            viewModel.setDeviceType("Guardian");

            Log.d(TAG, "=== GUARDIAN CREATED ===");
            Log.d(TAG, "Guardian ID: " + viewModel.getGuardianId().getValue());
            Log.d(TAG, "Device ID: " + guardianDeviceId);
            Log.d(TAG, "Shared Key: " + viewModel.getSharedKey().getValue().substring(0, 16) + "...");
            Log.d(TAG, "=======================");

            startRunActivity();
        });

        wardBtn.setOnClickListener(v -> showQRScanDialog());
    }

    private void generateGuardianId() {
        Random random = new Random();
        int guardianId = 0x8000 + random.nextInt(0x8000);
        String guardianIdHex = String.format("%04X", guardianId);

        viewModel.setGuardianId(guardianIdHex);
        Log.d(TAG, "Generated Guardian ID: " + guardianIdHex);
    }

    // CRITICAL FIX: Generate shared key from ECDH for Guardian
    private void generateSharedKey() {
        try {
            if (guardianKeyPair == null || wardKeyPair == null) {
                Log.e(TAG, "Key pairs not generated!");
                return;
            }

            // Perform ECDH key agreement
            KeyAgreement keyAgreement = KeyAgreement.getInstance("ECDH");
            keyAgreement.init(guardianKeyPair.getPrivate());
            keyAgreement.doPhase(wardKeyPair.getPublic(), true);
            byte[] sharedSecret = keyAgreement.generateSecret();

            // Derive consistent 32-byte key using SHA-256
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] derivedKey = digest.digest(sharedSecret);

            // Convert to Base64 for storage
            String sharedKeyB64 = Base64.encodeToString(derivedKey, Base64.NO_WRAP);
            viewModel.setSharedKey(sharedKeyB64);

            Log.d(TAG, "Generated Shared Key from ECDH: " + sharedKeyB64.substring(0, 16) + "...");

        } catch (Exception e) {
            Log.e(TAG, "Error generating shared key", e);
        }
    }

    private void showQRScanDialog() {
        viewModel.clearAllData();
        viewModel.setDeviceType("Ward");
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View scanView = getLayoutInflater().inflate(R.layout.dialog_qr_scan, null);

        Button startScanBtn = scanView.findViewById(R.id.startScanButton);
        scanStatusText = scanView.findViewById(R.id.scanStatusText);
        FrameLayout qrScannerContainer = scanView.findViewById(R.id.qrScannerContainer);

        builder.setView(scanView);
        qrScanDialog = builder.create();
        qrScanDialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);

        View cameraView = getLayoutInflater().inflate(R.layout.camera_preview, qrScannerContainer, false);
        qrScannerContainer.addView(cameraView);
        cameraPreview = cameraView.findViewById(R.id.cameraPreview);

        startScanBtn.setOnClickListener(v -> {
            if (!isScanning) {
                checkCameraPermissionForScan();
            } else {
                stopCamera();
                startScanBtn.setText("Start Scan");
                scanStatusText.setText("Ready to scan");
                isScanning = false;
            }
        });

        qrScanDialog.setOnDismissListener(dialog -> {
            stopCamera();
            isScanning = false;
        });

        qrScanDialog.show();
    }

    private void checkCameraPermissionForScan() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCameraInDialog();
        } else {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void startCameraInDialog() {
        if (cameraPreview == null) {
            Log.e(TAG, "Camera preview is null");
            return;
        }

        scanStatusText.setText("Scanning...");
        isScanning = true;

        ListenableFuture<ProcessCameraProvider> cameraProviderFuture = ProcessCameraProvider.getInstance(this);

        cameraProviderFuture.addListener(() -> {
            try {
                cameraProvider = cameraProviderFuture.get();
                bindCameraUseCases();
            } catch (Exception e) {
                Log.e(TAG, "Camera initialization failed", e);
                scanStatusText.setText("Camera failed to start");
                isScanning = false;
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void bindCameraUseCases() {
        if (cameraProvider == null || cameraPreview == null) {
            return;
        }

        cameraProvider.unbindAll();

        CameraSelector cameraSelector = new CameraSelector.Builder()
                .requireLensFacing(CameraSelector.LENS_FACING_BACK)
                .build();

        Preview preview = new Preview.Builder().build();
        preview.setSurfaceProvider(cameraPreview.getSurfaceProvider());

        ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setTargetResolution(new android.util.Size(1280, 720))
                .build();

        imageAnalysis.setAnalyzer(cameraExecutor, imageProxy -> {
            try {
                InputImage image = InputImage.fromMediaImage(
                        imageProxy.getImage(),
                        imageProxy.getImageInfo().getRotationDegrees());

                barcodeScanner.process(image)
                        .addOnSuccessListener(barcodes -> {
                            if (!barcodes.isEmpty() && isScanning) {
                                Barcode barcode = barcodes.get(0);
                                String qrContent = barcode.getRawValue();

                                Log.d(TAG, "QR Code detected: " + qrContent);

                                runOnUiThread(() -> {
                                    handleScannedQR(qrContent);
                                    imageProxy.close();
                                });
                            } else {
                                imageProxy.close();
                            }
                        })
                        .addOnFailureListener(e -> {
                            Log.e(TAG, "Barcode scanning failed", e);
                            imageProxy.close();
                        });

            } catch (Exception e) {
                Log.e(TAG, "Image analysis failed", e);
                imageProxy.close();
            }
        });

        try {
            Camera camera = cameraProvider.bindToLifecycle(
                    this, cameraSelector, preview, imageAnalysis);

            camera.getCameraControl().setLinearZoom(0.1f);

        } catch (Exception e) {
            Log.e(TAG, "Camera binding failed", e);
            scanStatusText.setText("Camera error");
            isScanning = false;
        }
    }

    private void handleScannedQR(String qrContent) {
        try {
            JSONObject qrData = new JSONObject(qrContent);

            String deviceId = qrData.getString("id");
            String guardianId = qrData.getString("guardianId");
            String sharedKey = qrData.getString("sharedKey");
            String name = qrData.optString("name", "Unknown");
            String role = qrData.optString("role", "Unknown");

            if (!isValidHexId(deviceId, 1) || !isValidHexId(guardianId, 2)) {
                scanStatusText.setText("Invalid ID format");
                Toast.makeText(this, "Invalid ID format in QR code", Toast.LENGTH_SHORT).show();
                return;
            }

            Log.d(TAG, "=== QR CODE SCANNED ===");
            Log.d(TAG, "Device ID: " + deviceId);
            Log.d(TAG, "Guardian ID: " + guardianId);
            Log.d(TAG, "Shared Key: " + sharedKey.substring(0, 16) + "...");
            Log.d(TAG, "Name: " + name);
            Log.d(TAG, "Role: " + role);
            Log.d(TAG, "======================");

            // Store QR data
            viewModel.setDeviceId(deviceId);
            viewModel.setGuardianId(guardianId);
            viewModel.setSharedKey(sharedKey); // CRITICAL: Store shared key
            viewModel.addToNameDictionary(deviceId, name + " (" + role + ")");

            String currentType = viewModel.getDeviceType().getValue();
            if (!"Guardian".equals(currentType)) {
                viewModel.setDeviceType("Ward");
            }

            viewModel.updateDeviceInfo(deviceId, 0.0, 0.0, 999.0f, System.currentTimeMillis() / 1000);

            scanStatusText.setText("QR Code verified!");
            stopCamera();

            new AlertDialog.Builder(this)
                    .setTitle("QR Scan Successful")
                    .setMessage("Device: " + name + "\n" +
                            "Role: " + role + "\n" +
                            "Device ID: " + deviceId + "\n" +
                            "Guardian Group ID: " + guardianId + "\n" +
                            "Shared Key Stored: Yes")
                    .setPositiveButton("Continue", (dialog, which) -> {
                        if (qrScanDialog != null && qrScanDialog.isShowing()) {
                            qrScanDialog.dismiss();
                        }
                        String currentDeviceType = viewModel.getDeviceType().getValue();
                        if ("Guardian".equals(currentDeviceType)) {
                            startRunActivity();
                        } else {
                            startWardActivity();
                        }
                    })
                    .setNegativeButton("Scan Again", (dialog, which) -> {
                        scanStatusText.setText("Ready to scan");
                        isScanning = false;
                        Button startBtn = qrScanDialog.findViewById(R.id.startScanButton);
                        if (startBtn != null) {
                            startBtn.setText("Start Scan");
                        }
                    })
                    .show();

        } catch (Exception e) {
            Log.e(TAG, "Failed to parse QR code", e);
            scanStatusText.setText("Invalid QR format");
            Toast.makeText(this, "Invalid QR code format", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean isValidHexId(String id, int expectedBytes) {
        if (id == null || id.isEmpty())
            return false;
        String hexPattern = "^[0-9A-Fa-f]{" + (expectedBytes * 2) + "}$";
        return id.matches(hexPattern);
    }

    private void stopCamera() {
        if (cameraProvider != null) {
            cameraProvider.unbindAll();
        }
        isScanning = false;
    }

    private void startRunActivity() {
        String deviceType = viewModel.getDeviceType().getValue();
        String deviceId = viewModel.getDeviceId().getValue();
        String guardianId = viewModel.getGuardianId().getValue();

        Log.d(TAG, "Starting RunActivity as " + deviceType);
        Log.d(TAG, "  Device ID: " + deviceId);
        Log.d(TAG, "  Guardian ID: " + guardianId);

        Intent runIntent = new Intent(MainActivity.this, RunActivity.class);
        startActivity(runIntent);
    }

    private void startWardActivity() {
        Intent intent = new Intent(MainActivity.this, WardActivity.class);
        startActivity(intent);
    }

    private void generateECDHKeys() {
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC");
            ECGenParameterSpec ecSpec = new ECGenParameterSpec("secp256r1");
            kpg.initialize(ecSpec);

            guardianKeyPair = kpg.generateKeyPair();
            PrivateKey guardianPrivate = guardianKeyPair.getPrivate();
            PublicKey guardianPublic = guardianKeyPair.getPublic();

            wardKeyPair = kpg.generateKeyPair();
            PrivateKey wardPrivate = wardKeyPair.getPrivate();
            PublicKey wardPublic = wardKeyPair.getPublic();

            String guardianPrivateB64 = Base64.encodeToString(guardianPrivate.getEncoded(), Base64.NO_WRAP);
            String guardianPublicB64 = Base64.encodeToString(guardianPublic.getEncoded(), Base64.NO_WRAP);
            String wardPrivateB64 = Base64.encodeToString(wardPrivate.getEncoded(), Base64.NO_WRAP);
            String wardPublicB64 = Base64.encodeToString(wardPublic.getEncoded(), Base64.NO_WRAP);

            viewModel.setGuardianPrivateKey(guardianPrivateB64);
            viewModel.setGuardianPublicKey(guardianPublicB64);
            viewModel.setWardPrivateKey(wardPrivateB64);
            viewModel.setWardPublicKey(wardPublicB64);

            Log.d(TAG, "=== ECDH Key Generation Complete ===");

        } catch (Exception e) {
            Log.e(TAG, "Error generating ECDH keys", e);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Log.d("MainActivity", "MainActivity destroyed - stopping services");

        // Stop any running services when activity is destroyed
        Intent serviceIntent = new Intent(this, GuardianTrackingService.class);
        stopService(serviceIntent);
    }

    public KeyPair getGuardianKeyPair() {
        return guardianKeyPair;
    }

    public KeyPair getWardKeyPair() {
        return wardKeyPair;
    }
}