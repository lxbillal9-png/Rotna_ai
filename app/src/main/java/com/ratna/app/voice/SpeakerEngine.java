package com.ratna.app.voice;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

/**
 * রত্নার অফলাইন কণ্ঠ-চেনার ইঞ্জিন (কোনো নেটওয়ার্ক/এপিআই/বাইরের লাইব্রেরি লাগে না)।
 *
 * পদ্ধতি: ১৬ kHz মনো PCM → MFCC (১৯টি) + ডেল্টা (১৯টি) = ৩৮ ফিচার প্রতি ১০ms ফ্রেমে
 * → শুধু কথা-থাকা ফ্রেম রাখা (energy VAD) → অ্যাডমিনের কণ্ঠে প্রশিক্ষিত ১৬-মিশ্রণের GMM।
 * যাচাইয়ের সময় নতুন কথার গড় log-likelihood প্রোফাইলের সীমার (threshold) সঙ্গে মেলানো হয়।
 *
 * এটি বিশুদ্ধ Java — Android API নেই — তাই কম্পিউটারেও একই কোড চালিয়ে পরীক্ষা করা যায়।
 * সীমাবদ্ধতা: এটি ক্লাসিক্যাল (নিউরাল নয়) পদ্ধতি; ভিন্ন ধরনের কণ্ঠ ভালো আলাদা করে,
 * কিন্তু খুব কাছাকাছি স্বরের মানুষ বা রেকর্ড-করা কণ্ঠ (replay) আটকানোর নিশ্চয়তা দেয় না।
 */
public final class SpeakerEngine {
    private SpeakerEngine() { }

    public static final int SR = 16000;
    private static final int FL = 400;          // 25 ms
    private static final int HOP = 160;         // 10 ms
    private static final int NFFT = 512;
    private static final int NMEL = 26;
    private static final int NC = 20;           // c0..c19; c0 বাদ
    public static final int NSTATIC = NC - 1;   // 19
    public static final int DIM = NSTATIC * 2;  // 38
    public static final int K = 16;
    /** প্রোফাইল তৈরিতে ন্যূনতম কথা (সেকেন্ড) */
    public static final float MIN_ENROLL_SPEECH_SEC = 15f;
    /** যাচাইয়ের জন্য ন্যূনতম কথা-ফ্রেম (১০০ = ১ সেকেন্ড) */
    public static final int MIN_VERIFY_FRAMES = 90;
    private static final int MAX_VERIFY_FRAMES = 400;
    private static final int MAGIC = 0x524E5631; // "RNV1"

    // ---------- প্রি-কম্পিউটেড টেবিল ----------
    private static final double[] WIN = new double[FL];
    private static final double[] COS_T = new double[NFFT / 2];
    private static final double[] SIN_T = new double[NFFT / 2];
    private static final int[] REV = new int[NFFT];
    private static final double[][] FB = new double[NMEL][NFFT / 2 + 1];
    private static final double[][] DCT = new double[NC][NMEL];

    static {
        for (int i = 0; i < FL; i++) WIN[i] = 0.54 - 0.46 * Math.cos(2 * Math.PI * i / (FL - 1));
        for (int i = 0; i < NFFT / 2; i++) {
            COS_T[i] = Math.cos(-2 * Math.PI * i / NFFT);
            SIN_T[i] = Math.sin(-2 * Math.PI * i / NFFT);
        }
        int bits = 9;
        for (int i = 0; i < NFFT; i++) {
            int r = 0;
            for (int b = 0; b < bits; b++) if ((i & (1 << b)) != 0) r |= 1 << (bits - 1 - b);
            REV[i] = r;
        }
        double lo = 80.0, hi = 7600.0;
        double mlo = mel(lo), mhi = mel(hi);
        int[] bin = new int[NMEL + 2];
        for (int i = 0; i < NMEL + 2; i++) {
            double f = imel(mlo + (mhi - mlo) * i / (NMEL + 1));
            bin[i] = (int) Math.floor((NFFT + 1) * f / SR);
        }
        for (int m = 1; m <= NMEL; m++) {
            int l = bin[m - 1], c = bin[m], r = bin[m + 1];
            for (int k = l; k < c; k++) FB[m - 1][k] = (double) (k - l) / Math.max(1, c - l);
            for (int k = c; k < r; k++) FB[m - 1][k] = (double) (r - k) / Math.max(1, r - c);
        }
        double sc = Math.sqrt(2.0 / NMEL);
        for (int i = 0; i < NC; i++)
            for (int m = 0; m < NMEL; m++) DCT[i][m] = Math.cos(Math.PI * i * (m + 0.5) / NMEL) * sc;
    }

    private static double mel(double f) { return 2595.0 * Math.log10(1.0 + f / 700.0); }
    private static double imel(double m) { return 700.0 * (Math.pow(10.0, m / 2595.0) - 1.0); }

    private static void fft(double[] re, double[] im) {
        for (int i = 0; i < NFFT; i++) {
            int j = REV[i];
            if (j > i) { double t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t; }
        }
        for (int len = 2; len <= NFFT; len <<= 1) {
            int half = len >> 1, step = NFFT / len;
            for (int i = 0; i < NFFT; i += len) {
                for (int j = 0; j < half; j++) {
                    double wr = COS_T[j * step], wi = SIN_T[j * step];
                    int a = i + j, b = a + half;
                    double xr = re[b] * wr - im[b] * wi;
                    double xi = re[b] * wi + im[b] * wr;
                    re[b] = re[a] - xr; im[b] = im[a] - xi;
                    re[a] += xr; im[a] += xi;
                }
            }
        }
    }

    // ---------- ফিচার ----------

    /** শুধু কথা-থাকা ফ্রেমের [n][38] ফিচার ফেরত দেয় (সময়ের ক্রমে)। যথেষ্ট ফ্রেম না থাকলে ফাঁকা অ্যারে। */
    public static float[][] features(short[] pcm, int len) {
        if (pcm == null || len < FL + 4 * HOP) return new float[0][];
        int nf = 1 + (len - FL) / HOP;
        double[] x = new double[len];
        x[0] = pcm[0] / 32768.0;
        for (int i = 1; i < len; i++) x[i] = (pcm[i] - 0.97 * pcm[i - 1]) / 32768.0;
        double[][] cep = new double[nf][NSTATIC];
        double[] energy = new double[nf];
        double[] re = new double[NFFT], im = new double[NFFT], mf = new double[NMEL];
        for (int f = 0; f < nf; f++) {
            int o = f * HOP;
            double e = 0;
            Arrays.fill(re, 0); Arrays.fill(im, 0);
            for (int i = 0; i < FL; i++) { double v = x[o + i]; e += v * v; re[i] = v * WIN[i]; }
            energy[f] = Math.log(e + 1e-10);
            fft(re, im);
            for (int m = 0; m < NMEL; m++) {
                double s = 0; double[] w = FB[m];
                for (int k = 0; k <= NFFT / 2; k++) if (w[k] != 0.0) s += w[k] * (re[k] * re[k] + im[k] * im[k]);
                mf[m] = Math.log(s + 1e-10);
            }
            for (int c = 1; c < NC; c++) {
                double s = 0; double[] d = DCT[c];
                for (int m = 0; m < NMEL; m++) s += d[m] * mf[m];
                cep[f][c - 1] = s;
            }
        }
        // VAD: সর্বোচ্চ-কাছাকাছি শক্তির ফ্রেম থেকে ~১৫ dB নিচের ফ্রেম বাদ
        double[] sorted = energy.clone();
        Arrays.sort(sorted);
        double p95 = sorted[Math.min(nf - 1, (int) (nf * 0.95))];
        double thr = p95 - 3.5;
        int cnt = 0;
        boolean[] keep = new boolean[nf];
        for (int f = 2; f < nf - 2; f++) if (energy[f] >= thr) { keep[f] = true; cnt++; }
        float[][] out = new float[cnt][DIM];
        int j = 0;
        for (int f = 2; f < nf - 2; f++) {
            if (!keep[f]) continue;
            for (int c = 0; c < NSTATIC; c++) {
                out[j][c] = (float) cep[f][c];
                out[j][NSTATIC + c] = (float) ((cep[f + 1][c] - cep[f - 1][c] + 2.0 * (cep[f + 2][c] - cep[f - 2][c])) / 10.0);
            }
            j++;
        }
        return out;
    }

    // ---------- GMM ----------

    private static final class Gmm {
        final float[] w = new float[K];
        final float[] mu = new float[K * DIM];
        final float[] var = new float[K * DIM];
        final float[] gconst = new float[K]; // log w - 0.5*sum(log(2π var))
        void prep() {
            for (int k = 0; k < K; k++) {
                double s = 0;
                for (int d = 0; d < DIM; d++) s += Math.log(2 * Math.PI * var[k * DIM + d]);
                gconst[k] = (float) (Math.log(Math.max(w[k], 1e-9)) - 0.5 * s);
            }
        }
    }

    private static Gmm train(float[][] X, int from, int to, long seed) {
        int n = to - from;
        double[] gm = new double[DIM], gv = new double[DIM];
        for (int i = from; i < to; i++) for (int d = 0; d < DIM; d++) gm[d] += X[i][d];
        for (int d = 0; d < DIM; d++) gm[d] /= n;
        for (int i = from; i < to; i++) for (int d = 0; d < DIM; d++) { double t = X[i][d] - gm[d]; gv[d] += t * t; }
        for (int d = 0; d < DIM; d++) gv[d] = gv[d] / n + 1e-6;
        Gmm g = new Gmm();
        Random rnd = new Random(seed);
        // k-means++ প্রারম্ভিক কেন্দ্র
        double[][] c = new double[K][DIM];
        int first = from + rnd.nextInt(n);
        for (int d = 0; d < DIM; d++) c[0][d] = X[first][d];
        double[] dist = new double[n];
        Arrays.fill(dist, Double.MAX_VALUE);
        for (int k = 1; k < K; k++) {
            double tot = 0;
            for (int i = 0; i < n; i++) {
                double dd = 0;
                for (int d = 0; d < DIM; d++) { double t = (X[from + i][d] - c[k - 1][d]) / Math.sqrt(gv[d]); dd += t * t; }
                if (dd < dist[i]) dist[i] = dd;
                tot += dist[i];
            }
            double r = rnd.nextDouble() * tot; int pick = n - 1; double acc = 0;
            for (int i = 0; i < n; i++) { acc += dist[i]; if (acc >= r) { pick = i; break; } }
            for (int d = 0; d < DIM; d++) c[k][d] = X[from + pick][d];
        }
        int[] asg = new int[n];
        for (int it = 0; it < 8; it++) {
            for (int i = 0; i < n; i++) {
                double best = Double.MAX_VALUE; int bk = 0;
                for (int k = 0; k < K; k++) {
                    double dd = 0;
                    for (int d = 0; d < DIM; d++) { double t = (X[from + i][d] - c[k][d]) / Math.sqrt(gv[d]); dd += t * t; }
                    if (dd < best) { best = dd; bk = k; }
                }
                asg[i] = bk;
            }
            double[][] ns = new double[K][DIM]; int[] nc = new int[K];
            for (int i = 0; i < n; i++) { nc[asg[i]]++; for (int d = 0; d < DIM; d++) ns[asg[i]][d] += X[from + i][d]; }
            for (int k = 0; k < K; k++) if (nc[k] > 0) for (int d = 0; d < DIM; d++) c[k][d] = ns[k][d] / nc[k];
        }
        for (int k = 0; k < K; k++) {
            g.w[k] = 1f / K;
            for (int d = 0; d < DIM; d++) { g.mu[k * DIM + d] = (float) c[k][d]; g.var[k * DIM + d] = (float) gv[d]; }
        }
        double[] vfloor = new double[DIM];
        for (int d = 0; d < DIM; d++) vfloor[d] = gv[d] * 0.05;
        g.prep();
        double[] resp = new double[K];
        for (int it = 0; it < 10; it++) {
            double[] nk = new double[K]; double[] sx = new double[K * DIM]; double[] sxx = new double[K * DIM];
            for (int i = 0; i < n; i++) {
                float[] x = X[from + i];
                double mx = -1e300;
                for (int k = 0; k < K; k++) { resp[k] = compLogP(g, k, x); if (resp[k] > mx) mx = resp[k]; }
                double s = 0;
                for (int k = 0; k < K; k++) { resp[k] = Math.exp(resp[k] - mx); s += resp[k]; }
                for (int k = 0; k < K; k++) {
                    double r = resp[k] / s;
                    nk[k] += r;
                    if (r < 1e-6) continue;
                    for (int d = 0; d < DIM; d++) { double v = x[d]; sx[k * DIM + d] += r * v; sxx[k * DIM + d] += r * v * v; }
                }
            }
            for (int k = 0; k < K; k++) {
                double nn = nk[k] + 1e-6;
                g.w[k] = (float) (nn / n);
                for (int d = 0; d < DIM; d++) {
                    double m = sx[k * DIM + d] / nn;
                    double v = sxx[k * DIM + d] / nn - m * m;
                    g.mu[k * DIM + d] = (float) m;
                    g.var[k * DIM + d] = (float) Math.max(v, vfloor[d]);
                }
            }
            g.prep();
        }
        return g;
    }

    private static double compLogP(Gmm g, int k, float[] x) {
        double s = 0; int o = k * DIM;
        for (int d = 0; d < DIM; d++) { double t = x[d] - g.mu[o + d]; s += t * t / g.var[o + d]; }
        return g.gconst[k] - 0.5 * s;
    }

    private static double avgLogLik(Gmm g, float[][] X, int from, int to) {
        double tot = 0;
        for (int i = from; i < to; i++) {
            double mx = -1e300; double[] lp = new double[K];
            for (int k = 0; k < K; k++) { lp[k] = compLogP(g, k, X[i]); if (lp[k] > mx) mx = lp[k]; }
            double s = 0;
            for (int k = 0; k < K; k++) s += Math.exp(lp[k] - mx);
            tot += mx + Math.log(s);
        }
        return tot / Math.max(1, to - from);
    }

    // ---------- প্রোফাইল ----------

    public static final class Model {
        final Gmm gmm;
        public final float threshold;
        public final float genuineMean;
        public final float genuineStd;
        public final float speechSeconds;
        Model(Gmm g, float thr, float mean, float std, float sec) { gmm = g; threshold = thr; genuineMean = mean; genuineStd = std; speechSeconds = sec; }

        public byte[] toBytes() {
            try {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                DataOutputStream o = new DataOutputStream(bo);
                o.writeInt(MAGIC); o.writeInt(K); o.writeInt(DIM);
                o.writeFloat(threshold); o.writeFloat(genuineMean); o.writeFloat(genuineStd); o.writeFloat(speechSeconds);
                for (float v : gmm.w) o.writeFloat(v);
                for (float v : gmm.mu) o.writeFloat(v);
                for (float v : gmm.var) o.writeFloat(v);
                o.flush();
                return bo.toByteArray();
            } catch (IOException e) { throw new IllegalStateException(e); }
        }

        /** ভুল/নষ্ট ডেটা হলে null */
        public static Model fromBytes(byte[] b) {
            try {
                DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
                if (in.readInt() != MAGIC) return null;
                if (in.readInt() != K || in.readInt() != DIM) return null;
                float thr = in.readFloat(), mean = in.readFloat(), std = in.readFloat(), sec = in.readFloat();
                Gmm g = new Gmm();
                for (int i = 0; i < K; i++) g.w[i] = in.readFloat();
                for (int i = 0; i < K * DIM; i++) g.mu[i] = in.readFloat();
                for (int i = 0; i < K * DIM; i++) {
                    g.var[i] = in.readFloat();
                    if (!(g.var[i] > 0f)) return null;
                }
                g.prep();
                return new Model(g, thr, mean, std, sec);
            } catch (Exception e) { return null; }
        }
    }

    /**
     * অ্যাডমিনের রেকর্ডিং থেকে প্রোফাইল বানায় এবং নিজের কণ্ঠের cross-validation থেকে threshold ঠিক করে।
     * @throws IllegalArgumentException কথা যথেষ্ট না হলে
     */
    public static Model enroll(short[] pcm, int len) {
        float[][] X = features(pcm, len);
        float sec = X.length / 100f;
        if (sec < MIN_ENROLL_SPEECH_SEC)
            throw new IllegalArgumentException("কথা মাত্র " + Math.round(sec) + " সেকেন্ড পাওয়া গেছে; অন্তত " + Math.round(MIN_ENROLL_SPEECH_SEC) + " সেকেন্ড (ভালো ফলের জন্য ৩০–৬০) দরকার");
        int n = X.length;
        // ৫-ভাগে cross-validation: ৪ ভাগে শিখে বাকি ১ ভাগের টুকরোর স্কোর (অ্যাডমিনের নিজের স্কোরের ছড়ানো)
        int folds = 5;
        int chunk = 150;
        java.util.ArrayList<Double> sc = new java.util.ArrayList<>();
        for (int f = 0; f < folds; f++) {
            int a = n * f / folds, b = n * (f + 1) / folds;
            float[][] tr = new float[n - (b - a)][];
            int j = 0;
            for (int i = 0; i < n; i++) if (i < a || i >= b) tr[j++] = X[i];
            Gmm g = train(tr, 0, tr.length, 100 + f);
            for (int s = a; s + chunk <= b; s += chunk / 2) sc.add(avgLogLik(g, X, s, s + chunk));
        }
        double mean = 0; for (double v : sc) mean += v; mean /= sc.size();
        double var = 0; for (double v : sc) var += (v - mean) * (v - mean); var /= sc.size();
        double std = Math.sqrt(var);
        Gmm full = train(X, 0, n, 7);
        float thr = (float) (mean - 2.0 * std);
        return new Model(full, thr, (float) mean, (float) std, sec);
    }

    public static final class Result {
        /** যাচাইয়ের মতো যথেষ্ট কথা ছিল কি */
        public final boolean enough;
        public final boolean match;
        public final float score;
        public final float threshold;
        public final int frames;
        Result(boolean enough, boolean match, float score, float threshold, int frames) {
            this.enough = enough; this.match = match; this.score = score; this.threshold = threshold; this.frames = frames;
        }
        @Override public String toString() { return "enough=" + enough + " match=" + match + " score=" + score + " thr=" + threshold + " frames=" + frames; }
    }

    public static Result verify(Model m, short[] pcm, int len) {
        float[][] X = features(pcm, len);
        if (X.length < MIN_VERIFY_FRAMES) return new Result(false, false, 0f, m.threshold, X.length);
        int to = Math.min(X.length, MAX_VERIFY_FRAMES);
        float s = (float) avgLogLik(m.gmm, X, 0, to);
        return new Result(true, s >= m.threshold, s, m.threshold, to);
    }
}
