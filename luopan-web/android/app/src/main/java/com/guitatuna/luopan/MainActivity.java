package com.guitatuna.luopan;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.Surface;
import android.view.View;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.BridgeActivity;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public class MainActivity extends BridgeActivity implements SensorEventListener {

    private static final int REQ_LOCATION = 4102;
    private static final long EMIT_INTERVAL_MS = 50L;

    private SensorManager sensorManager;
    private Sensor rotationSensor;
    private Sensor accelSensor;
    private Sensor magneticSensor;

    private boolean compassRequested = false;
    private long lastEmitMs = 0L;

    private final float[] gravity = new float[3];
    private final float[] geomagnetic = new float[3];
    private boolean hasGravity = false;
    private boolean hasGeomagnetic = false;
    private float latestFieldUt = 48.0f;
    private int latestAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            magneticSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
        }

        if (getBridge() != null && getBridge().getWebView() != null) {
            getBridge().getWebView().addJavascriptInterface(new LuopanNativeBridge(), "LuopanNative");
        }
        applySystemBarTheme(false);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (compassRequested) {
            registerSensors();
        }
    }

    @Override
    public void onPause() {
        unregisterSensors();
        super.onPause();
    }

    private boolean hasCompassHardware() {
        return sensorManager != null && magneticSensor != null && (rotationSensor != null || accelSensor != null);
    }

    private void registerSensors() {
        if (sensorManager == null) return;
        if (rotationSensor != null) {
            sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_UI);
        } else {
            if (accelSensor != null) {
                sensorManager.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_UI);
            }
        }
        if (magneticSensor != null) {
            sensorManager.registerListener(this, magneticSensor, SensorManager.SENSOR_DELAY_UI);
        }
    }

    private void unregisterSensors() {
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        if (sensor != null && sensor.getType() == Sensor.TYPE_MAGNETIC_FIELD) {
            latestAccuracy = accuracy;
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!compassRequested || event == null) return;

        if (event.sensor.getType() == Sensor.TYPE_MAGNETIC_FIELD) {
            System.arraycopy(event.values, 0, geomagnetic, 0, Math.min(3, event.values.length));
            hasGeomagnetic = true;
            latestFieldUt = (float) Math.sqrt(
                geomagnetic[0] * geomagnetic[0]
                    + geomagnetic[1] * geomagnetic[1]
                    + geomagnetic[2] * geomagnetic[2]
            );
            latestAccuracy = event.accuracy;
            if (rotationSensor != null) return;
        } else if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            System.arraycopy(event.values, 0, gravity, 0, Math.min(3, event.values.length));
            hasGravity = true;
            if (rotationSensor != null) return;
        }

        float[] rotMat = new float[9];
        boolean matrixOk = false;
        String source = "rotvec";

        if (event.sensor.getType() == Sensor.TYPE_ROTATION_VECTOR) {
            SensorManager.getRotationMatrixFromVector(rotMat, event.values);
            matrixOk = true;
        } else if (rotationSensor == null && hasGravity && hasGeomagnetic) {
            matrixOk = SensorManager.getRotationMatrix(rotMat, null, gravity, geomagnetic);
            source = "accel+mag";
        }

        if (!matrixOk) return;

        long now = System.currentTimeMillis();
        if (now - lastEmitMs < EMIT_INTERVAL_MS) return;
        lastEmitMs = now;

        float[] remapped = new float[9];
        int rotation = Surface.ROTATION_0;
        if (getWindowManager() != null && getWindowManager().getDefaultDisplay() != null) {
            rotation = getWindowManager().getDefaultDisplay().getRotation();
        }
        int axisX = SensorManager.AXIS_X;
        int axisY = SensorManager.AXIS_Y;
        if (rotation == Surface.ROTATION_90) {
            axisX = SensorManager.AXIS_Y;
            axisY = SensorManager.AXIS_MINUS_X;
        } else if (rotation == Surface.ROTATION_180) {
            axisX = SensorManager.AXIS_MINUS_X;
            axisY = SensorManager.AXIS_MINUS_Y;
        } else if (rotation == Surface.ROTATION_270) {
            axisX = SensorManager.AXIS_MINUS_Y;
            axisY = SensorManager.AXIS_X;
        }
        SensorManager.remapCoordinateSystem(rotMat, axisX, axisY, remapped);

        float[] orientation = new float[3];
        SensorManager.getOrientation(remapped, orientation);

        double heading = (Math.toDegrees(orientation[0]) + 360.0) % 360.0;
        double pitch = Math.toDegrees(orientation[1]);
        double roll = Math.toDegrees(orientation[2]);

        final String payload = String.format(
            Locale.US,
            "{\"heading\":%.2f,\"pitch\":%.1f,\"roll\":%.1f,\"fieldUt\":%.1f,\"accuracy\":%d,\"source\":\"%s\"}",
            heading,
            pitch,
            roll,
            latestFieldUt,
            latestAccuracy,
            source
        );
        emitToWeb("window.__onNativeCompass && window.__onNativeCompass(" + payload + ")");
    }

    private void emitToWeb(final String js) {
        runOnUiThread(() -> {
            if (getBridge() == null) return;
            WebView wv = getBridge().getWebView();
            if (wv != null) {
                wv.evaluateJavascript(js, null);
            }
        });
    }

    private void applySystemBarTheme(final boolean isDark) {
        runOnUiThread(() -> {
            Window window = getWindow();
            if (window == null) return;
            int bgColor = Color.parseColor(isDark ? "#0D1016" : "#F6F2E9");
            window.setStatusBarColor(bgColor);
            window.setNavigationBarColor(bgColor);
            View decor = window.getDecorView();
            WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, decor);
            if (controller != null) {
                controller.setAppearanceLightStatusBars(!isDark);
                controller.setAppearanceLightNavigationBars(!isDark);
            }
        });
    }

    private void fetchCoarseLocation() {
        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) {
            notifyLocationError("设备定位服务不可用，请手动选择城市。");
            return;
        }
        try {
            boolean granted =
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED;
            if (!granted) {
                notifyLocationError("未授予位置权限，请手动选择城市。");
                return;
            }

            Location best = null;
            for (String provider : new String[] {
                LocationManager.NETWORK_PROVIDER,
                LocationManager.GPS_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            }) {
                try {
                    Location loc = lm.getLastKnownLocation(provider);
                    if (loc != null && (best == null || loc.getTime() > best.getTime())) {
                        best = loc;
                    }
                } catch (SecurityException ignored) {
                    // ignore
                }
            }

            if (best != null && (System.currentTimeMillis() - best.getTime()) < 30 * 60 * 1000L) {
                notifyLocationSuccess(best.getLatitude(), best.getLongitude());
                return;
            }

            String targetProvider = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
                ? LocationManager.NETWORK_PROVIDER
                : (lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ? LocationManager.GPS_PROVIDER : null);

            if (targetProvider == null) {
                if (best != null) {
                    notifyLocationSuccess(best.getLatitude(), best.getLongitude());
                } else {
                    notifyLocationError("系统定位开关未打开，请手动选择城市。");
                }
                return;
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                lm.getCurrentLocation(
                    targetProvider,
                    null,
                    getMainExecutor(),
                    loc -> {
                        if (loc != null) {
                            notifyLocationSuccess(loc.getLatitude(), loc.getLongitude());
                        } else {
                            notifyLocationError("暂未获取到定位信号，请手动选择城市。");
                        }
                    }
                );
            } else {
                lm.requestSingleUpdate(
                    targetProvider,
                    new LocationListener() {
                        @Override
                        public void onLocationChanged(@NonNull Location loc) {
                            notifyLocationSuccess(loc.getLatitude(), loc.getLongitude());
                        }
                    },
                    Looper.getMainLooper()
                );
            }
        } catch (Exception e) {
            notifyLocationError("获取位置失败，请手动选择城市。");
        }
    }

    private void notifyLocationSuccess(double lat, double lon) {
        String js = String.format(
            Locale.US,
            "window.__onNativeLocation && window.__onNativeLocation({ok:true,lat:%.6f,lon:%.6f})",
            lat,
            lon
        );
        emitToWeb(js);
    }

    private void notifyLocationError(String reason) {
        String escaped = reason.replace("'", "\\'");
        String js = "window.__onNativeLocation && window.__onNativeLocation({ok:false,reason:'" + escaped + "'})";
        emitToWeb(js);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_LOCATION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                fetchCoarseLocation();
            } else {
                notifyLocationError("未授予位置权限，请直接选择城市或输入经纬度。");
            }
        }
    }

    private final class LuopanNativeBridge {

        @JavascriptInterface
        public boolean hasCompassSensor() {
            return hasCompassHardware();
        }

        @JavascriptInterface
        public boolean startCompass() {
            if (!hasCompassHardware()) {
                return false;
            }
            compassRequested = true;
            runOnUiThread(MainActivity.this::registerSensors);
            return true;
        }

        @JavascriptInterface
        public void stopCompass() {
            compassRequested = false;
            runOnUiThread(MainActivity.this::unregisterSensors);
        }

        @JavascriptInterface
        public void requestLocation() {
            runOnUiThread(() -> {
                boolean granted =
                    ContextCompat.checkSelfPermission(MainActivity.this, Manifest.permission.ACCESS_COARSE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED;
                if (granted) {
                    fetchCoarseLocation();
                } else {
                    ActivityCompat.requestPermissions(
                        MainActivity.this,
                        new String[] { Manifest.permission.ACCESS_COARSE_LOCATION },
                        REQ_LOCATION
                    );
                }
            });
        }

        @JavascriptInterface
        public boolean exportJson(String filename, String content) {
            try {
                String safeName = (filename == null || filename.isEmpty())
                    ? "luopan-export.json"
                    : filename.replaceAll("[^a-zA-Z0-9._-]", "_");
                File dir = new File(getCacheDir(), "exports");
                if (!dir.exists() && !dir.mkdirs()) {
                    return false;
                }
                File outFile = new File(dir, safeName);
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    fos.write(content.getBytes(StandardCharsets.UTF_8));
                }
                Uri uri = FileProvider.getUriForFile(
                    MainActivity.this,
                    getPackageName() + ".fileprovider",
                    outFile
                );
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("application/json");
                send.putExtra(Intent.EXTRA_STREAM, uri);
                send.putExtra(Intent.EXTRA_SUBJECT, safeName);
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(send, "保存或分享结构化 JSON"));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public boolean copyText(String text) {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm == null) return false;
                cm.setPrimaryClip(ClipData.newPlainText("luopan", text));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public void setSystemBarTheme(boolean isDark) {
            applySystemBarTheme(isDark);
        }
    }
}
