package com.example.kith_final2;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

public class GlobalRepository {

    private static GlobalRepository instance;
    private final SharedPreferences prefs;
    private final Gson gson;

    // LiveData for reactive updates
    private final MutableLiveData<String> sharedKey = new MutableLiveData<>("");
    private final MutableLiveData<String> kA = new MutableLiveData<>("");
    private final MutableLiveData<String> kB = new MutableLiveData<>("");
    private final MutableLiveData<String> guardianId = new MutableLiveData<>("");
    private final MutableLiveData<String> deviceId = new MutableLiveData<>("");

    // NEW: Device type - "Guardian" or "Ward"
    private final MutableLiveData<String> deviceType = new MutableLiveData<>("");

    // ECDH keys
    private final MutableLiveData<String> guardianPrivateKey = new MutableLiveData<>("");
    private final MutableLiveData<String> guardianPublicKey = new MutableLiveData<>("");
    private final MutableLiveData<String> wardPrivateKey = new MutableLiveData<>("");
    private final MutableLiveData<String> wardPublicKey = new MutableLiveData<>("");

    // NEW: Own Location (for UI display when service is running)
    private final MutableLiveData<Location> lastKnownLocation = new MutableLiveData<>();

    // Dictionaries
    private final MutableLiveData<Map<String, String>> settingsDictionary = new MutableLiveData<>(new HashMap<>());
    private final MutableLiveData<Map<String, String>> nameDictionary = new MutableLiveData<>(new HashMap<>());
    private final MutableLiveData<Map<String, Map<String, String>>> locationDictionary = new MutableLiveData<>(new HashMap<>());

    // NEW: DeviceInfo dictionary
    private final MutableLiveData<Map<String, DeviceInfo>> deviceInfoDictionary = new MutableLiveData<>(new HashMap<>());

    // NEW: Panic State
    private final MutableLiveData<Boolean> isPanic = new MutableLiveData<>(false);

    private GlobalRepository(Context context) {
        prefs = context.getSharedPreferences("global_app_prefs", Context.MODE_PRIVATE);
        gson = new Gson();
        loadData();
    }

    public static synchronized GlobalRepository getInstance(Context context) {
        if (instance == null) {
            instance = new GlobalRepository(context.getApplicationContext());
        }
        return instance;
    }

    private void loadData() {
        sharedKey.setValue(prefs.getString("shared_key", ""));
        kA.setValue(prefs.getString("kA", ""));
        kB.setValue(prefs.getString("kB", ""));
        guardianId.setValue(prefs.getString("guardian_id", ""));
        deviceId.setValue(prefs.getString("device_id", ""));
        deviceType.setValue(prefs.getString("device_type", "")); // Load device type

        guardianPrivateKey.setValue(prefs.getString("guardian_private_key", ""));
        guardianPublicKey.setValue(prefs.getString("guardian_public_key", ""));
        wardPrivateKey.setValue(prefs.getString("ward_private_key", ""));
        wardPublicKey.setValue(prefs.getString("ward_public_key", ""));

        // Load dictionaries
        String settingsJson = prefs.getString("settings_dictionary", "{}");
        String nameJson = prefs.getString("name_dictionary", "{}");
        String locationJson = prefs.getString("location_dictionary", "{}");
        String deviceInfoJson = prefs.getString("device_info_dictionary", "{}"); // NEW

        Type mapType = new TypeToken<HashMap<String, String>>() {
        }.getType();
        Type nestedMapType = new TypeToken<HashMap<String, Map<String, String>>>() {
        }.getType();
        Type deviceInfoType = new TypeToken<HashMap<String, DeviceInfo>>() {
        }.getType(); // NEW

        Map<String, String> loadedSettings = gson.fromJson(settingsJson, mapType);
        settingsDictionary.setValue(loadedSettings != null ? loadedSettings : new HashMap<>());

        Map<String, String> loadedNames = gson.fromJson(nameJson, mapType);
        nameDictionary.setValue(loadedNames != null ? loadedNames : new HashMap<>());

        Map<String, Map<String, String>> loadedLocations = gson.fromJson(locationJson, nestedMapType);
        locationDictionary.setValue(loadedLocations != null ? loadedLocations : new HashMap<>());

        Map<String, DeviceInfo> loadedDeviceInfo = gson.fromJson(deviceInfoJson, deviceInfoType); // NEW
        deviceInfoDictionary.setValue(loadedDeviceInfo != null ? loadedDeviceInfo : new HashMap<>()); // NEW
    }

    // ====== GETTERS ======
    public LiveData<String> getSharedKey() {
        return sharedKey;
    }

    public LiveData<String> getKA() {
        return kA;
    }

    public LiveData<String> getKB() {
        return kB;
    }

    public LiveData<String> getGuardianId() {
        return guardianId;
    }

    public LiveData<String> getDeviceId() {
        return deviceId;
    }

    public LiveData<String> getDeviceType() {
        return deviceType;
    }

    public LiveData<Map<String, String>> getSettingsDictionary() {
        return settingsDictionary;
    }

    public LiveData<Map<String, String>> getNameDictionary() {
        return nameDictionary;
    }

    public LiveData<Map<String, Map<String, String>>> getLocationDictionary() {
        return locationDictionary;
    }

    public LiveData<String> getGuardianPrivateKey() {
        return guardianPrivateKey;
    }

    public LiveData<String> getGuardianPublicKey() {
        return guardianPublicKey;
    }

    // ADDED: Missing getters for Ward keys
    public LiveData<String> getWardPrivateKey() {
        return wardPrivateKey;
    }

    public LiveData<String> getWardPublicKey() {
        return wardPublicKey;
    }

    // ADDED: Missing getter for device info dictionary
    public LiveData<Map<String, DeviceInfo>> getDeviceInfoDictionary() {
        return deviceInfoDictionary;
    }

    // ADDED: Missing getter for last known location
    public LiveData<Location> getLastKnownLocation() {
        return lastKnownLocation;
    }

    public LiveData<Boolean> getIsPanic() {
        return isPanic;
    }

    // ====== SETTERS ======
    public void setSharedKey(String key) {
        sharedKey.setValue(key);
        prefs.edit().putString("shared_key", key).apply();
    }

    public void setKA(String key) {
        kA.setValue(key);
        prefs.edit().putString("kA", key).apply();
    }

    public void setKB(String key) {
        kB.setValue(key);
        prefs.edit().putString("kB", key).apply();
    }

    public void setGuardianId(String id) {
        guardianId.setValue(id);
        prefs.edit().putString("guardian_id", id).apply();
    }

    public void setDeviceId(String id) {
        deviceId.setValue(id);
        prefs.edit().putString("device_id", id).apply();
    }

    // NEW: Set device type
    public void setDeviceType(String type) {
        deviceType.setValue(type);
        prefs.edit().putString("device_type", type).apply();
    }

    public void setGuardianPrivateKey(String key) {
        guardianPrivateKey.setValue(key);
        prefs.edit().putString("guardian_private_key", key).apply();
    }

    public void setGuardianPublicKey(String key) {
        guardianPublicKey.setValue(key);
        prefs.edit().putString("guardian_public_key", key).apply();
    }

    public void setWardPrivateKey(String key) {
        wardPrivateKey.setValue(key);
        prefs.edit().putString("ward_private_key", key).apply();
    }

    public void setWardPublicKey(String key) {
        wardPublicKey.setValue(key);
        prefs.edit().putString("ward_public_key", key).apply();
    }

    public void setLastKnownLocation(Location location) {
        lastKnownLocation.postValue(location); // Use postValue for background thread safety
    }

    public void setIsPanic(boolean panic) {
        isPanic.setValue(panic);
    }

    // ====== SETTINGS DICTIONARY ======
    public void addToSettings(String key, String value) {
        Map<String, String> current = settingsDictionary.getValue();
        if (current == null)
            current = new HashMap<>();
        current.put(key, value);
        settingsDictionary.setValue(current);
        saveSettingsDictionary(current);
    }

    public void removeFromSettings(String key) {
        Map<String, String> current = settingsDictionary.getValue();
        if (current != null) {
            current.remove(key);
            settingsDictionary.setValue(current);
            saveSettingsDictionary(current);
        }
    }

    public String getSettingValue(String key) {
        Map<String, String> current = settingsDictionary.getValue();
        return current != null ? current.get(key) : null;
    }

    private void saveSettingsDictionary(Map<String, String> dict) {
        String json = gson.toJson(dict);
        prefs.edit().putString("settings_dictionary", json).apply();
    }

    // ====== NAME DICTIONARY ======
    public void addToNameDictionary(String id, String name) {
        Map<String, String> current = nameDictionary.getValue();
        if (current == null)
            current = new HashMap<>();
        current.put(id, name);
        nameDictionary.setValue(current);
        saveNameDictionary(current);
    }

    public void removeFromNameDictionary(String id) {
        Map<String, String> current = nameDictionary.getValue();
        if (current != null) {
            current.remove(id);
            nameDictionary.setValue(current);
            saveNameDictionary(current);
        }
    }

    public String getNameById(String id) {
        Map<String, String> current = nameDictionary.getValue();
        return current != null ? current.get(id) : null;
    }

    private void saveNameDictionary(Map<String, String> dict) {
        String json = gson.toJson(dict);
        prefs.edit().putString("name_dictionary", json).apply();
    }

    // ====== LOCATION DICTIONARY ======
    public void addToLocationDictionary(String deviceId, String key, String value) {
        Map<String, Map<String, String>> current = locationDictionary.getValue();
        if (current == null)
            current = new HashMap<>();

        Map<String, String> deviceData = current.get(deviceId);
        if (deviceData == null) {
            deviceData = new HashMap<>();
        }

        deviceData.put(key, value);
        current.put(deviceId, deviceData);

        locationDictionary.setValue(current);
        saveLocationDictionary(current);
    }

    public String getLocationValue(String deviceId, String key) {
        Map<String, Map<String, String>> current = locationDictionary.getValue();
        if (current == null)
            return null;

        Map<String, String> deviceData = current.get(deviceId);
        if (deviceData == null)
            return null;

        return deviceData.get(key);
    }

    public Map<String, String> getDeviceLocation(String deviceId) {
        Map<String, Map<String, String>> current = locationDictionary.getValue();
        if (current == null)
            return null;
        return current.get(deviceId);
    }

    public void removeDeviceLocation(String deviceId) {
        Map<String, Map<String, String>> current = locationDictionary.getValue();
        if (current != null) {
            current.remove(deviceId);
            locationDictionary.setValue(current);
            saveLocationDictionary(current);
        }
    }

    private void saveLocationDictionary(Map<String, Map<String, String>> dict) {
        String json = gson.toJson(dict);
        prefs.edit().putString("location_dictionary", json).apply();
    }

    // ====== NEW — DEVICE INFO DICTIONARY ======
    public void updateDeviceInfo(String id, double lat, double lon, float accuracy, long timestamp) {
        Map<String, DeviceInfo> current = deviceInfoDictionary.getValue();
        if (current == null) {
            current = new HashMap<>();
        }

        DeviceInfo info = current.get(id);

        // ADDED: Better logging
        Log.d("GlobalRepository", "=== updateDeviceInfo for device: " + id + " ===");
        Log.d("GlobalRepository", "New data - lat: " + lat + ", lon: " + lon +
                ", acc: " + accuracy + ", ts: " + timestamp + " (" +
                new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(timestamp * 1000)) + ")");

        // If no existing info, create new
        if (info == null) {
            Log.d("GlobalRepository", "No existing DeviceInfo - creating new one");
            info = new DeviceInfo(lat, lon, accuracy, timestamp);
            current.put(id, info);
            deviceInfoDictionary.setValue(current);
            saveDeviceInfoDictionary(current);
            return;
        }

        // Compare timestamps — ONLY update if the new timestamp is newer
        long existingTimestamp = info.getTimestamp();
        Log.d("GlobalRepository", "Existing data - lat: " + info.getLatitude() + ", lon: " + info.getLongitude() +
                ", acc: " + info.getAccuracy() + ", ts: " + existingTimestamp + " (" +
                new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(existingTimestamp * 1000)) + ")");

        Log.d("GlobalRepository", "Timestamp comparison: " + timestamp + " > " + existingTimestamp + " = " + (timestamp > existingTimestamp));

        if (timestamp >= existingTimestamp) {
            Log.d("GlobalRepository", "New timestamp is NEWER - updating DeviceInfo");
            info.setLatitude(lat);
            info.setLongitude(lon);
            info.setAccuracy(accuracy);
            info.setTimestamp(timestamp);

            current.put(id, info);
            deviceInfoDictionary.setValue(current);
            saveDeviceInfoDictionary(current);
        } else {
            Log.d("GlobalRepository", "Existing timestamp is NEWER or EQUAL - NOT updating");
            Log.d("GlobalRepository", "Difference: " + (existingTimestamp - timestamp) + " seconds (" +
                    (existingTimestamp - timestamp)/60 + " minutes)");
        }

        Log.d("GlobalRepository", "=== End updateDeviceInfo ===");
    }

    public DeviceInfo getDeviceInfo(String id) {
        Map<String, DeviceInfo> current = deviceInfoDictionary.getValue();
        return current != null ? current.get(id) : null;
    }

    public void removeDeviceInfo(String id) {
        Map<String, DeviceInfo> current = deviceInfoDictionary.getValue();
        if (current != null) {
            current.remove(id);
            deviceInfoDictionary.setValue(current);
            saveDeviceInfoDictionary(current);
        }
    }

    private void saveDeviceInfoDictionary(Map<String, DeviceInfo> dict) {
        String json = gson.toJson(dict);
        prefs.edit().putString("device_info_dictionary", json).apply();
    }

    // ====== ID GENERATION ======
    public String generateUniqueId() {
        Map<String, String> current = nameDictionary.getValue();
        if (current == null)
            current = new HashMap<>();

        Random random = new Random();
        String id;
        int attempts = 0;
        int maxAttempts = 256;

        do {
            byte[] bytes = new byte[1];
            random.nextBytes(bytes);
            id = String.format("%02X", bytes[0] & 0xFF);
            attempts++;
        } while (current.containsKey(id) && attempts < maxAttempts);

        if (attempts >= maxAttempts) {
            throw new RuntimeException("Unable to generate unique ID - all 256 IDs are used");
        }

        return id;
    }

    public boolean nameExists(String name) {
        Map<String, String> current = nameDictionary.getValue();
        if (current == null)
            return false;

        for (String value : current.values()) {
            String existingName = value.split(" \\(")[0];
            if (existingName.equalsIgnoreCase(name.trim())) {
                return true;
            }
        }
        return false;
    }

    public void logDeviceInfoDictionary() {
        Map<String, DeviceInfo> current = deviceInfoDictionary.getValue();
        if (current == null || current.isEmpty()) {
            Log.d("GlobalRepository", "DeviceInfo dictionary is empty");
            return;
        }

        Log.d("GlobalRepository", "=== DEVICE INFO DICTIONARY (" + current.size() + " devices) ===");
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);

        for (Map.Entry<String, DeviceInfo> entry : current.entrySet()) {
            DeviceInfo info = entry.getValue();
            String name = getNameById(entry.getKey());
            Date date = new Date(info.getTimestamp() * 1000L);
            Log.d("GlobalRepository", String.format("  %s (%s): lat=%.6f, lon=%.6f, acc=%.0fm, ts=%d (%s)",
                    entry.getKey(),
                    name != null ? name : "unnamed",
                    info.getLatitude(),
                    info.getLongitude(),
                    info.getAccuracy(),
                    info.getTimestamp(),
                    sdf.format(date)));
        }
        Log.d("GlobalRepository", "=== END DEVICE INFO DICTIONARY ===");
    }

    // ====== CLEAR ALL DATA ======
// ====== CLEAR ALL DATA ======
    public void clearAllData() {
        prefs.edit().clear().apply();
        sharedKey.setValue("");
        kA.setValue("");
        kB.setValue("");
        guardianId.setValue("");
        deviceId.setValue("");
        deviceType.setValue("");
        guardianPrivateKey.setValue("");
        guardianPublicKey.setValue("");
        wardPrivateKey.setValue("");
        wardPublicKey.setValue("");
        settingsDictionary.setValue(new HashMap<>());
        nameDictionary.setValue(new HashMap<>());
        locationDictionary.setValue(new HashMap<>());
        deviceInfoDictionary.setValue(new HashMap<>());
        isPanic.setValue(false);
        lastKnownLocation.setValue(null); // CRITICAL: Clear location too
    }
}