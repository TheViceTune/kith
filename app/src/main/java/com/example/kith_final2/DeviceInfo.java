package com.example.kith_final2;

public class DeviceInfo {

    private double latitude;
    private double longitude;
    private float accuracy;
    private long timestamp;

    public DeviceInfo() {}

    public DeviceInfo(double latitude, double longitude, float accuracy, long timestamp) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.accuracy = accuracy;
        this.timestamp = timestamp;
    }

    public double getLatitude() { return latitude; }
    public double getLongitude() { return longitude; }
    public float getAccuracy() { return accuracy; }
    public long getTimestamp() { return timestamp; }

    public void setLatitude(double v) { latitude = v; }
    public void setLongitude(double v) { longitude = v; }
    public void setAccuracy(float v) { accuracy = v; }
    public void setTimestamp(long v) { timestamp = v; }
}
