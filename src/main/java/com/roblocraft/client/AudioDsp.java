package com.roblocraft.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;

public final class AudioDsp {
    static final Object LOCK = new Object();
    static final LinkedHashMap<String, byte[]> CACHE = new LinkedHashMap<>();
    static final long BYTE_CAP = 8L * 1024 * 1024;
    static long cachedBytes;
    static int generation;

    private AudioDsp() {}

    public static void clear() {
        synchronized (LOCK) {
            CACHE.clear();
            cachedBytes = 0;
            generation++;
        }
    }

    public static byte[] cached(String key, byte[] pcm, float rate, JsonArray effects) {
        if (effects == null || effects.isEmpty()) return pcm;
        String id = key + "|" + effects;
        int gen;
        synchronized (LOCK) {
            byte[] hit = CACHE.get(id);
            if (hit != null) return hit;
            gen = generation;
        }
        byte[] out = process(pcm, rate, effects);
        synchronized (LOCK) {
            if (gen != generation) return out;
            byte[] hit = CACHE.get(id);
            if (hit != null) return hit;
            if (out.length <= BYTE_CAP) {
                while (cachedBytes + out.length > BYTE_CAP && !CACHE.isEmpty()) {
                    byte[] gone = CACHE.remove(CACHE.keySet().iterator().next());
                    if (gone != null) cachedBytes -= gone.length;
                }
                if (cachedBytes + out.length <= BYTE_CAP) {
                    CACHE.put(id, out);
                    cachedBytes += out.length;
                }
            }
        }
        return out;
    }

    static byte[] process(byte[] pcm, float rate, JsonArray effects) {
        int n = pcm.length / 2;
        float[] s = new float[n];
        for (int i = 0; i < n; i++) {
            int lo = pcm[i * 2] & 0xff;
            int hi = pcm[i * 2 + 1];
            s[i] = ((short) (lo | (hi << 8))) / 32768f;
        }
        for (int e = 0; e < effects.size(); e++) {
            if (!effects.get(e).isJsonObject()) continue;
            JsonObject fx = effects.get(e).getAsJsonObject();
            if (fx.has("Enabled") && !fx.get("Enabled").getAsBoolean()) continue;
            if (fx.has("Bypass") && fx.get("Bypass").getAsBoolean()) continue;
            apply(s, 0, n, rate, fx);
        }
        byte[] out = new byte[n * 2];
        for (int j = 0; j < n; j++) {
            int v = Math.round(Math.max(-1f, Math.min(1f, s[j])) * 32767f);
            out[j * 2] = (byte) v;
            out[j * 2 + 1] = (byte) (v >> 8);
        }
        return out;
    }

    static void apply(float[] s, int from, int to, float rate, JsonObject e) {
        String c = e.has("class") ? e.get("class").getAsString() : "";
        switch (c) {
            case "DistortionSoundEffect", "AudioDistortion" -> distort(s, from, to, num(e, "Level", c.startsWith("Audio") ? 0.5 : 0.75));
            case "EqualizerSoundEffect" -> eq(s, from, to, rate, db(num(e, "LowGain", -20)), db(num(e, "MidGain", -10)), db(num(e, "HighGain", 0)), num(e, "MidRangeMin", 200), num(e, "MidRangeMax", 2000));
            case "AudioEqualizer" -> eq(s, from, to, rate, db(num(e, "LowGain", 0)), db(num(e, "MidGain", 0)), db(num(e, "HighGain", 0)), band(e, "MidRange", 400), band(e, "MidRange", 4000, true));
            case "EchoSoundEffect", "AudioEcho" -> echo(s, from, to, rate, num(e, "Delay", num(e, "DelayTime", 1)), num(e, "Feedback", 0.5), db(num(e, "DryLevel", num(e, "Dry", 0))), db(num(e, "WetLevel", num(e, "Wet", 0))));
            case "ReverbSoundEffect", "AudioReverb" -> reverb(s, from, to, rate, num(e, "DecayTime", num(e, "Decay", 1.5)), db(num(e, "DryLevel", num(e, "Dry", c.startsWith("Audio") ? 0 : -6))), db(num(e, "WetLevel", num(e, "Wet", c.startsWith("Audio") ? -6 : 0))));
            case "FlangeSoundEffect", "AudioFlanger", "ChorusSoundEffect", "AudioChorus" -> delayMod(s, from, to, rate, num(e, "Depth", c.equals("ChorusSoundEffect") ? 0.15 : 0.45), num(e, "Mix", c.equals("ChorusSoundEffect") ? 0.5 : 0.85), num(e, "Rate", c.equals("ChorusSoundEffect") ? 0.5 : 5));
            case "TremoloSoundEffect", "AudioTremolo" -> tremolo(s, from, to, rate, num(e, "Depth", 1), num(e, "Frequency", 5), num(e, "Duty", 0.5));
            case "PitchShiftSoundEffect" -> pitch(s, from, to, num(e, "Octave", 1.25));
            case "AudioPitchShifter" -> pitch(s, from, to, num(e, "Pitch", 1.25));
            case "CompressorSoundEffect", "AudioCompressor" -> compress(s, from, to, num(e, "Threshold", -40), num(e, "Ratio", 40), num(e, "GainMakeup", num(e, "MakeupGain", 0)));
            case "AudioFader" -> gain(s, from, to, Math.max(0f, num(e, "Volume", 1)));
            case "AudioFilter" -> filter(s, from, to, rate, text(e, "FilterType", "Peak"), num(e, "Frequency", 2000), num(e, "Q", 0.707), num(e, "Gain", 0));
            case "AudioLimiter" -> limit(s, from, to, num(e, "MaxLevel", num(e, "Threshold", 0)));
            case "AudioGate" -> gate(s, from, to, num(e, "ThresholdMin", num(e, "Threshold", -40)));
            default -> { }
        }
    }

    static float num(JsonObject e, String k, double def) {
        return e.has(k) ? e.get(k).getAsFloat() : (float) def;
    }

    static String text(JsonObject e, String k, String def) {
        return e.has(k) ? e.get(k).getAsString() : def;
    }

    static float band(JsonObject e, String k, float def) {
        return band(e, k, def, false);
    }

    static float band(JsonObject e, String k, float def, boolean high) {
        if (!e.has(k) || !e.get(k).isJsonArray() || e.getAsJsonArray(k).size() < 2) return def;
        return e.getAsJsonArray(k).get(high ? 1 : 0).getAsFloat();
    }

    static float db(double v) { return (float) Math.pow(10, v / 20.0); }

    static void gain(float[] s, int from, int to, float g) { for (int i = from; i < to; i++) s[i] *= g; }

    static void distort(float[] s, int from, int to, float level) {
        float drive = 1 + Math.max(0f, level) * 8;
        for (int i = from; i < to; i++) s[i] = (float) Math.tanh(s[i] * drive);
    }

    static void eq(float[] s, int from, int to, float rate, float low, float mid, float high, float loHz, float hiHz) {
        float a = (float) Math.exp(-2 * Math.PI * Math.max(20, loHz) / Math.max(rate, 1));
        float b = (float) Math.exp(-2 * Math.PI * Math.max(loHz + 1, hiHz) / Math.max(rate, 1));
        float lo = 0, hi = 0;
        for (int i = from; i < to; i++) {
            lo = lo + (1 - a) * (s[i] - lo);
            hi = hi + (1 - b) * (s[i] - hi);
            float m = hi - lo;
            float h = s[i] - hi;
            s[i] = lo * low + m * mid + h * high;
        }
    }

    static void echo(float[] s, int from, int to, float rate, float delay, float feedback, float dry, float wet) {
        float fb = Math.max(0f, Math.min(0.95f, feedback));
        float dryG = Math.max(0f, Math.min(4f, dry));
        float wetG = Math.max(0f, Math.min(4f, wet));
        int d = Math.max(1, Math.min((int) (4 * rate), (int) (Math.max(0, delay) * rate)));
        float[] line = new float[d];
        int wp = 0;
        for (int i = from; i < to; i++) {
            float tap = line[wp];
            float input = s[i];
            s[i] = input * dryG + tap * wetG;
            line[wp] = input + tap * fb;
            if (++wp == d) wp = 0;
        }
    }

    static void reverb(float[] s, int from, int to, float rate, float decay, float dry, float wet) {
        float dryG = Math.max(0f, Math.min(4f, dry));
        float wetG = Math.max(0f, Math.min(4f, wet));
        int[] taps = {(int) (0.029 * rate), (int) (0.037 * rate), (int) (0.041 * rate), (int) (0.043 * rate)};
        float[] in = java.util.Arrays.copyOfRange(s, from, to);
        float g = (float) Math.min(0.85, Math.max(0, decay) / (Math.max(0, decay) + 1.2));
        for (int i = 0; i < in.length; i++) {
            float w = 0;
            int n = 0;
            for (int t : taps) if (i >= t) { w += s[from + i - t]; n++; }
            s[from + i] = in[i] * dryG + (n == 0 ? 0 : w / n) * g * wetG;
        }
    }

    static void delayMod(float[] s, int from, int to, float rate, float depth, float mix, float hz) {
        int max = Math.max(1, (int) (0.02 * rate * Math.max(depth, 0.01)));
        float[] in = java.util.Arrays.copyOfRange(s, from, to);
        float wet = Math.max(0f, Math.min(1f, mix));
        for (int i = 0; i < in.length; i++) {
            float lfo = (float) (0.5 + 0.5 * Math.sin(2 * Math.PI * hz * (from + i) / Math.max(rate, 1)));
            int d = 1 + (int) (lfo * max);
            float tap = i >= d ? in[i - d] : 0;
            s[from + i] = in[i] * (1 - wet) + tap * wet;
        }
    }

    static void tremolo(float[] s, int from, int to, float rate, float depth, float hz, float duty) {
        float d = Math.max(0f, Math.min(1f, depth));
        for (int i = from; i < to; i++) {
            float p = (i / Math.max(rate, 1) * hz) % 1f;
            float env = p < duty ? 1 : 1 - d;
            s[i] *= env;
        }
    }

    static void pitch(float[] s, int from, int to, float ratio) {
        if (!(ratio > 0f) || Math.abs(ratio - 1f) < 0.0001f) return;
        float[] in = java.util.Arrays.copyOfRange(s, from, to);
        for (int i = 0; i < in.length; i++) {
            float src = i * ratio;
            int a = (int) src;
            if (a >= in.length - 1) { s[from + i] = 0; continue; }
            float f = src - a;
            s[from + i] = in[a] * (1 - f) + in[a + 1] * f;
        }
    }

    static void compress(float[] s, int from, int to, float thresholdDb, float ratio, float makeup) {
        float th = (float) Math.pow(10, thresholdDb / 20.0);
        float env = 0;
        float up = db(makeup);
        for (int i = from; i < to; i++) {
            float a = Math.abs(s[i]);
            env = a > env ? a : env * 0.995f;
            if (env > th && ratio > 1) {
                float over = env / th;
                float g = (float) Math.pow(over, 1 / ratio - 1);
                s[i] *= g;
            }
            s[i] *= up;
        }
    }

    static void limit(float[] s, int from, int to, float thresholdDb) {
        float th = thresholdDb <= 0 ? (float) Math.pow(10, thresholdDb / 20.0) : Math.max(0.01f, Math.min(1f, thresholdDb));
        for (int i = from; i < to; i++) s[i] = Math.max(-th, Math.min(th, s[i]));
    }

    static void gate(float[] s, int from, int to, float thresholdDb) {
        float th = (float) Math.pow(10, thresholdDb / 20.0);
        for (int i = from; i < to; i++) if (Math.abs(s[i]) < th) s[i] = 0;
    }

    static void filter(float[] s, int from, int to, float rate, String type, float freq, float q, float gainDb) {
        if (type == null || type.isEmpty()) type = "Peak";
        int passes = type.contains("48dB") ? 4 : type.contains("24dB") ? 2 : 1;
        if (type.equals("Lowpass6dB")) {
            onepole(s, from, to, rate, freq, true);
            return;
        }
        String kind = type.startsWith("Lowpass") ? "Lowpass" : type.startsWith("Highpass") ? "Highpass" : type;
        if ((kind.equals("Peak") || kind.equals("LowShelf") || kind.equals("HighShelf")) && Math.abs(gainDb) < 0.01f) return;
        double[] c = coeffs(kind, rate, freq, q, kind.equals("Lowpass") || kind.equals("Highpass") || kind.equals("Bandpass") || kind.equals("Notch") ? 0 : gainDb);
        for (int p = 0; p < passes; p++) biquad(s, from, to, c);
    }

    static void onepole(float[] s, int from, int to, float rate, float freq, boolean low) {
        float a = (float) Math.exp(-2 * Math.PI * Math.max(20, freq) / Math.max(rate, 1));
        float y = 0;
        for (int i = from; i < to; i++) {
            float x = s[i];
            y = y + (1 - a) * (x - y);
            s[i] = low ? y : x - y;
        }
    }

    static double[] coeffs(String kind, float rate, float freq, float q, float gainDb) {
        double w0 = 2 * Math.PI * Math.max(1, Math.min(freq, rate * 0.45f)) / Math.max(rate, 1);
        double cos = Math.cos(w0);
        double sin = Math.sin(w0);
        double alpha = sin / (2 * Math.max(0.05, q));
        double A = Math.pow(10, gainDb / 40.0);
        double b0, b1, b2, a0, a1, a2;
        switch (kind) {
            case "Highpass" -> { b0 = (1 + cos) / 2; b1 = -(1 + cos); b2 = (1 + cos) / 2; a0 = 1 + alpha; a1 = -2 * cos; a2 = 1 - alpha; }
            case "Bandpass" -> { b0 = alpha; b1 = 0; b2 = -alpha; a0 = 1 + alpha; a1 = -2 * cos; a2 = 1 - alpha; }
            case "Notch" -> { b0 = 1; b1 = -2 * cos; b2 = 1; a0 = 1 + alpha; a1 = -2 * cos; a2 = 1 - alpha; }
            case "LowShelf" -> {
                double beta = 2 * Math.sqrt(A) * alpha;
                b0 = A * ((A + 1) - (A - 1) * cos + beta);
                b1 = 2 * A * ((A - 1) - (A + 1) * cos);
                b2 = A * ((A + 1) - (A - 1) * cos - beta);
                a0 = (A + 1) + (A - 1) * cos + beta;
                a1 = -2 * ((A - 1) + (A + 1) * cos);
                a2 = (A + 1) + (A - 1) * cos - beta;
            }
            case "HighShelf" -> {
                double beta = 2 * Math.sqrt(A) * alpha;
                b0 = A * ((A + 1) + (A - 1) * cos + beta);
                b1 = -2 * A * ((A - 1) + (A + 1) * cos);
                b2 = A * ((A + 1) + (A - 1) * cos - beta);
                a0 = (A + 1) - (A - 1) * cos + beta;
                a1 = 2 * ((A - 1) - (A + 1) * cos);
                a2 = (A + 1) - (A - 1) * cos - beta;
            }
            case "Lowpass" -> { b0 = (1 - cos) / 2; b1 = 1 - cos; b2 = (1 - cos) / 2; a0 = 1 + alpha; a1 = -2 * cos; a2 = 1 - alpha; }
            default -> { b0 = 1 + alpha * A; b1 = -2 * cos; b2 = 1 - alpha * A; a0 = 1 + alpha / A; a1 = -2 * cos; a2 = 1 - alpha / A; }
        }
        return new double[] {b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0};
    }

    static void biquad(float[] s, int from, int to, double[] c) {
        double b0 = c[0], b1 = c[1], b2 = c[2], a1 = c[3], a2 = c[4];
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
        for (int i = from; i < to; i++) {
            double x0 = s[i];
            double y0 = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1; x1 = x0; y2 = y1; y1 = y0;
            s[i] = (float) y0;
        }
    }
}
