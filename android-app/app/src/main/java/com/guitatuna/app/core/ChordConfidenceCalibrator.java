package com.guitatuna.app.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Zero-dependency monotone piecewise-linear Isotonic (PAVA) probability calibrator
 * for DaishuTuner chord verification confidence scores.
 *
 * Supports:
 * - Loading offline baseline curve from assets/models/chord_calibration_v1.json
 * - Runtime hot-loading field S1/S2/S3 recalibrated curves
 * - Safe identity fallback when no global calibrator is installed (preserves deterministic tests)
 */
public final class ChordConfidenceCalibrator {

    private static final double[] IDENTITY_X = {0.0, 1.0};
    private static final double[] IDENTITY_Y = {0.0, 1.0};

    private static volatile ChordConfidenceCalibrator globalInstance;

    public final String calibratorId;
    public final String dataSource;
    public final boolean requiresFieldRecalibration;
    private final double[] triadX;
    private final double[] triadY;
    private final double[] dspX;
    private final double[] dspY;
    private final double[] candidateFusedX;
    private final double[] candidateFusedY;

    public ChordConfidenceCalibrator(
        String calibratorId,
        String dataSource,
        boolean requiresFieldRecalibration,
        double[] triadX,
        double[] triadY,
        double[] dspX,
        double[] dspY
    ) {
        this(calibratorId, dataSource, requiresFieldRecalibration, triadX, triadY, dspX, dspY, triadX, triadY);
    }

    public ChordConfidenceCalibrator(
        String calibratorId,
        String dataSource,
        boolean requiresFieldRecalibration,
        double[] triadX,
        double[] triadY,
        double[] dspX,
        double[] dspY,
        double[] candidateFusedX,
        double[] candidateFusedY
    ) {
        this.calibratorId = calibratorId != null ? calibratorId : "unknown";
        this.dataSource = dataSource != null ? dataSource : "UNKNOWN";
        this.requiresFieldRecalibration = requiresFieldRecalibration;
        this.triadX = validateMonotoneX(triadX);
        this.triadY = clampNonDecreasingY(triadY, this.triadX.length);
        this.dspX = validateMonotoneX(dspX);
        this.dspY = clampNonDecreasingY(dspY, this.dspX.length);
        this.candidateFusedX = validateMonotoneX(candidateFusedX != null ? candidateFusedX : triadX);
        this.candidateFusedY = clampNonDecreasingY(
            candidateFusedY != null ? candidateFusedY : triadY,
            this.candidateFusedX.length
        );
    }

    public static ChordConfidenceCalibrator identity() {
        return new ChordConfidenceCalibrator(
            "identity",
            "IDENTITY_FALLBACK",
            false,
            IDENTITY_X,
            IDENTITY_Y,
            IDENTITY_X,
            IDENTITY_Y
        );
    }

    public static void installGlobalInstance(ChordConfidenceCalibrator instance) {
        globalInstance = instance;
    }

    public static ChordConfidenceCalibrator getGlobalInstance() {
        return globalInstance;
    }

    public static void installGlobalFromStream(InputStream in) throws IOException {
        if (in != null) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream(2048);
            byte[] buf = new byte[1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                baos.write(buf, 0, n);
            }
            globalInstance = fromJson(baos.toString(StandardCharsets.UTF_8.name()));
        }
    }

    /** Returns calibrated probability when global calibrator is installed, otherwise rawConf unchanged. */
    public static double calibrateGlobal(double rawConf, boolean hasCnnSupport) {
        ChordConfidenceCalibrator inst = globalInstance;
        if (inst == null) {
            return clamp01(rawConf);
        }
        return inst.calibrate(rawConf, hasCnnSupport);
    }

    /** Returns calibrated probability for candidate-restricted posterior fusion scores. */
    public static double calibrateGlobalCandidateConditioned(double rawScore, boolean hasCnnSupport) {
        ChordConfidenceCalibrator inst = globalInstance;
        if (inst == null) {
            return clamp01(rawScore);
        }
        return inst.calibrateCandidateConditioned(rawScore, hasCnnSupport);
    }

    /** Piecewise-linear monotone interpolation in [0.0, 1.0]. */
    public double calibrate(double rawConf, boolean hasCnnSupport) {
        double x = clamp01(rawConf);
        double[] kx = hasCnnSupport ? triadX : dspX;
        double[] ky = hasCnnSupport ? triadY : dspY;
        return interp(x, kx, ky);
    }

    /** Piecewise-linear monotone interpolation using the candidate-restricted fusion curve. */
    public double calibrateCandidateConditioned(double rawScore, boolean hasCnnSupport) {
        double x = clamp01(rawScore);
        double[] kx = hasCnnSupport ? candidateFusedX : dspX;
        double[] ky = hasCnnSupport ? candidateFusedY : dspY;
        return interp(x, kx, ky);
    }

    public double[] getTriadX() {
        return triadX.clone();
    }

    public double[] getTriadY() {
        return triadY.clone();
    }

    public double[] getDspX() {
        return dspX.clone();
    }

    public double[] getDspY() {
        return dspY.clone();
    }

    /** Minimal pure-Java parser (zero org.json dependency so it works on JVM & Android identically). */
    public static ChordConfidenceCalibrator fromJson(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("Calibration JSON is blank");
        }
        String id = extractString(json, "calibrator_id", "custom");
        String src = extractString(json, "data_source", "CUSTOM");
        boolean reqField = extractBoolean(json, "requires_field_recalibration", false);

        String triadBlock = extractObject(json, "triad_with_cnn");
        String dspBlock = extractObject(json, "dsp_only_extended");

        double[] tx = extractDoubleArray(triadBlock, "x_knots");
        double[] ty = extractDoubleArray(triadBlock, "y_knots");
        double[] dx = extractDoubleArray(dspBlock, "x_knots");
        double[] dy = extractDoubleArray(dspBlock, "y_knots");

        double[] cx = tx;
        double[] cy = ty;
        if (json.contains("\"candidate_restricted_fusion\"")) {
            try {
                String candBlock = extractObject(json, "candidate_restricted_fusion");
                cx = extractDoubleArray(candBlock, "x_knots");
                cy = extractDoubleArray(candBlock, "y_knots");
            } catch (IllegalArgumentException ignored) {
                cx = tx;
                cy = ty;
            }
        }

        return new ChordConfidenceCalibrator(id, src, reqField, tx, ty, dx, dy, cx, cy);
    }

    private static double interp(double x, double[] kx, double[] ky) {
        int n = kx.length;
        if (n == 0) return x;
        if (n == 1 || x <= kx[0]) return clamp01(ky[0]);
        if (x >= kx[n - 1]) return clamp01(ky[n - 1]);
        for (int i = 1; i < n; i++) {
            if (x <= kx[i]) {
                double span = kx[i] - kx[i - 1];
                if (span <= 1e-12) return clamp01(ky[i]);
                double t = (x - kx[i - 1]) / span;
                return clamp01(ky[i - 1] + t * (ky[i] - ky[i - 1]));
            }
        }
        return clamp01(ky[n - 1]);
    }

    private static double[] validateMonotoneX(double[] arr) {
        if (arr == null || arr.length < 2) {
            return IDENTITY_X.clone();
        }
        double[] out = new double[arr.length];
        out[0] = clamp01(arr[0]);
        for (int i = 1; i < arr.length; i++) {
            out[i] = Math.max(out[i - 1], clamp01(arr[i]));
        }
        return out;
    }

    private static double[] clampNonDecreasingY(double[] arr, int expectedLen) {
        if (arr == null || arr.length != expectedLen || expectedLen < 2) {
            return IDENTITY_Y.clone();
        }
        double[] out = new double[expectedLen];
        out[0] = clamp01(arr[0]);
        for (int i = 1; i < expectedLen; i++) {
            out[i] = Math.max(out[i - 1], clamp01(arr[i]));
        }
        return out;
    }

    private static double clamp01(double v) {
        if (Double.isNaN(v) || v <= 0.0) return 0.0;
        if (v >= 1.0) return 1.0;
        return v;
    }

    private static String extractString(String json, String key, String fallback) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return m.find() ? m.group(1) : fallback;
    }

    private static boolean extractBoolean(String json, String key, boolean fallback) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*(true|false)").matcher(json);
        return m.find() ? Boolean.parseBoolean(m.group(1)) : fallback;
    }

    private static String extractObject(String json, String key) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\\{([^}]*)\\}").matcher(json);
        if (!m.find()) {
            throw new IllegalArgumentException("Missing object key in calibration JSON: " + key);
        }
        return m.group(1);
    }

    private static double[] extractDoubleArray(String block, String key) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\\[([^\\]]*)\\]").matcher(block);
        if (!m.find()) {
            throw new IllegalArgumentException("Missing array key in calibration JSON: " + key);
        }
        String body = m.group(1).trim();
        if (body.isEmpty()) {
            throw new IllegalArgumentException("Empty array key in calibration JSON: " + key);
        }
        String[] parts = body.split(",");
        List<Double> vals = new ArrayList<>(parts.length);
        for (String p : parts) {
            String t = p.trim();
            if (!t.isEmpty()) {
                vals.add(Double.parseDouble(t));
            }
        }
        double[] out = new double[vals.size()];
        for (int i = 0; i < vals.size(); i++) {
            out[i] = vals.get(i);
        }
        return out;
    }
}
