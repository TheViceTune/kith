package com.example.kith_final2;

import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

public class PairingFragment extends Fragment {

    private static final String TAG = "PairingFragment";
    private GlobalDataViewModel viewModel;
    private LinearLayout pairingListContainer;
    private Set<String> addedIds = new HashSet<>();

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_pairing, container, false);

        viewModel = new ViewModelProvider(requireActivity()).get(GlobalDataViewModel.class);

        pairingListContainer = view.findViewById(R.id.pairingListContainer);
        ImageButton addPairingButton = view.findViewById(R.id.addPairingButton);

        addPairingButton.setOnClickListener(v -> {
            AlertDialog.Builder builder = new AlertDialog.Builder(requireContext());
            LayoutInflater dialogInflater = getLayoutInflater();
            View dialogView = dialogInflater.inflate(R.layout.dialog_input_name, null);

            EditText nameInput = dialogView.findViewById(R.id.nameInputField);
            Button wardBtn = dialogView.findViewById(R.id.submitWardButton);

            builder.setView(dialogView);

            AlertDialog dialog = builder.create();
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.show();

            wardBtn.setOnClickListener(btn -> {
                String name = nameInput.getText().toString().trim();
                if (name.isEmpty()) {
                    Toast.makeText(requireContext(), "Please enter a name", Toast.LENGTH_SHORT).show();
                } else if (viewModel.nameExists(name)) {
                    Toast.makeText(requireContext(), "A person with this name already exists", Toast.LENGTH_SHORT).show();
                } else {
                    handleUserInput(name, "Ward");
                    dialog.dismiss();
                }
            });
        });

        loadExistingPairings();

        return view;
    }

    private void handleUserInput(String name, String role) {
        try {
            String uniqueId = viewModel.generateUniqueId();

            String nameWithRole = name + " (" + role + ")";
            viewModel.addToNameDictionary(uniqueId, nameWithRole);

            Log.d(TAG, "Generated ID: " + uniqueId + " for " + nameWithRole);

            if (!addedIds.contains(uniqueId)) {
                addPairingCard(uniqueId, name, role);
                addedIds.add(uniqueId);
            }

            showQRCodeDialog(uniqueId, nameWithRole, role);

        } catch (Exception e) {
            Log.e(TAG, "Error handling user input", e);
            Toast.makeText(requireContext(), "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void loadExistingPairings() {
        viewModel.getNameDictionary().observe(getViewLifecycleOwner(), nameDict -> {
            addedIds.clear();
            pairingListContainer.removeAllViews();

            if (nameDict != null && !nameDict.isEmpty()) {
                for (String id : nameDict.keySet()) {
                    String nameWithRole = nameDict.get(id);
                    if (nameWithRole != null && nameWithRole.contains("(")) {
                        String[] parts = nameWithRole.split(" \\(");
                        String name = parts[0];
                        String role = parts[1].replace(")", "");

                        if (!addedIds.contains(id)) {
                            addPairingCard(id, name, role);
                            addedIds.add(id);
                        }
                    }
                }
            }
        });
    }

    private void addPairingCard(String id, String name, String role) {
        for (int i = 0; i < pairingListContainer.getChildCount(); i++) {
            View existingCard = pairingListContainer.getChildAt(i);
            TextView rightText = existingCard.findViewById(R.id.pairingRightText);
            if (rightText != null && rightText.getText().toString().contains(id)) {
                return;
            }
        }

        View cardView = getLayoutInflater().inflate(R.layout.item_pairing_card, pairingListContainer, false);

        TextView nameText = cardView.findViewById(R.id.pairingNameText);
        TextView middleText = cardView.findViewById(R.id.pairingMiddleText);
        TextView rightText = cardView.findViewById(R.id.pairingRightText);

        nameText.setText(name);
        middleText.setText(role);
        rightText.setText("ID: " + id);

        cardView.setOnClickListener(v -> {
            String nameWithRole = name + " (" + role + ")";
            showQRCodeDialog(id, nameWithRole, role);
        });

        ImageButton deleteButton = cardView.findViewById(R.id.pairingDeleteButton);
        if (deleteButton != null) {
            deleteButton.setOnClickListener(v -> {
                viewModel.removeFromNameDictionary(id);
                addedIds.remove(id);
                pairingListContainer.removeView(cardView);
                Toast.makeText(requireContext(), "Removed " + name, Toast.LENGTH_SHORT).show();
            });
        }

        pairingListContainer.addView(cardView);
    }

    private void showQRCodeDialog(String id, String nameWithRole, String role) {
        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext());
        View qrView = getLayoutInflater().inflate(R.layout.dialog_qr_code, null);

        ImageView qrImageView = qrView.findViewById(R.id.qrCodeImageView);
        TextView qrInfoText = qrView.findViewById(R.id.qrInfoText);
        Button closeButton = qrView.findViewById(R.id.closeQrButton);

        qrInfoText.setText("QR Code for " + nameWithRole + "\nID: " + id);

        // CRITICAL FIX: Get Guardian ID and Shared Key from repository
        String guardianId = viewModel.getGuardianId().getValue();
        String sharedKey = viewModel.getSharedKey().getValue();

        if (sharedKey == null || sharedKey.isEmpty()) {
            Toast.makeText(requireContext(),
                    "ERROR: Shared key not found! Please restart the app.",
                    Toast.LENGTH_LONG).show();
            Log.e(TAG, "Shared key is null or empty!");
            return;
        }

        // Create JSON payload for QR code
        try {
            JSONObject qrData = new JSONObject();
            qrData.put("id", id); // Device-specific 1-byte ID
            qrData.put("guardianId", guardianId); // Guardian group 2-byte ID
            qrData.put("sharedKey", sharedKey); // CRITICAL: Use actual shared key from repository
            qrData.put("name", nameWithRole);
            qrData.put("role", role);

            String qrContent = qrData.toString();

            Log.d(TAG, "=== QR CODE GENERATED ===");
            Log.d(TAG, "Device ID: " + id);
            Log.d(TAG, "Guardian ID: " + guardianId);
            Log.d(TAG, "Shared Key: " + sharedKey.substring(0, Math.min(16, sharedKey.length())) + "...");
            Log.d(TAG, "Name: " + nameWithRole);
            Log.d(TAG, "========================");

            // Generate QR code bitmap
            Bitmap qrBitmap = generateQRCode(qrContent, 512, 512);
            qrImageView.setImageBitmap(qrBitmap);

        } catch (Exception e) {
            Log.e(TAG, "Error creating QR code data", e);
            Toast.makeText(requireContext(), "Error generating QR code", Toast.LENGTH_SHORT).show();
            return;
        }

        builder.setView(qrView);
        AlertDialog qrDialog = builder.create();
        qrDialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);

        closeButton.setOnClickListener(v -> qrDialog.dismiss());

        qrDialog.show();
    }

    private Bitmap generateQRCode(String content, int width, int height) {
        try {
            QRCodeWriter writer = new QRCodeWriter();
            BitMatrix bitMatrix = writer.encode(content, BarcodeFormat.QR_CODE, width, height);

            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565);

            for (int x = 0; x < width; x++) {
                for (int y = 0; y < height; y++) {
                    bitmap.setPixel(x, y, bitMatrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
                }
            }

            return bitmap;

        } catch (WriterException e) {
            Log.e(TAG, "Error generating QR code", e);
            return null;
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        addedIds.clear();
    }
}