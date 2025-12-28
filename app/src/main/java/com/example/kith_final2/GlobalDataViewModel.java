package com.example.kith_final2;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;

import android.location.Location;
import java.util.Map;

public class GlobalDataViewModel extends AndroidViewModel {

    private final GlobalRepository repository;

    public GlobalDataViewModel(@NonNull Application application) {
        super(application);
        repository = GlobalRepository.getInstance(application);
    }

    // ====== BASIC GETTERS ======
    public LiveData<String> getSharedKey() {
        return repository.getSharedKey();
    }

    public LiveData<String> getKA() {
        return repository.getKA();
    }

    public LiveData<String> getKB() {
        return repository.getKB();
    }

    public LiveData<String> getGuardianId() {
        return repository.getGuardianId();
    }

    public LiveData<String> getDeviceId() {
        return repository.getDeviceId();
    }

    // NEW: Device type getter
    public LiveData<String> getDeviceType() {
        return repository.getDeviceType();
    }

    public LiveData<Map<String, String>> getSettingsDictionary() {
        return repository.getSettingsDictionary();
    }

    public LiveData<Map<String, String>> getNameDictionary() {
        return repository.getNameDictionary();
    }

    public LiveData<Map<String, Map<String, String>>> getLocationDictionary() {
        return repository.getLocationDictionary();
    }

    public LiveData<String> getGuardianPrivateKey() {
        return repository.getGuardianPrivateKey();
    }

    public LiveData<String> getGuardianPublicKey() {
        return repository.getGuardianPublicKey();
    }

    public LiveData<String> getWardPrivateKey() {
        return repository.getWardPrivateKey();
    }

    public LiveData<String> getWardPublicKey() {
        return repository.getWardPublicKey();
    }

    // NEW
    public LiveData<Map<String, DeviceInfo>> getDeviceInfoDictionary() {
        return repository.getDeviceInfoDictionary();
    }

    public LiveData<Boolean> getIsPanic() {
        return repository.getIsPanic();
    }

    public LiveData<Location> getLastKnownLocation() {
        return repository.getLastKnownLocation();
    }

    // ====== SETTERS ======
    public void setSharedKey(String key) {
        repository.setSharedKey(key);
    }

    public void setKA(String key) {
        repository.setKA(key);
    }

    public void setKB(String key) {
        repository.setKB(key);
    }

    public void setGuardianId(String id) {
        repository.setGuardianId(id);
    }

    public void setDeviceId(String id) {
        repository.setDeviceId(id);
    }

    // NEW: Device type setter
    public void setDeviceType(String type) {
        repository.setDeviceType(type);
    }

    public void setGuardianPrivateKey(String key) {
        repository.setGuardianPrivateKey(key);
    }

    public void setGuardianPublicKey(String key) {
        repository.setGuardianPublicKey(key);
    }

    public void setWardPrivateKey(String key) {
        repository.setWardPrivateKey(key);
    }

    public void setWardPublicKey(String key) {
        repository.setWardPublicKey(key);
    }

    public void setIsPanic(boolean panic) {
        repository.setIsPanic(panic);
    }

    // ====== SETTINGS DICTIONARY METHODS ======
    public void addToSettings(String key, String value) {
        repository.addToSettings(key, value);
    }

    public void removeFromSettings(String key) {
        repository.removeFromSettings(key);
    }

    public String getSettingValue(String key) {
        return repository.getSettingValue(key);
    }

    // ====== NAME DICTIONARY METHODS ======
    public void addToNameDictionary(String id, String name) {
        repository.addToNameDictionary(id, name);
    }

    public void removeFromNameDictionary(String id) {
        repository.removeFromNameDictionary(id);
    }

    public String getNameById(String id) {
        return repository.getNameById(id);
    }

    public boolean nameExists(String name) {
        return repository.nameExists(name);
    }

    public String generateUniqueId() {
        return repository.generateUniqueId();
    }

    // ====== LOCATION DICTIONARY METHODS ======
    public void addToLocationDictionary(String deviceId, String key, String value) {
        repository.addToLocationDictionary(deviceId, key, value);
    }

    public String getLocationValue(String deviceId, String key) {
        return repository.getLocationValue(deviceId, key);
    }

    public Map<String, String> getDeviceLocation(String deviceId) {
        return repository.getDeviceLocation(deviceId);
    }

    public void removeDeviceLocation(String deviceId) {
        repository.removeDeviceLocation(deviceId);
    }

    // ====== NEW: DEVICE INFO METHODS ======
    public void updateDeviceInfo(String id, double lat, double lon, float accuracy, long timestamp) {
        repository.updateDeviceInfo(id, lat, lon, accuracy, timestamp);
    }

    public DeviceInfo getDeviceInfo(String id) {
        return repository.getDeviceInfo(id);
    }

    public void removeDeviceInfo(String id) {
        repository.removeDeviceInfo(id);
    }

    // ====== CLEAR ALL DATA ======
    public void clearAllData() {
        repository.clearAllData();
    }
}
