package com.guitatuna.app.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * 端侧零三方依赖 CNN 和弦校验器 (GCNN1)：
 * - 对应 tools/train_chord_cnn.py 在 GuitarSet (player_group_split_v1) 上训练的 1D-CNN。
 * - 只作候选校验与外放串音兜底，不脱离 DSP 单独瞎报；未加载模型时保持纯 DSP 路径。
 */
public final class OnDeviceChordCnnVerifier {

    public static final int SR = 22050;
    public static final int WIN = 2048;
    public static final int MIDI_MIN = 40;
    public static final int NUM_SPEC = 36;
    public static final int NUM_CHROMA = 12;
    public static final int NUM_CLASSES = 25;
    private static final int MAGIC_GCNN = 0x4E4E4347; // "GCNN" LE

    public static final String[] CLASS_LABELS = {
        "N",
        "C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B",
        "Cm", "C#m", "Dm", "Ebm", "Em", "Fm", "F#m", "Gm", "Abm", "Am", "Bbm", "Bm"
    };

    private static final float[] HANN_WIN = new float[WIN];
    private static final int[] BAND_K0 = new int[NUM_SPEC];
    private static final int[] BAND_K1 = new int[NUM_SPEC];
    private static final int[] BIT_REV = new int[WIN];
    private static final double[][] COS_STAGE = new double[11][WIN / 2];
    private static final double[][] SIN_STAGE = new double[11][WIN / 2];

    static {
        for (int i = 0; i < WIN; i++) {
            HANN_WIN[i] = (float) (0.5 * (1.0 - Math.cos((2.0 * Math.PI * i) / (WIN - 1))));
        }
        double df = SR / (double) WIN;
        for (int idx = 0; idx < NUM_SPEC; idx++) {
            int m = MIDI_MIN + idx;
            double fc = 440.0 * Math.pow(2.0, (m - 69.0) / 12.0);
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
        float[] conv1W, float[] conv1B,
        float[] conv2W, float[] conv2B,
        float[] conv3W, float[] conv3B,
        float[] fc1W, float[] fc1B,
        float[] fc2W, float[] fc2B
    ) {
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

    public static OnDeviceChordCnnVerifier loadFromStream(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(131072);
        byte[] tmp = new byte[8192];
        int n;
        while ((n = in.read(tmp)) != -1) {
            baos.write(tmp, 0, n);
        }
        return loadFromBytes(baos.toByteArray());
    }

    public static OnDeviceChordCnnVerifier loadFromBytes(byte[] raw) {
        if (raw == null || raw.length < 24) {
            throw new IllegalArgumentException("Invalid GCNN1 buffer");
        }
        ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int magic = bb.getInt();
        int ver = bb.getInt();
        int numClasses = bb.getInt();
        int numSpec = bb.getInt();
        int numChroma = bb.getInt();
        if (magic != MAGIC_GCNN || ver != 1 || numClasses != NUM_CLASSES || numSpec != NUM_SPEC || numChroma != NUM_CHROMA) {
            throw new IllegalArgumentException("Unsupported GCNN1 header");
        }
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
        return new OnDeviceChordCnnVerifier(c1w, c1b, c2w, c2b, c3w, c3b, f1w, f1b, f2w, f2b);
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

    public Prediction predictFromFeatures(float[] specZ, float[] chroma12) {
        // conv1: [1, 36] -> [24, 36] (k=5, stride=1, pad=2)
        float[] h1 = conv1dRelu(specZ, 1, 36, conv1W, conv1B, 24, 5, 1, 2);
        // conv2: [24, 36] -> [32, 18] (k=5, stride=2, pad=2)
        float[] h2 = conv1dRelu(h1, 24, 36, conv2W, conv2B, 32, 5, 2, 2);
        // conv3: [32, 18] -> [32, 9] (k=3, stride=2, pad=1)
        float[] h3 = conv1dRelu(h2, 32, 18, conv3W, conv3B, 32, 3, 2, 1);

        float[] concat = new float[32 * 9 + NUM_CHROMA];
        System.arraycopy(h3, 0, concat, 0, 32 * 9);
        System.arraycopy(chroma12, 0, concat, 32 * 9, NUM_CHROMA);

        float[] fc1 = linearRelu(concat, fc1W, fc1B, 64, 32 * 9 + NUM_CHROMA);
        float[] logits = linearRaw(fc1, fc2W, fc2B, NUM_CLASSES, 64);

        double maxLogit = -1e9;
        for (float v : logits) {
            if (v > maxLogit) maxLogit = v;
        }
        double[] probs = new double[NUM_CLASSES];
        double expSum = 0.0;
        for (int i = 0; i < NUM_CLASSES; i++) {
            double e = Math.exp(logits[i] - maxLogit);
            probs[i] = e;
            expSum += e;
        }
        int bestIdx = 0;
        double bestProb = -1.0;
        for (int i = 0; i < NUM_CLASSES; i++) {
            probs[i] /= expSum;
            if (probs[i] > bestProb) {
                bestProb = probs[i];
                bestIdx = i;
            }
        }
        return new Prediction(bestIdx, CLASS_LABELS[bestIdx], bestProb, probs, logits);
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
        String suffix = base.substring(suffixStart).toLowerCase();
        boolean isMinor = (suffix.startsWith("m") && !suffix.startsWith("maj")) || suffix.contains("dim");
        return isMinor ? (13 + pc) : (1 + pc);
    }
}
