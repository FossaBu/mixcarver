package mixcarver;

import java.io.*;
import java.nio.file.Path;
import java.util.*;

/** Finds where a drum hit, or any other sudden sound, starts. */
final class Hit {
    static final double REACH = 0.5; // how far a cut may move, in seconds
    private static final int RATE = 44100, HOP = 44; // about a millisecond

    private static final double PART = 0.1; // how clear a hit has to be next to the clearest one around, so that quiet hi-hats count too
    private Hit() { }

    /** The start of the hit closest to a moment, or NaN if there is no clear one. */
    static double near(String ffmpeg, Path file, double at) throws IOException { return near(ffmpeg, file, at, REACH); }
    static double near(String ffmpeg, Path file, double at, double reach) throws IOException {
        double from = Math.max(0, at - reach - 0.1);
        Process p = new ProcessBuilder(ffmpeg, "-loglevel", "error", "-nostdin", "-ss", String.format(Locale.ROOT, "%.6f", from), "-t", String.format(Locale.ROOT, "%.3f", at - from + reach + 0.1),
                "-i", file.toString(), "-map", "0:a:0", "-ac", "1", "-ar", String.valueOf(RATE), "-f", "s16le", "pipe:1").redirectError(ProcessBuilder.Redirect.DISCARD).start();
        byte[] b;
        try (InputStream in = p.getInputStream()) { b = in.readAllBytes(); } finally { p.destroy(); }
        int quiet = from == 0 ? RATE / 20 : 0; // the very start of a file can be a hit too
        double[] x = new double[quiet + b.length / 2];
        for (int i = 0; i < b.length / 2; i++) x[quiet + i] = (short) (b[2 * i] & 255 | b[2 * i + 1] << 8) / 32768.0;
        double t = find(x, quiet + (at - from) * RATE, reach);
        return Double.isNaN(t) ? t : from + (t - quiet) / RATE;
    }

    /** The same in sound that is already here; positions are in samples. */
    static double find(double[] x, double at, double reach) {
        int n = x.length / HOP;
        if (n < 40) return Double.NaN;
        double[] sum = new double[n + 1]; // energy so far, with the bright part counted more, because that is what a hit starts with
        for (int i = 0; i < n; i++) {
            double e = 0;
            for (int k = Math.max(1, i * HOP); k < (i + 1) * HOP; k++) { double d = x[k] - x[k - 1]; e += x[k] * x[k] + 4 * d * d; }
            sum[i + 1] = sum[i] + e;
        }
        double[] rise = new double[n], loud = new double[n];
        double top = 0;
        for (int i = 20; i < n - 15; i++) top = Math.max(top, loud[i] = (sum[i + 15] - sum[i]) / 15);
        if (top < 1e-6) return Double.NaN;
        double best = 0;
        for (int i = 20; i < n - 15; i++) {
            double db = 10 * Math.log10((loud[i] + top * 1e-4) / ((sum[i] - sum[i - 20]) / 20 + top * 1e-4));
            rise[i] = db < 4 || loud[i] < top * 0.02 ? 0 : db * Math.sqrt(loud[i] / top);
            best = Math.max(best, rise[i]);
        }
        double found = Double.NaN;
        for (int i = 20; i < n - 15; i++) {
            if (rise[i] == 0 || rise[i] < best * PART) continue;
            boolean peak = true;
            for (int k = Math.max(0, i - 40); k < Math.min(n, i + 41) && peak; k++) peak = rise[k] < rise[i] || rise[k] == rise[i] && k >= i;
            if (!peak) continue;
            double s = start(x, i * HOP);
            if (Math.abs(s - at) <= reach * RATE && (Double.isNaN(found) || Math.abs(s - at) < Math.abs(found - at))) found = s;
        }
        return found;
    }

    /** The exact start of a hit around here: where the sound first stands out, and back to where the wave crosses zero, so that it doesn't click. */
    private static double start(double[] x, int i) {
        int ms = RATE / 1000, a = Math.max(1, i - 10 * ms), z = Math.min(x.length, i + 15 * ms);
        double before = 0, after = 0;
        for (int k = Math.max(0, i - 30 * ms); k < a; k++) before = Math.max(before, Math.abs(x[k]));
        for (int k = a; k < z; k++) after = Math.max(after, Math.abs(x[k]));
        double line = before + (after - before) * 0.1;
        int s = a;
        while (s < z - 1 && Math.abs(x[s]) <= line) s++;
        for (int k = s; k > Math.max(1, s - 5 * ms); k--) if (x[k - 1] <= 0 != x[k] <= 0 || x[k - 1] == 0) return k;
        return s;
    }
}
