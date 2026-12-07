package com.guitatuna.app.core;

/**
 * Wave 4 · 外放参考回声对齐与时域/谱减抗串音引擎：
 * - 从 OboeAudioDriver 读取最新播放参考单声道缓冲；
 * - 线性重采样至麦克风采样率，并在 expectedLatencyMs ±35ms 窗口内通过粗搜/精搜归一化互相关寻找声学传播延迟；
 * - 估算最小二乘耦合增益 alpha 并扣除外放直达回声，输出残差、残差比与纯回声抑制门控标志。
 */
public final class SpeakerReferenceCanceller {

    private SpeakerReferenceCanceller() {}

    public static final class CancelResult {
        public final float[] residual;
        public final float[] alignedRef;
        public final int length;
        public final int bestLagSamples;
        public final double correlation;
        public final double alpha;
        public final double micRms;
        public final double refRms;
        public final double residualRms;
        public final double suppressionDb;
        public final boolean echoDominated;

        public CancelResult(
            float[] residual,
            float[] alignedRef,
            int length,
            int bestLagSamples,
            double correlation,
            double alpha,
            double micRms,
            double refRms,
            double residualRms,
            double suppressionDb,
            boolean echoDominated
        ) {
            this.residual = residual;
            this.alignedRef = alignedRef;
            this.length = length;
            this.bestLagSamples = bestLagSamples;
            this.correlation = correlation;
            this.alpha = alpha;
            this.micRms = micRms;
            this.refRms = refRms;
            this.residualRms = residualRms;
            this.suppressionDb = suppressionDb;
            this.echoDominated = echoDominated;
        }
    }

    private static float[] resampleLinear(float[] src, int srcLen, int srcSr, int dstSr) {
        if (src == null || srcLen <= 1 || srcSr <= 0 || dstSr <= 0) return new float[0];
        if (srcSr == dstSr) {
            float[] out = new float[srcLen];
            System.arraycopy(src, 0, out, 0, srcLen);
            return out;
        }
        int dstLen = Math.max(2, (int) Math.floor((srcLen - 1) * ((double) dstSr / srcSr)) + 1);
        float[] out = new float[dstLen];
        double step = (double) srcSr / dstSr;
        // Anchor the right edge (latest sample) to "now" so acoustic latency offsets stay drift-free
        for (int i = 0; i < dstLen; i++) {
            double pos = (srcLen - 1) - (dstLen - 1 - i) * step;
            if (pos <= 0.0) {
                out[i] = src[0];
            } else if (pos >= srcLen - 1) {
                out[i] = src[srcLen - 1];
            } else {
                int idx = (int) pos;
                double frac = pos - idx;
                out[i] = (float) (src[idx] + frac * (src[idx + 1] - src[idx]));
            }
        }
        return out;
    }

    public static CancelResult cancel(
        short[] micPcm16,
        int micLen,
        int micSr,
        float[] refMono,
        int refLen,
        int refSr,
        int expectedLatencyMs
    ) {
        int n = Math.min(2048, micLen);
        float[] mic = new float[n];
        double micSq = 0.0;
        for (int i = 0; i < n; i++) {
            float v = micPcm16[i] / 32768.0f;
            mic[i] = v;
            micSq += v * v;
        }
        double micRms = n > 0 ? Math.sqrt(micSq / n) : 0.0;
        float[] zeroRef = new float[n];

        if (n < 512 || refMono == null || refLen < 256 || micSr <= 0 || refSr <= 0) {
            return new CancelResult(mic, zeroRef, n, 0, 0.0, 0.0, micRms, 0.0, micRms, 0.0, false);
        }

        float[] resampledRef = resampleLinear(refMono, refLen, refSr, micSr);
        if (resampledRef.length < n + 32) {
            return new CancelResult(mic, zeroRef, n, 0, 0.0, 0.0, micRms, 0.0, micRms, 0.0, false);
        }

        // refMono ends at "now"; acoustic round-trip delay shifts mic echo backward in reference time.
        // lag = number of samples back from end of resampledRef for the end of mic frame.
        int maxLag = Math.max(0, resampledRef.length - n);
        int centerLag = Math.max(0, Math.min(maxLag, (int) Math.round(expectedLatencyMs * (micSr / 1000.0))));
        int searchHalf = (int) Math.round(0.035 * micSr);
        int lagLo = Math.max(0, centerLag - searchHalf);
        int lagHi = Math.min(maxLag, centerLag + searchHalf);

        int coarseBestLag = centerLag;
        double coarseBestCorr = -1.0;

        // Coarse search step=2
        for (int lag = lagLo; lag <= lagHi; lag += 2) {
            int refStart = resampledRef.length - n - lag;
            double dot = 0.0;
            double rSq = 0.0;
            for (int i = 0; i < n; i += 2) {
                double m = mic[i];
                double r = resampledRef[refStart + i];
                dot += m * r;
                rSq += r * r;
            }
            if (rSq > 1e-7 && micSq > 1e-7) {
                double corr = dot / Math.sqrt((micSq * 0.5) * rSq + 1e-12);
                if (corr > coarseBestCorr) {
                    coarseBestCorr = corr;
                    coarseBestLag = lag;
                }
            }
        }

        // Fine search +-3 samples around coarseBestLag so neighbor correlations exist for parabolic sub-sample fit
        int fineLo = Math.max(lagLo, coarseBestLag - 3);
        int fineHi = Math.min(lagHi, coarseBestLag + 3);
        int fineLen = fineHi - fineLo + 1;
        double[] fineCorrs = new double[Math.max(1, fineLen)];
        int bestLag = coarseBestLag;
        double bestCorr = -1.0;
        double bestDot = 0.0;
        double bestRSq = 0.0;

        for (int lag = fineLo; lag <= fineHi; lag++) {
            int refStart = resampledRef.length - n - lag;
            double dot = 0.0;
            double rSq = 0.0;
            for (int i = 0; i < n; i++) {
                double m = mic[i];
                double r = resampledRef[refStart + i];
                dot += m * r;
                rSq += r * r;
            }
            if (rSq > 1e-7 && micSq > 1e-7) {
                double corr = dot / Math.sqrt(micSq * rSq + 1e-12);
                fineCorrs[lag - fineLo] = corr;
                if (corr > bestCorr) {
                    bestCorr = corr;
                    bestLag = lag;
                    bestDot = dot;
                    bestRSq = rSq;
                }
            }
        }

        double refRms = Math.sqrt(bestRSq / n);
        if (bestCorr < 0.15 || bestRSq < 1e-7) {
            return new CancelResult(mic, zeroRef, n, bestLag, Math.max(0.0, bestCorr), 0.0, micRms, refRms, micRms, 0.0, false);
        }

        // Sub-sample parabolic lag interpolation & fractional-lag linear extraction
        int bestIdx = bestLag - fineLo;
        double corrMinus1 = bestIdx > 0 ? fineCorrs[bestIdx - 1] : bestCorr;
        double corrPlus1 = bestIdx + 1 < fineLen ? fineCorrs[bestIdx + 1] : bestCorr;
        double denom = corrMinus1 - 2.0 * bestCorr + corrPlus1;
        double delta = Math.abs(denom) > 1e-9
            ? Math.max(-0.5, Math.min(0.5, 0.5 * (corrMinus1 - corrPlus1) / denom))
            : 0.0;
        double fracLag = Math.max(0.0, Math.min((double) maxLag, bestLag + delta));

        float[] alignedRef = new float[n];
        double fStart = resampledRef.length - n - fracLag;
        double fracDot = 0.0;
        double fracRSq = 0.0;
        for (int i = 0; i < n; i++) {
            double pos = Math.max(0.0, Math.min((double) (resampledRef.length - 2), fStart + i));
            int idx = (int) pos;
            double frac = pos - idx;
            float r = (float) (resampledRef[idx] + frac * (resampledRef[idx + 1] - resampledRef[idx]));
            alignedRef[i] = r;
            fracDot += mic[i] * r;
            fracRSq += r * r;
        }
        refRms = Math.sqrt(fracRSq / n);

        double alpha = Math.max(0.0, Math.min(1.5, fracDot / (fracRSq + 1e-7)));
        float[] residual = new float[n];
        double resSq = 0.0;

        for (int i = 0; i < n; i++) {
            float res = (float) (mic[i] - alpha * alignedRef[i]);
            residual[i] = res;
            resSq += res * res;
        }

        double residualRms = Math.sqrt(resSq / n);
        double suppressionDb = (micRms > 1e-6 && residualRms > 1e-6)
            ? 20.0 * Math.log10(micRms / residualRms)
            : (residualRms < micRms ? 24.0 : 0.0);

        boolean echoDominated = refRms >= 0.010 && (
            (bestCorr >= 0.78 && residualRms < 0.018) ||
            (micRms > 1e-5 && (residualRms / micRms) < 0.24 && residualRms < 0.025)
        );

        return new CancelResult(
            residual,
            alignedRef,
            n,
            bestLag,
            bestCorr,
            alpha,
            micRms,
            refRms,
            residualRms,
            suppressionDb,
            echoDominated
        );
    }
}
