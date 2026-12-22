package com.guitatuna.app.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * 端侧零三方依赖 CNN 和弦校验器 (兼容 GCNN1 25类 & GCNN2 26类校准模型)：
 * - GCNN1: tools/train_chord_cnn.py（25类：N + 12 大调 + 12 小调，单通道 2048 FFT）
 * - GCNN2: tools/train_chord_cnn_v2.py（26类：新增 EXT 扩展和弦弃权类 + 真实 N 类、4096 补零子带插值、半帧时序流、温度缩放校准）
 * - 只作候选校验与外放串音兜底，不脱离 DSP 单独瞎报；未加载模型时保持纯 DSP 路径。
 */
public final class OnDeviceChordCnnVerifier {

    public static final int SR = 22050;
    public static final int WIN = 2048;
    public static final int HALF_WIN = 1024;
    public static final int N_FFT_V2 = 4096;
    public static final int MIDI_MIN = 40;
    public static final int NUM_SPEC = 36;
    public static final int NUM_CHROMA = 12;
    public static final int NUM_CLASSES = 25;
    public static final int NUM_CLASSES_V2 = 26;
    private static final int MAGIC_GCNN = 0x4E4E4347; // "GCNN" LE

    public static final String[] CLASS_LABELS = {
        "N",
        "C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B",
        "Cm", "C#m", "Dm", "Ebm", "Em", "Fm", "F#m", "Gm", "Abm", "Am", "Bbm", "Bm"
    };

    public static final String[] CLASS_LABELS_V2 = {
        "N",
        "C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B",
        "Cm", "C#m", "Dm", "Ebm", "Em", "Fm", "F#m", "Gm", "Abm", "Am", "Bbm", "Bm",
        "EXT"
    };

    private static final float[] HANN_WIN = new float[WIN];
    private static final float[] HANN_HALF = new float[HALF_WIN];
    private static final int[] BAND_K0 = new int[NUM_SPEC];
    private static final int[] BAND_K1 = new int[NUM_SPEC];
    private static final double[] MIDI_BINS_V2 = new double[NUM_SPEC];
    private static final int[] BIT_REV = new int[WIN];
    private static final double[][] COS_STAGE = new double[11][WIN / 2];
    private static final double[][] SIN_STAGE = new double[11][WIN / 2];
    private static final int[] BIT_REV_V2 = new int[N_FFT_V2];
    private static final double[][] COS_STAGE_V2 = new double[12][N_FFT_V2 / 2];
    private static final double[][] SIN_STAGE_V2 = new double[12][N_FFT_V2 / 2];

    static {
        for (int i = 0; i < WIN; i++) {
            HANN_WIN[i] = (float) (0.5 * (1.0 - Math.cos((2.0 * Math.PI * i) / (WIN - 1))));
        }
        for (int i = 0; i < HALF_WIN; i++) {
            HANN_HALF[i] = (float) (0.5 * (1.0 - Math.cos((2.0 * Math.PI * i) / (HALF_WIN - 1))));
        }
        double df = SR / (double) WIN;
        double dfV2 = SR / (double) N_FFT_V2;
        for (int idx = 0; idx < NUM_SPEC; idx++) {
            int m = MIDI_MIN + idx;
            double fc = 440.0 * Math.pow(2.0, (m - 69.0) / 12.0);
            MIDI_BINS_V2[idx] = fc / dfV2;
            double flo = fc * Math.pow(2.0, -0.5 / 12.0);
            double fhi = fc * Math.pow(2.0, 0.5 / 12.0);
            int k0 = Math.max(1, (int) Math.ceil(flo / df));
            int k1 = Math.min(WIN / 2, (int) Math.floor(fhi / df));
            if (k1 < k0) {
                int nearest = Math.max(1, Math.min(WIN / 2, (int) Math.round(fc / df)));
                k0 = nearest;
                k1 = nearest;
            }
            BAND_K0[idx] = k0;
            BAND_K1[idx] = k1;
        }
        for (int i = 0; i < WIN; i++) {
            BIT_REV[i] = Integer.reverse(i) >>> (32 - 11);
        }
        for (int stage = 0; stage < 11; stage++) {
            int half = 1 << stage;
            int step = half << 1;
            for (int k = 0; k < half; k++) {
                double ang = -2.0 * Math.PI * k / step;
                COS_STAGE[stage][k] = Math.cos(ang);
                SIN_STAGE[stage][k] = Math.sin(ang);
            }
        }
        for (int i = 0; i < N_FFT_V2; i++) {
            BIT_REV_V2[i] = Integer.reverse(i) >>> (32 - 12);
        }
        for (int stage = 0; stage < 12; stage++) {
            int half = 1 << stage;
            int step = half << 1;
            for (int k = 0; k < half; k++) {
                double ang = -2.0 * Math.PI * k / step;
                COS_STAGE_V2[stage][k] = Math.cos(ang);
                SIN_STAGE_V2[stage][k] = Math.sin(ang);
            }
        }
    }

    private static volatile OnDeviceChordCnnVerifier globalInstance;

    public static void installGlobalModel(InputStream in) throws IOException {
        if (in != null) {
            globalInstance = loadFromStream(in);
        }
    }

    public static void installGlobalInstance(OnDeviceChordCnnVerifier verifier) {
        globalInstance = verifier;
    }

    public static OnDeviceChordCnnVerifier getGlobalInstance() {
        return globalInstance;
    }

    public static final class Prediction {
        public final int topClass;
        public final String topLabel;
        public final double topProb;
        public final double[] probs;
        public final float[] logits;

        public Prediction(int topClass, String topLabel, double topProb, double[] probs, float[] logits) {
            this.topClass = topClass;
            this.topLabel = topLabel;
            this.topProb = topProb;
            this.probs = probs;
            this.logits = logits;
        }
    }

    private final int formatVersion;
    private final int numClasses;
    private final int inChannels;
    private final int c1Out;
    private final int c2Out;
    private final int c3Out;
    private final int fc1Out;
    private final String[] labels;

    private final float[] conv1W;
    private final float[] conv1B;
    private final float[] conv2W;
    private final float[] conv2B;
    private final float[] conv3W;
    private final float[] conv3B;
    private final float[] fc1W;
    private final float[] fc1B;
    private final float[] fc2W;
    private final float[] fc2B;

    private OnDeviceChordCnnVerifier(
        int formatVersion,
        int numClasses,
        int inChannels,
        int c1Out,
        int c2Out,
        int c3Out,
        int fc1Out,
        float[] conv1W, float[] conv1B,
        float[] conv2W, float[] conv2B,
        float[] conv3W, float[] conv3B,
        float[] fc1W, float[] fc1B,
        float[] fc2W, float[] fc2B
    ) {
        this.formatVersion = formatVersion;
        this.numClasses = numClasses;
        this.inChannels = inChannels;
        this.c1Out = c1Out;
        this.c2Out = c2Out;
        this.c3Out = c3Out;
        this.fc1Out = fc1Out;
        this.labels = (numClasses == NUM_CLASSES_V2) ? CLASS_LABELS_V2 : CLASS_LABELS;
        this.conv1W = conv1W;
        this.conv1B = conv1B;
        this.conv2W = conv2W;
        this.conv2B = conv2B;
        this.conv3W = conv3W;
        this.conv3B = conv3B;
        this.fc1W = fc1W;
        this.fc1B = fc1B;
        this.fc2W = fc2W;
        this.fc2B = fc2B;
    }

    public int getFormatVersion() {
        return formatVersion;
    }

    public int getNumClasses() {
        return numClasses;
    }

    public static OnDeviceChordCnnVerifier loadFromStream(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(163840);
        byte[] tmp = new byte[8192];
        int n;
        while ((n = in.read(tmp)) != -1) {
            baos.write(tmp, 0, n);
        }
        return loadFromBytes(baos.toByteArray());
    }

    public static OnDeviceChordCnnVerifier loadFromBytes(byte[] raw) {
        if (raw == null || raw.length < 24) {
            throw new IllegalArgumentException("Invalid GCNN buffer");
        }
        ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int magic = bb.getInt();
        int ver = bb.getInt();
        int numClasses = bb.getInt();
        int numSpec = bb.getInt();
        int numChroma = bb.getInt();
        if (magic != MAGIC_GCNN || numSpec != NUM_SPEC || numChroma != NUM_CHROMA) {
            throw new IllegalArgumentException("Unsupported GCNN header");
        }
        if (ver == 1 && numClasses == NUM_CLASSES) {
            float[] c1w = readTensor(bb, 24 * 1 * 5);
            float[] c1b = readTensor(bb, 24);
            float[] c2w = readTensor(bb, 32 * 24 * 5);
            float[] c2b = readTensor(bb, 32);
            float[] c3w = readTensor(bb, 32 * 32 * 3);
            float[] c3b = readTensor(bb, 32);
            float[] f1w = readTensor(bb, 64 * (32 * 9 + NUM_CHROMA));
            float[] f1b = readTensor(bb, 64);
            float[] f2w = readTensor(bb, NUM_CLASSES * 64);
            float[] f2b = readTensor(bb, NUM_CLASSES);
            return new OnDeviceChordCnnVerifier(1, NUM_CLASSES, 1, 24, 32, 32, 64, c1w, c1b, c2w, c2b, c3w, c3b, f1w, f1b, f2w, f2b);
        } else if (ver == 2 && numClasses == NUM_CLASSES_V2) {
            int inCh = bb.getInt();
            if (inCh != 2) {
                throw new IllegalArgumentException("Unsupported GCNN2 channels: " + inCh);
            }
            float[] c1w = readTensorAny(bb);
            float[] c1b = readTensorAny(bb);
            float[] c2w = readTensorAny(bb);
            float[] c2b = readTensorAny(bb);
            float[] c3w = readTensorAny(bb);
            float[] c3b = readTensorAny(bb);
            float[] f1w = readTensorAny(bb);
            float[] f1b = readTensorAny(bb);
            float[] f2w = readTensorAny(bb);
            float[] f2b = readTensor(bb, numClasses);
            int c1Out = c1b.length;
            int c2Out = c2b.length;
            int c3Out = c3b.length;
            int fc1Out = f1b.length;
            if (c1w.length != c1Out * inCh * 5 || c2w.length != c2Out * c1Out * 5
                || c3w.length != c3Out * c2Out * 3 || f1w.length != fc1Out * (c3Out * 9 + NUM_CHROMA)
                || f2w.length != numClasses * fc1Out) {
                throw new IllegalArgumentException("GCNN2 shape consistency check failed");
            }
            return new OnDeviceChordCnnVerifier(
                2, numClasses, inCh, c1Out, c2Out, c3Out, fc1Out,
                c1w, c1b, c2w, c2b, c3w, c3b, f1w, f1b, f2w, f2b
            );
        }
        throw new IllegalArgumentException("Unsupported GCNN version/classes: v" + ver + " c" + numClasses);
    }

    private static float[] readTensorAny(ByteBuffer bb) {
        if (bb.remaining() < 4) {
            throw new IllegalArgumentException("Truncated GCNN tensor header");
        }
        int len = bb.getInt();
        if (len <= 0 || bb.remaining() < len * 4) {
            throw new IllegalArgumentException("Invalid GCNN tensor length: " + len);
        }
        float[] arr = new float[len];
        for (int i = 0; i < len; i++) {
            arr[i] = bb.getFloat();
        }
        return arr;
    }

    private static float[] readTensor(ByteBuffer bb, int expectedLen) {
        int len = bb.getInt();
        if (len != expectedLen || bb.remaining() < len * 4) {
            throw new IllegalArgumentException("GCNN1 tensor size mismatch: got " + len + ", expected " + expectedLen);
        }
        float[] arr = new float[len];
        for (int i = 0; i < len; i++) {
            arr[i] = bb.getFloat();
        }
        return arr;
    }

    public Prediction predictFromPcm16(short[] pcm16, int length, int sampleRate) {
        float[] normFrame = new float[WIN];
        if (pcm16 != null && length > 0) {
            if (sampleRate == SR) {
                int copyLen = Math.min(WIN, length);
                for (int i = 0; i < copyLen; i++) {
                    normFrame[i] = pcm16[i] / 32768.0f;
                }
            } else {
                double ratio = sampleRate / (double) SR;
                for (int i = 0; i < WIN; i++) {
                    double srcPos = i * ratio;
                    int idx0 = (int) Math.floor(srcPos);
                    if (idx0 >= length) break;
                    int idx1 = Math.min(length - 1, idx0 + 1);
                    double frac = srcPos - idx0;
                    double v = pcm16[idx0] * (1.0 - frac) + pcm16[idx1] * frac;
                    normFrame[i] = (float) (v / 32768.0);
                }
            }
        }
        return predictFromFloatFrame(normFrame);
    }

    public Prediction predictFromFloatSamples(float[] samples, int length, int sampleRate) {
        float[] normFrame = new float[WIN];
        if (samples != null && length > 0) {
            if (sampleRate == SR) {
                int copyLen = Math.min(WIN, length);
                System.arraycopy(samples, 0, normFrame, 0, copyLen);
            } else {
                double ratio = sampleRate / (double) SR;
                for (int i = 0; i < WIN; i++) {
                    double srcPos = i * ratio;
                    int idx0 = (int) Math.floor(srcPos);
                    if (idx0 >= length) break;
                    int idx1 = Math.min(length - 1, idx0 + 1);
                    double frac = srcPos - idx0;
                    normFrame[i] = (float) (samples[idx0] * (1.0 - frac) + samples[idx1] * frac);
                }
            }
        }
        return predictFromFloatFrame(normFrame);
    }

    private Prediction predictFromFloatFrame(float[] frame2048) {
        if (formatVersion == 2) {
            return predictFromFloatFrameV2(frame2048);
        }
        double[] re = new double[WIN];
        double[] im = new double[WIN];
        for (int i = 0; i < WIN; i++) {
            int rev = BIT_REV[i];
            re[rev] = frame2048[i] * HANN_WIN[i];
            im[rev] = 0.0;
        }
        for (int stage = 0; stage < 11; stage++) {
            int half = 1 << stage;
            int step = half << 1;
            double[] cosArr = COS_STAGE[stage];
            double[] sinArr = SIN_STAGE[stage];
            for (int base = 0; base < WIN; base += step) {
                for (int k = 0; k < half; k++) {
                    int idxEven = base + k;
                    int idxOdd = idxEven + half;
                    double c = cosArr[k];
                    double s = sinArr[k];
                    double tRe = c * re[idxOdd] - s * im[idxOdd];
                    double tIm = s * re[idxOdd] + c * im[idxOdd];
                    re[idxOdd] = re[idxEven] - tRe;
                    im[idxOdd] = im[idxEven] - tIm;
                    re[idxEven] += tRe;
                    im[idxEven] += tIm;
                }
            }
        }

        double[] mag = new double[WIN / 2 + 1];
        for (int k = 0; k <= WIN / 2; k++) {
            mag[k] = Math.hypot(re[k], im[k]);
        }

        float[] spec = new float[NUM_SPEC];
        double[] rawLin = new double[NUM_SPEC];
        double specSum = 0.0;
        for (int i = 0; i < NUM_SPEC; i++) {
            int k0 = BAND_K0[i];
            int k1 = BAND_K1[i];
            double sum = 0.0;
            for (int k = k0; k <= k1; k++) {
                sum += mag[k];
            }
            double meanBin = sum / (k1 - k0 + 1);
            rawLin[i] = meanBin;
            float lg = (float) Math.log1p(meanBin * 50.0);
            spec[i] = lg;
            specSum += lg;
        }
        double mean = specSum / NUM_SPEC;
        double varSum = 0.0;
        for (int i = 0; i < NUM_SPEC; i++) {
            double d = spec[i] - mean;
            varSum += d * d;
        }
        double std = Math.max(1e-4, Math.sqrt(varSum / NUM_SPEC));
        float[] specZ = new float[NUM_SPEC];
        for (int i = 0; i < NUM_SPEC; i++) {
            specZ[i] = (float) ((spec[i] - mean) / std);
        }

        float[] chroma = new float[NUM_CHROMA];
        double chSq = 0.0;
        for (int i = 0; i < NUM_SPEC; i++) {
            int midi = MIDI_MIN + i;
            double w = (midi < 52) ? 1.25 : 1.0;
            chroma[midi % 12] += (float) (rawLin[i] * w);
        }
        for (int c = 0; c < NUM_CHROMA; c++) {
            chSq += chroma[c] * chroma[c];
        }
        double chNorm = Math.max(1e-6, Math.sqrt(chSq));
        for (int c = 0; c < NUM_CHROMA; c++) {
            chroma[c] = (float) (chroma[c] / chNorm);
        }

        return predictFromFeatures(specZ, chroma);
    }

    private static double[] fft4096Mag(float[] windowed, int winLen) {
        double[] re = new double[N_FFT_V2];
        double[] im = new double[N_FFT_V2];
        for (int i = 0; i < winLen; i++) {
            re[BIT_REV_V2[i]] = windowed[i];
        }
        for (int stage = 0; stage < 12; stage++) {
            int half = 1 << stage;
            int step = half << 1;
            double[] cosArr = COS_STAGE_V2[stage];
            double[] sinArr = SIN_STAGE_V2[stage];
            for (int base = 0; base < N_FFT_V2; base += step) {
                for (int k = 0; k < half; k++) {
                    int idxEven = base + k;
                    int idxOdd = idxEven + half;
                    double c = cosArr[k];
                    double s = sinArr[k];
                    double tRe = c * re[idxOdd] - s * im[idxOdd];
                    double tIm = s * re[idxOdd] + c * im[idxOdd];
                    re[idxOdd] = re[idxEven] - tRe;
                    im[idxOdd] = im[idxEven] - tIm;
                    re[idxEven] += tRe;
                    im[idxEven] += tIm;
                }
            }
        }
        double[] mag = new double[N_FFT_V2 / 2 + 1];
        for (int k = 0; k <= N_FFT_V2 / 2; k++) {
            mag[k] = Math.hypot(re[k], im[k]);
        }
        return mag;
    }

    private static double[] interpMidiEnergiesV2(double[] mag) {
        double[] raw = new double[NUM_SPEC];
        int maxK = mag.length - 1;
        for (int i = 0; i < NUM_SPEC; i++) {
            double bf = MIDI_BINS_V2[i];
            int k0 = (int) Math.floor(bf);
            int k1 = Math.min(maxK, k0 + 1);
            double frac = bf - k0;
            double val = mag[k0] * (1.0 - frac) + mag[k1] * frac;
            int kl = Math.max(1, (int) Math.rint(bf - 0.5));
            int kr = Math.min(maxK, (int) Math.rint(bf + 0.5));
            raw[i] = 0.70 * val + 0.15 * mag[kl] + 0.15 * mag[kr];
        }
        return raw;
    }

    private Prediction predictFromFloatFrameV2(float[] frame2048) {
        float[] fullWin = new float[WIN];
        for (int i = 0; i < WIN; i++) {
            fullWin[i] = frame2048[i] * HANN_WIN[i];
        }
        double[] rawLin = interpMidiEnergiesV2(fft4096Mag(fullWin, WIN));
        double[] specFull = new double[NUM_SPEC];
        double sum0 = 0.0;
        for (int i = 0; i < NUM_SPEC; i++) {
            double lg = Math.log1p(rawLin[i] * 50.0);
            specFull[i] = lg;
            sum0 += lg;
        }
        double mean0 = sum0 / NUM_SPEC;
        double var0 = 0.0;
        for (int i = 0; i < NUM_SPEC; i++) {
            double d = specFull[i] - mean0;
            var0 += d * d;
        }
        double std0 = Math.max(1e-4, Math.sqrt(var0 / NUM_SPEC));

        float[] leftWin = new float[HALF_WIN];
        float[] rightWin = new float[HALF_WIN];
        for (int i = 0; i < HALF_WIN; i++) {
            leftWin[i] = frame2048[i] * HANN_HALF[i];
            rightWin[i] = frame2048[HALF_WIN + i] * HANN_HALF[i];
        }
        double[] rawL = interpMidiEnergiesV2(fft4096Mag(leftWin, HALF_WIN));
        double[] rawR = interpMidiEnergiesV2(fft4096Mag(rightWin, HALF_WIN));

        float[] spec2ch = new float[2 * NUM_SPEC];
        double fluxScale = Math.max(0.35, std0);
        for (int i = 0; i < NUM_SPEC; i++) {
            spec2ch[i] = (float) ((specFull[i] - mean0) / std0);
            double fl = (Math.log1p(rawR[i] * 50.0) - Math.log1p(rawL[i] * 50.0)) / fluxScale;
            spec2ch[NUM_SPEC + i] = (float) Math.max(-3.0, Math.min(3.0, fl));
        }

        float[] chroma = new float[NUM_CHROMA];
        double chSq = 0.0;
        for (int i = 0; i < NUM_SPEC; i++) {
            int midi = MIDI_MIN + i;
            double w = (midi < 52) ? 1.25 : 1.0;
            chroma[midi % 12] += (float) (rawLin[i] * w);
        }
        for (int c = 0; c < NUM_CHROMA; c++) {
            chSq += chroma[c] * chroma[c];
        }
        double chNorm = Math.max(1e-6, Math.sqrt(chSq));
        for (int c = 0; c < NUM_CHROMA; c++) {
            chroma[c] = (float) (chroma[c] / chNorm);
        }
        return predictFromFeatures(spec2ch, chroma);
    }

    public Prediction predictFromFeatures(float[] specZ, float[] chroma12) {
        float[] h1 = conv1dRelu(specZ, inChannels, NUM_SPEC, conv1W, conv1B, c1Out, 5, 1, 2);
        float[] h2 = conv1dRelu(h1, c1Out, NUM_SPEC, conv2W, conv2B, c2Out, 5, 2, 2);
        float[] h3 = conv1dRelu(h2, c2Out, 18, conv3W, conv3B, c3Out, 3, 2, 1);

        int convFlat = c3Out * 9;
        float[] concat = new float[convFlat + NUM_CHROMA];
        System.arraycopy(h3, 0, concat, 0, convFlat);
        System.arraycopy(chroma12, 0, concat, convFlat, NUM_CHROMA);

        float[] fc1 = linearRelu(concat, fc1W, fc1B, fc1Out, convFlat + NUM_CHROMA);
        float[] logits = linearRaw(fc1, fc2W, fc2B, numClasses, fc1Out);

        double maxLogit = -1e9;
        for (float v : logits) {
            if (v > maxLogit) maxLogit = v;
        }
        double[] probs = new double[numClasses];
        double expSum = 0.0;
        for (int i = 0; i < numClasses; i++) {
            double e = Math.exp(logits[i] - maxLogit);
            probs[i] = e;
            expSum += e;
        }
        int bestIdx = 0;
        double bestProb = -1.0;
        for (int i = 0; i < numClasses; i++) {
            probs[i] /= expSum;
            if (probs[i] > bestProb) {
                bestProb = probs[i];
                bestIdx = i;
            }
        }
        return new Prediction(bestIdx, labels[bestIdx], bestProb, probs, logits);
    }

    private static float[] conv1dRelu(
        float[] in, int inC, int inL,
        float[] w, float[] b,
        int outC, int kSize, int stride, int pad
    ) {
        int outL = (inL + 2 * pad - kSize) / stride + 1;
        float[] out = new float[outC * outL];
        for (int oc = 0; oc < outC; oc++) {
            float bias = b[oc];
            int wBaseOc = oc * inC * kSize;
            int outBaseOc = oc * outL;
            for (int op = 0; op < outL; op++) {
                float acc = bias;
                int inOrigin = op * stride - pad;
                for (int ic = 0; ic < inC; ic++) {
                    int inBaseIc = ic * inL;
                    int wBaseIc = wBaseOc + ic * kSize;
                    for (int k = 0; k < kSize; k++) {
                        int ip = inOrigin + k;
                        if (ip >= 0 && ip < inL) {
                            acc += in[inBaseIc + ip] * w[wBaseIc + k];
                        }
                    }
                }
                out[outBaseOc + op] = acc > 0.0f ? acc : 0.0f;
            }
        }
        return out;
    }

    private static float[] linearRelu(float[] in, float[] w, float[] b, int outDim, int inDim) {
        float[] out = new float[outDim];
        for (int o = 0; o < outDim; o++) {
            float acc = b[o];
            int wBase = o * inDim;
            for (int i = 0; i < inDim; i++) {
                acc += in[i] * w[wBase + i];
            }
            out[o] = acc > 0.0f ? acc : 0.0f;
        }
        return out;
    }

    private static float[] linearRaw(float[] in, float[] w, float[] b, int outDim, int inDim) {
        float[] out = new float[outDim];
        for (int o = 0; o < outDim; o++) {
            float acc = b[o];
            int wBase = o * inDim;
            for (int i = 0; i < inDim; i++) {
                acc += in[i] * w[wBase + i];
            }
            out[o] = acc;
        }
        return out;
    }

    /** 将常见吉他和弦符号映射至 25 类 CNN 输出槽位 (-1 表示无法映射)。 */
    public static int canonicalClassForSymbol(String chordSymbol) {
        if (chordSymbol == null) return -1;
        String base = chordSymbol.split("/")[0].trim();
        if (base.isEmpty()) return -1;
        if (base.equalsIgnoreCase("N") || base.equalsIgnoreCase("X")) return 0;

        int pc;
        switch (base.charAt(0)) {
            case 'C': pc = 0; break;
            case 'D': pc = 2; break;
            case 'E': pc = 4; break;
            case 'F': pc = 5; break;
            case 'G': pc = 7; break;
            case 'A': pc = 9; break;
            case 'B': pc = 11; break;
            default: return -1;
        }
        int suffixStart = 1;
        if (base.length() >= 2) {
            char acc = base.charAt(1);
            if (acc == '#') {
                pc = (pc + 1) % 12;
                suffixStart = 2;
            } else if (acc == 'b') {
                pc = (pc + 11) % 12;
                suffixStart = 2;
            }
        }
        String suffix = base.substring(suffixStart).toLowerCase(java.util.Locale.ROOT);
        boolean isMinor = (suffix.startsWith("m") && !suffix.startsWith("maj")) || suffix.contains("dim");
        return isMinor ? (13 + pc) : (1 + pc);
    }

    /** 仅干净的大/小三和弦处于 25 类 CNN 训练定义域内；七和弦/add9/sus 等由模型弃权交还物理 DSP。 */
    public static boolean isSupportedCanonicalTriad(String chordSymbol) {
        if (chordSymbol == null) return false;
        String base = chordSymbol.split("/")[0].trim();
        if (base.isEmpty()) return false;
        if (base.equalsIgnoreCase("N") || base.equalsIgnoreCase("X")) return true;
        char root = base.charAt(0);
        if (root < 'A' || root > 'G') return false;
        int suffixStart = 1;
        if (base.length() >= 2 && (base.charAt(1) == '#' || base.charAt(1) == 'b')) {
            suffixStart = 2;
        }
        String suffix = base.substring(suffixStart).toLowerCase(java.util.Locale.ROOT);
        return suffix.isEmpty() || suffix.equals("m") || suffix.equals("maj") || suffix.equals("min");
    }
}
