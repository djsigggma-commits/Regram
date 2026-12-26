package app.regram.player;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** One PCM stream. All filter and gain state belongs to the audio thread, never the UI. */
final class MusicDsp {
    static final int BANDS = 5, RANGE = 6;
    private static final int[] HZ = {80, 250, 1000, 4000, 12000};
    static int frequency(int index) { return HZ[index]; }

    static final class Curve {
        static final Curve FLAT = new Curve(new int[BANDS], false);
        final boolean normalize, flat;
        private final int[] gains;

        Curve(int[] db, boolean normalize) {
            if (db.length != BANDS) throw new IllegalArgumentException();
            gains = db.clone();
            boolean zero = true;
            for (int gain : gains) {
                if (Math.abs((long) gain) > RANGE) throw new IllegalArgumentException();
                if (gain != 0) zero = false;
            }
            this.normalize = normalize;
            flat = zero;
        }
        int[] draft() { return gains.clone(); }
        int encode() {
            int code = normalize ? 1 : 0;
            for (int gain : gains) code = (code << 4) | (gain + RANGE);
            return code;
        }
        static Curve decode(int code) {
            int[] gains = new int[BANDS];
            for (int i = BANDS - 1; i >= 0; i--) {
                gains[i] = (code & 15) - RANGE;
                if (gains[i] > RANGE) return FLAT;
                code >>>= 4;
            }
            return code > 1 ? FLAT : new Curve(gains, code == 1);
        }
    }

    // Cascade of peaking biquads, Q=0.8. Skip unused bands and frequencies above Nyquist.
    private static final class Bank {
        final double[] b0 = new double[BANDS], b1 = new double[BANDS], b2 = new double[BANDS], a2 = new double[BANDS];
        final double[] z1 = new double[2 * BANDS], z2 = new double[2 * BANDS];
        int count;

        void configure(Curve curve, int rate) {
            count = 0;
            Arrays.fill(z1, 0);
            Arrays.fill(z2, 0);
            for (int i = 0; i < BANDS; i++) {
                if (curve.gains[i] == 0 || HZ[i] * 2 >= rate) continue;
                double w = 2 * Math.PI * HZ[i] / rate;
                double a = Math.pow(10, curve.gains[i] / 40.0), alpha = Math.sin(w) / 1.6;
                double scale = 1 / (1 + alpha / a);
                b0[count] = (1 + alpha * a) * scale;
                b1[count] = -2 * Math.cos(w) * scale;
                b2[count] = (1 - alpha * a) * scale;
                a2[count] = (1 - alpha / a) * scale;
                count++;
            }
        }

        double filter(double x, int channel) {
            int j = channel * BANDS;
            for (int i = 0; i < count; i++, j++) {
                double y = b0[i] * x + z1[j];
                z1[j] = b1[i] * (x - y) + z2[j]; // a1 == b1
                z2[j] = b2[i] * x - a2[i] * y;
                x = y;
            }
            return x;
        }
    }

    private Bank active = new Bank(), previous = new Bank();
    private Curve current;
    private final int channels, rate, window, transition;
    private int fade, frames;
    private double energy, gain = 1, target = 1;
    private final double attack, release;

    MusicDsp(int rate, int channels) {
        if (rate < 8000 || channels < 1 || channels > 2) throw new IllegalArgumentException();
        this.rate = rate;
        this.channels = channels;
        window = rate / 10;
        transition = rate / 100;
        attack = 1 - Math.exp(-1 / (rate * 0.08));
        release = 1 - Math.exp(-1 / (rate * 1.5));
    }

    private void update(Curve curve) {
        if (current == curve || fade != 0) return;
        Bank swap = previous;
        previous = active;
        active = swap;
        active.configure(curve, rate);
        fade = current == null ? 0 : transition;
        if (current == null || curve.normalize != current.normalize) {
            frames = 0;
            energy = 0;
            target = 1;
        }
        current = curve;
    }

    // Shared channel gain preserves the stereo image. Measure 100 ms RMS windows, not peaks.
    private void measure(double sum) {
        energy += sum;
        if (++frames != window) return;
        double rms = Math.sqrt(energy / (window * channels)) / 32768;
        if (rms > 0.006) target = Math.max(0.25, Math.min(2, 0.125 / rms));
        else target = 1; // Never seek maximum gain during silence.
        frames = 0;
        energy = 0;
    }

    private static int limit(double sample) {
        double abs = Math.abs(sample);
        if (abs > 30000) {
            double excess = abs - 30000;
            sample = Math.copySign(30000 + 2767 * excess / (2767 + excess), sample);
        }
        return (int) Math.round(sample);
    }

    /** Writes the same frame count; return packed absolute peaks, or zero when not metering. */
    int process(ByteBuffer input, ByteBuffer output, Curve curve, boolean meter) {
        update(curve);
        boolean dry = current.flat && !current.normalize && fade == 0;
        if (dry && !meter) {
            output.put(input);
            return 0;
        }
        int left = 0, right = 0;
        while (input.remaining() >= channels * 2) {
            double sum = 0;
            double mix = fade / (double) transition;
            for (int c = 0; c < channels; c++) {
                int value = input.getShort();
                if (!dry) {
                    double y = active.filter(value, c);
                    if (fade > 0) y += (previous.filter(value, c) - y) * mix;
                    sum += y * y;
                    value = current.flat && !current.normalize && fade == 0 ? value : limit(y * gain);
                }
                output.putShort((short) value);
                if (meter) {
                    if (c == 0) left = Math.max(left, Math.abs(value));
                    else right = Math.max(right, Math.abs(value));
                }
            }
            if (!dry) {
                if (current.normalize) {
                    measure(sum);
                    gain += (target - gain) * (target < gain ? attack : release);
                } else if (fade > 0) gain += (1 - gain) / fade;
                if (fade > 0) fade--;
            }
        }
        if (input.hasRemaining()) output.put(input);
        return left << 16 | (channels == 1 ? left : right);
    }
}
