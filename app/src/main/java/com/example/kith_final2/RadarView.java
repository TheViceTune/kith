package com.example.kith_final2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.util.AttributeSet;
import android.view.View;

public class RadarView extends View implements SensorEventListener {

    private Paint circlePaint;
    private Paint linePaint;
    private Paint targetPaint;
    private Paint arrowPaint;
    private Paint textPaint;
    private Paint compassPaint;

    private float targetBearing = 0; // 0-360 degrees
    private float targetDistance = 0; // meters
    private float maxDistance = 100; // Default max distance for radar scale

    // Compass/orientation tracking
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private Sensor magnetometer;
    private float[] lastAccelerometer = new float[3];
    private float[] lastMagnetometer = new float[3];
    private boolean lastAccelerometerSet = false;
    private boolean lastMagnetometerSet = false;
    private float[] rotationMatrix = new float[9];
    private float[] orientation = new float[3];
    private float currentAzimuth = 0f; // Current phone heading in degrees
    private float currentAzimuthSmoothed = 0f; // Smoothed for display

    public RadarView(Context context) {
        super(context);
        init(context);
    }

    public RadarView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(Context context) {
        circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        circlePaint.setColor(0xFF00AA00);
        circlePaint.setStyle(Paint.Style.STROKE);
        circlePaint.setStrokeWidth(2);

        linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        linePaint.setColor(0xFF00AA00);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(1);
        linePaint.setAlpha(128);

        targetPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        targetPaint.setColor(0xFFFF0000);
        targetPaint.setStyle(Paint.Style.FILL);

        arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        arrowPaint.setColor(0xFF0088FF);
        arrowPaint.setStyle(Paint.Style.FILL);

        textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(0xFF00AA00);
        textPaint.setTextSize(24);
        textPaint.setTextAlign(Paint.Align.CENTER);

        compassPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        compassPaint.setColor(0xFFFFFFFF);
        compassPaint.setStyle(Paint.Style.FILL_AND_STROKE);
        compassPaint.setStrokeWidth(3);

        // Initialize compass sensors
        sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
        }
    }

    public void setTarget(float bearing, float distance) {
        this.targetBearing = bearing;
        this.targetDistance = distance;

        // Auto-scale radar to fit target
        if (distance > 0) {
            maxDistance = Math.max(distance * 1.5f, 50);
        }

        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startCompass();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopCompass();
    }

    public void startCompass() {
        if (sensorManager != null) {
            if (accelerometer != null) {
                sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
            }
            if (magnetometer != null) {
                sensorManager.registerListener(this, magnetometer, SensorManager.SENSOR_DELAY_UI);
            }
        }
    }

    public void stopCompass() {
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            System.arraycopy(event.values, 0, lastAccelerometer, 0, event.values.length);
            lastAccelerometerSet = true;
        } else if (event.sensor.getType() == Sensor.TYPE_MAGNETIC_FIELD) {
            System.arraycopy(event.values, 0, lastMagnetometer, 0, event.values.length);
            lastMagnetometerSet = true;
        }

        if (lastAccelerometerSet && lastMagnetometerSet) {
            boolean success = SensorManager.getRotationMatrix(rotationMatrix, null, lastAccelerometer, lastMagnetometer);
            if (success) {
                SensorManager.getOrientation(rotationMatrix, orientation);
                currentAzimuth = (float) Math.toDegrees(orientation[0]);
                currentAzimuth = (currentAzimuth + 360) % 360; // Normalize to 0-360

                // Smooth the azimuth to reduce jitter
                float diff = currentAzimuth - currentAzimuthSmoothed;
                if (diff > 180) diff -= 360;
                if (diff < -180) diff += 360;
                currentAzimuthSmoothed += diff * 0.1f; // Smoothing factor
                currentAzimuthSmoothed = (currentAzimuthSmoothed + 360) % 360;

                invalidate(); // Redraw with new orientation
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // Not needed for this implementation
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        int width = getWidth();
        int height = getHeight();
        int centerX = width / 2;
        int centerY = height / 2;
        int radius = Math.min(width, height) / 2 - 40;

        // Draw background
        canvas.drawColor(0xFF001100);

        // Save canvas state
        canvas.save();

        // Rotate canvas based on phone's heading (so North is always up relative to real world)
        canvas.rotate(-currentAzimuthSmoothed, centerX, centerY);

        // Draw concentric circles
        circlePaint.setAlpha(255);
        for (int i = 1; i <= 4; i++) {
            int r = radius * i / 4;
            canvas.drawCircle(centerX, centerY, r, circlePaint);
        }

        // Draw crosshairs
        canvas.drawLine(centerX, centerY - radius, centerX, centerY + radius, linePaint);
        canvas.drawLine(centerX - radius, centerY, centerX + radius, centerY, linePaint);

        // Draw diagonal lines
        double angle45 = Math.PI / 4;
        for (int i = 0; i < 4; i++) {
            double angle = angle45 + (i * Math.PI / 2);
            float x = (float) (centerX + radius * Math.cos(angle));
            float y = (float) (centerY + radius * Math.sin(angle));
            canvas.drawLine(centerX, centerY, x, y, linePaint);
        }

        // Draw cardinal directions (these rotate with the canvas)
        textPaint.setTextSize(32);
        textPaint.setColor(Color.WHITE);
        canvas.drawText("N", centerX, centerY - radius - 10, textPaint);
        canvas.drawText("S", centerX, centerY + radius + 30, textPaint);
        canvas.drawText("E", centerX + radius + 20, centerY + 10, textPaint);
        canvas.drawText("W", centerX - radius - 20, centerY + 10, textPaint);

        // Draw center point (you are here) with compass indicator
        Paint centerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        centerPaint.setColor(0xFF0088FF);
        centerPaint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(centerX, centerY, 8, centerPaint);

        // Draw direction indicator (small arrow pointing forward)
        Path directionArrow = new Path();
        directionArrow.moveTo(centerX, centerY - 20);
        directionArrow.lineTo(centerX - 8, centerY - 8);
        directionArrow.lineTo(centerX + 8, centerY - 8);
        directionArrow.close();
        compassPaint.setColor(0xFF00FFFF);
        canvas.drawPath(directionArrow, compassPaint);

        // Draw target if available
        if (targetDistance > 0) {
            // Calculate target position on radar
            float scale = Math.min(1.0f, targetDistance / maxDistance);
            float targetRadius = radius * scale;

            // Convert bearing to radians (0° = North, clockwise)
            double bearingRad = Math.toRadians(targetBearing);

            // Calculate target position (North is up, so subtract PI/2)
            float targetX = centerX + (float) (targetRadius * Math.sin(bearingRad));
            float targetY = centerY - (float) (targetRadius * Math.cos(bearingRad));

            // Draw target dot with pulsing effect
            long time = System.currentTimeMillis();
            float pulseScale = 1.0f + 0.3f * (float) Math.sin(time / 200.0);

            canvas.drawCircle(targetX, targetY, 12 * pulseScale, targetPaint);

            // Draw target ring
            Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            ringPaint.setColor(0xFFFF0000);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(3);
            canvas.drawCircle(targetX, targetY, 18, ringPaint);

            // Draw line to target
            Paint lineToPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            lineToPaint.setColor(0xFFFF0000);
            lineToPaint.setStyle(Paint.Style.STROKE);
            lineToPaint.setStrokeWidth(2);
            lineToPaint.setAlpha(128);
            canvas.drawLine(centerX, centerY, targetX, targetY, lineToPaint);

            // Draw directional arrow
            drawArrow(canvas, centerX, centerY, targetX, targetY);

            // Draw distance rings labels
            textPaint.setTextSize(20);
            textPaint.setColor(0xFF00AA00);
            for (int i = 1; i <= 4; i++) {
                float dist = (maxDistance * i) / 4;
                String label = String.format("%.0fm", dist);
                canvas.drawText(label, centerX + 5, centerY - (radius * i / 4) + 5, textPaint);
            }
        }

        // Restore canvas
        canvas.restore();

        // Draw fixed elements (not rotated)
        if (targetDistance > 0) {
            // Calculate relative bearing (target bearing - current heading)
            float relativeBearing = (targetBearing - currentAzimuthSmoothed + 360) % 360;

            // Draw heading info at top (fixed position)
            textPaint.setTextSize(24);
            textPaint.setColor(Color.WHITE);
            String headingText = String.format("Heading: %.0f°  Target: %.0f°  Relative: %.0f°",
                    currentAzimuthSmoothed, targetBearing, relativeBearing);
            canvas.drawText(headingText, centerX, 40, textPaint);

            // Draw distance at bottom
            String distText = String.format("Distance: %.1fm", targetDistance);
            canvas.drawText(distText, centerX, height - 20, textPaint);

            // Draw directional guidance
            String guidance;
            if (relativeBearing < 10 || relativeBearing > 350) {
                guidance = "STRAIGHT AHEAD ↑";
                textPaint.setColor(0xFF00FF00);
            } else if (relativeBearing > 10 && relativeBearing < 80) {
                guidance = "TURN RIGHT ↗";
                textPaint.setColor(0xFFFFFF00);
            } else if (relativeBearing >= 80 && relativeBearing < 100) {
                guidance = "TURN RIGHT →";
                textPaint.setColor(0xFFFF8800);
            } else if (relativeBearing >= 100 && relativeBearing < 170) {
                guidance = "SHARP RIGHT ↘";
                textPaint.setColor(0xFFFF0000);
            } else if (relativeBearing >= 170 && relativeBearing <= 190) {
                guidance = "TURN AROUND ↓";
                textPaint.setColor(0xFFFF0000);
            } else if (relativeBearing > 190 && relativeBearing < 260) {
                guidance = "SHARP LEFT ↙";
                textPaint.setColor(0xFFFF0000);
            } else if (relativeBearing >= 260 && relativeBearing < 280) {
                guidance = "TURN LEFT ←";
                textPaint.setColor(0xFFFF8800);
            } else {
                guidance = "TURN LEFT ↖";
                textPaint.setColor(0xFFFFFF00);
            }

            textPaint.setTextSize(32);
            canvas.drawText(guidance, centerX, height - 60, textPaint);
        } else {
            // No target
            textPaint.setTextSize(24);
            textPaint.setColor(0xFF888888);
            canvas.drawText("No Target", centerX, centerY + 40, textPaint);
        }

        // Draw scanning effect (rotating line) - fixed position
        long time = System.currentTimeMillis();
        double scanAngle = (time % 2000) / 2000.0 * 2 * Math.PI;
        Paint scanPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        scanPaint.setColor(0xFF00FF00);
        scanPaint.setStyle(Paint.Style.STROKE);
        scanPaint.setStrokeWidth(2);
        scanPaint.setAlpha(128);

        float scanX = centerX + (float) (radius * Math.sin(scanAngle));
        float scanY = centerY - (float) (radius * Math.cos(scanAngle));
        canvas.drawLine(centerX, centerY, scanX, scanY, scanPaint);

        // Animate
        postInvalidateDelayed(50);
    }

    private void drawArrow(Canvas canvas, float startX, float startY, float endX, float endY) {
        float dx = endX - startX;
        float dy = endY - startY;
        double angle = Math.atan2(dy, dx);

        float arrowSize = 20;

        // Arrow head
        Path path = new Path();
        path.moveTo(endX, endY);
        path.lineTo(
                endX - arrowSize * (float) Math.cos(angle - Math.PI / 6),
                endY - arrowSize * (float) Math.sin(angle - Math.PI / 6)
        );
        path.lineTo(
                endX - arrowSize * (float) Math.cos(angle + Math.PI / 6),
                endY - arrowSize * (float) Math.sin(angle + Math.PI / 6)
        );
        path.close();

        arrowPaint.setColor(0xFFFF0000);
        canvas.drawPath(path, arrowPaint);
    }
}