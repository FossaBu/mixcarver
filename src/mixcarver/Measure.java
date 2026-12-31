package mixcarver;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

/**
 * Notes what a song's stems sound like while they exist, so that a player can later find songs that share something. It only stores measurements over time.
 * Whatever is worked out from them (tempo, key, how alike two songs are) can change later without needing the stems again.
 * Nothing here can be turned back into the song, and nothing leaves this device.
 */
final class Measure {
    /** The layout of the file, and the way each number is worked out. A change of method raises its number; measurements of different numbers aren't compared. */
    static final int FORMAT = 1, METHOD = 1;

    static final int RATE = 44100, WINDOW = 2048, HOP = 512;     // 86 frames a second
    static final int BANDS = 24, GROUP = 8, SLOWER = 32;         // loudness every 8 frames, 10.8 a second, and tone every 32, 2.7 a second
    static final int DOWN = 4, LONG = 4096, STEP = 2048;         // notes: at 11 kHz, 5.4 a second
    static final int VOICE = 1024, VOICESTEP = 256;              // pitch: at 11 kHz, 43 a second
    static final int NONE = 0;                                   // no pitch
    /** Edges of the bands in Hz: about evenly spaced to the ear. */
    static final int[] EDGES = {30, 60, 90, 130, 180, 240, 320, 420, 540, 690, 870, 1090, 1360, 1690, 2100, 2600, 3220, 3980, 4920, 6070, 7500, 9250, 11400, 14100, 17400};
    private static final int LOW = 3, HIGH = 14;                 // bands below 130 Hz, and from 2100 Hz

    /**
     * One stem. All curves are bytes. Loudness and tone: half dB from -96, tone rounded to whole ones. Hits: a quarter dB, rounded to halves from 1 dB.
     * The rounding keeps what was tested to matter, and makes the file a third as large.
     */
    static final class Part {
        final String name; final boolean pitched;
        final Bytes level = new Bytes(), side = new Bytes(), tone = new Bytes(), hits = new Bytes(), notes = new Bytes(), pitch = new Bytes(), sure = new Bytes(), peak = new Bytes();
        private final float[] in = new float[WINDOW * 2]; private int had;
        private final double[] before = new double[BANDS], sum = new double[BANDS];
        private double mid, wide, top; private int frames, toned;
        private final float[] past = new float[TAPS.length]; private int turn, phase;
        private final float[] slow = new float[LONG]; private int slowHad; private long slowAll;
        private final double[] re = new double[LONG], im = new double[LONG];
        Part(String name) { this.name = name; pitched = name.equals("Vocals") || name.equals("Bass"); Arrays.fill(before, -200); }

        private final double[] was = new double[2], out = new double[2]; private boolean begun;
        /**
         * Takes sound as pairs of left and right, and changes it: everything below 10 Hz is taken away first. Some recordings are off centre by a constant amount.
         * Nobody hears that, but Demucs copies it into every stem, and then even silence would count as loud.
         */
        void take(float[] x, int pairs) {
            if (!begun && pairs > 0) { begun = true; was[0] = x[0]; was[1] = x[1]; }
            for (int i = 0; i < pairs * 2; i++) { int c = i & 1; double v = x[i]; out[c] = v - was[c] + 0.9985 * out[c]; was[c] = v; x[i] = (float) out[c]; }
            for (int p = 0; p < pairs; ) {
                int n = Math.min(pairs - p, WINDOW - had);
                System.arraycopy(x, p * 2, in, had * 2, n * 2); had += n; p += n;
                if (had == WINDOW) { frame(); System.arraycopy(in, HOP * 2, in, 0, (WINDOW - HOP) * 2); had = WINDOW - HOP; }
            }
            for (int i = 0; i < pairs; i++) {
                past[turn] = (x[i * 2] + x[i * 2 + 1]) / 2; turn = (turn + 1) % past.length;
                if (++phase == DOWN) { phase = 0; double s = 0; for (int k = 0, q = turn; k < past.length; k++, q = q + 1 == past.length ? 0 : q + 1) s += past[q] * TAPS[k]; slow((float) s); }
            }
        }

        private void frame() {
            double m = 0, s = 0, t = 0;
            for (int i = 0; i < WINDOW; i++) {
                double l = in[i * 2], r = in[i * 2 + 1], a = (l + r) / 2, b = (l - r) / 2;
                re[i] = a * HANN[i]; im[i] = 0;
                if (i < HOP) { m += a * a; s += b * b; t = Math.max(t, Math.max(Math.abs(l), Math.abs(r))); }
            }
            mid += m / HOP; wide += s / HOP; top = Math.max(top, t);
            FFT.run(re, im, WINDOW);
            double[] rise = new double[3]; int[] of = {LOW, HIGH - LOW, BANDS - HIGH};
            for (int b = 0; b < BANDS; b++) {
                double e = 0; for (int k = BIN[b]; k < BIN[b + 1]; k++) e += re[k] * re[k] + im[k] * im[k];
                e /= POWER; sum[b] += e;
                double d = 10 * Math.log10(e + 1e-7);
                rise[b < LOW ? 0 : b < HIGH ? 1 : 2] += Math.max(0, d - before[b]); before[b] = d;
            }
            if (level.n == 0 && frames == 0) Arrays.fill(rise, 0);
            for (int g = 0; g < 3; g++) { double h = rise[g] / of[g]; hits.add(h < 1 ? 0 : Math.round(h * 2) * 2); }
            if (++frames == GROUP) {
                level.add(db((mid + wide) / GROUP)); side.add(db(wide / GROUP)); peak.add(db(top * top));
                mid = wide = top = 0; frames = 0;
            }
            if (++toned == SLOWER) { for (int b = 0; b < BANDS; b++) { tone.add(Math.round(db(sum[b] / SLOWER) / 2) * 2); sum[b] = 0; } toned = 0; }
        }

        private void slow(float v) {
            slow[slowHad++] = v; slowAll++;
            if (pitched && slowAll >= VOICE && (slowAll - VOICE) % VOICESTEP == 0) pitch();
            if (slowHad == LONG) { notes(); System.arraycopy(slow, STEP, slow, 0, LONG - STEP); slowHad = LONG - STEP; }
        }

        /** How strongly each of the twelve notes sounds, in 15 steps of 16 up to the strongest. */
        private void notes() {
            for (int i = 0; i < LONG; i++) { re[i] = slow[i] * HANNLONG[i]; im[i] = 0; }
            FFT.run(re, im, LONG);
            double[] c = new double[12];
            for (int k = 21; k < 740; k++) { // 56 to 1990 Hz
                double a = mag(k); if (a < mag(k - 1) || a < mag(k + 1)) continue; // only peaks
                double midi = 69 + 12 * Math.log(k * (RATE / (double) DOWN / LONG) / 440) / Math.log(2);
                int near = (int) Math.round(midi); double off = midi - near;
                c[Math.floorMod(near, 12)] += Math.sqrt(a) * Math.exp(-off * off * 8);
            }
            double max = 1e-9; for (double v : c) max = Math.max(max, v);
            for (double v : c) notes.add(max < 1e-3 ? 0 : Math.round(v / max * 15) * 16);
        }
        private double mag(int k) { return Math.sqrt(re[k] * re[k] + im[k] * im[k]); }

        /** The note being sung or played: McLeod's method. In steps of a third of a semitone from midi note 20. */
        private void pitch() {
            int from = slowHad - VOICE; double e = 0;
            for (int i = 0; i < LONG / 2; i++) { double v = i < VOICE ? slow[from + i] : 0; re[i] = v; im[i] = 0; e += v * v; }
            if (e / VOICE < 1e-6) { pitch.add(NONE); sure.add(0); return; }
            FFT.run(re, im, LONG / 2);
            for (int i = 0; i < LONG / 2; i++) { re[i] = re[i] * re[i] + im[i] * im[i]; im[i] = 0; }
            FFT.run(re, im, LONG / 2);
            boolean bass = name.equals("Bass"); double rate = RATE / (double) DOWN;
            int lo = (int) (rate / (bass ? 400 : 1100)), hi = (int) (rate / (bass ? 32 : 70)); double m = 2 * e, best = 0;
            for (int t = 1; t <= hi + 1; t++) { double a = slow[from + t - 1], b = slow[from + VOICE - t]; m -= a * a + b * b; im[t] = m <= 1e-12 ? 0 : 2 * re[t] / (LONG / 2.0) / m; }
            for (int t = lo; t <= hi; t++) if (im[t] > im[t - 1] && im[t] >= im[t + 1]) best = Math.max(best, im[t]);
            int at = 0; for (int t = lo; t <= hi && at == 0; t++) if (im[t] > im[t - 1] && im[t] >= im[t + 1] && im[t] >= best * 0.9) at = t;
            if (at == 0 || best < 0.5) { pitch.add(NONE); sure.add(sure(best)); return; }
            double d = im[at - 1] - 2 * im[at] + im[at + 1], x = at + (d == 0 ? 0 : (im[at - 1] - im[at + 1]) / 2 / d);
            pitch.add(Math.max(1, (69 + 12 * Math.log(rate / x / 440) / Math.log(2) - 20) * 3)); sure.add(sure(best));
        }
        private double sure(double b) { return Math.round(Math.max(0, Math.min(1, b)) * 20) * 10; } // steps of 5 %
    }

    // ------------------------------------------------------------------ the whole song

    final Map<String, Part> parts = new LinkedHashMap<>();
    /** What was measured and how: see header(). Everything else that is known about the song is added by the caller. */
    final Map<String, Object> about = new LinkedHashMap<>();
    long pairs;

    /** Reads stems that Demucs or Spleeter left as WAV files. Goes through them once and needs little memory, however long they are. */
    static Measure of(Map<String, Path> stems, BooleanSupplier cancel) throws IOException, InterruptedException {
        Measure m = new Measure(); List<Thread> jobs = new ArrayList<>(); List<Throwable> wrong = Collections.synchronizedList(new ArrayList<>()); long[] n = new long[stems.size()];
        int i = 0;
        for (Map.Entry<String, Path> s : stems.entrySet()) {
            Part p = new Part(s.getKey()); m.parts.put(p.name, p); int k = i++;
            Thread t = new Thread(() -> { try { n[k] = read(s.getValue(), p, cancel); } catch (Throwable e) { wrong.add(e); } }, "measure");
            t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY); t.start(); jobs.add(t);
        }
        for (Thread t : jobs) t.join();
        if (cancel.getAsBoolean()) throw new InterruptedException();
        if (!wrong.isEmpty()) throw new IOException("Couldn't measure the stems: " + wrong.get(0), wrong.get(0));
        for (long x : n) m.pairs = Math.max(m.pairs, x);
        return m;
    }

    private static long read(Path f, Part p, BooleanSupplier cancel) throws IOException {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(f), 1 << 17)) {
            byte[] h = need(in, 12); if (h[0] != 'R' || h[8] != 'W') throw new IOException("not a WAV file");
            int kind = 0, channels = 0, rate = 0, bits = 0; long left;
            while (true) {
                ByteBuffer c = ByteBuffer.wrap(need(in, 8)).order(ByteOrder.LITTLE_ENDIAN); int id = c.getInt(); left = c.getInt() & 0xFFFFFFFFL;
                if (id == 0x61746164) break; // "data"
                byte[] b = need(in, (int) Math.min(1 << 20, left + (left & 1)));
                if (id == 0x20746d66) { ByteBuffer w = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN); kind = w.getShort(0) & 0xFFFF; channels = w.getShort(2); rate = w.getInt(4); bits = w.getShort(14); if (kind == 0xFFFE) kind = w.getShort(24); }
            }
            if (rate != RATE || channels < 1 || channels > 2 || !(kind == 1 && bits == 16 || kind == 3 && bits == 32)) throw new IOException("a kind of WAV file that isn't expected here");
            int size = channels * bits / 8, block = 8192; byte[] b = new byte[block * size]; float[] x = new float[block * 2]; long all = 0;
            while (true) {
                int n = 0; while (n < b.length) { int r = in.read(b, n, b.length - n); if (r < 0) break; n += r; }
                int k = n / size; if (k == 0) return all;
                ByteBuffer w = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
                for (int i = 0, q = 0; i < k; i++) { float l = bits == 16 ? w.getShort(q) / 32768f : w.getFloat(q); q += bits / 8; float r = l; if (channels == 2) { r = bits == 16 ? w.getShort(q) / 32768f : w.getFloat(q); q += bits / 8; } x[i * 2] = l; x[i * 2 + 1] = r; }
                p.take(x, k); all += k;
                if (cancel.getAsBoolean()) return all;
            }
        }
    }
    private static byte[] need(InputStream in, int n) throws IOException { byte[] b = new byte[n]; int k = 0; while (k < n) { int r = in.read(b, k, n - k); if (r < 0) throw new EOFException("the file ends too early"); k += r; } return b; }

    // ------------------------------------------------------------------ the file

    private static final byte[] SIGN = "MIXDATA1".getBytes(StandardCharsets.US_ASCII);
    private static final String[] CURVES = {"level", "side", "peak", "tone", "hits", "notes", "pitch", "sure"};
    private static Bytes curve(Part p, String c) { switch (c) { case "level": return p.level; case "side": return p.side; case "peak": return p.peak; case "tone": return p.tone; case "hits": return p.hits; case "notes": return p.notes; case "pitch": return p.pitch; default: return p.sure; } }

    /** A sign, the length of the header, the header as JSON, then every curve after the other, all compressed. */
    byte[] pack() throws IOException {
        Map<String, Object> h = new LinkedHashMap<>(); List<Object> l = new ArrayList<>();
        h.put("format", FORMAT); h.put("method", METHOD); h.put("seconds", pairs / (double) RATE); h.put("about", about); h.put("parts", l);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (Part p : parts.values()) { Map<String, Object> m = new LinkedHashMap<>(); m.put("name", p.name);
            for (String c : CURVES) { Bytes b = curve(p, c); if (b.n == 0) continue; m.put(c, b.n); int wide = c.equals("tone") ? BANDS : c.equals("hits") ? 3 : c.equals("notes") ? 12 : 1;
                for (int k = 0; k < wide; k++) for (int i = k; i < b.n; i += wide) body.write(b.a[i]); } // what belongs together sits together, which packs better
            l.add(m); }
        byte[] head = Json.write(h).getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream o = new ByteArrayOutputStream(); o.write(SIGN, 0, SIGN.length);
        try (DataOutputStream z = new DataOutputStream(new GZIPOutputStream(o))) { z.writeInt(head.length); z.write(head); body.writeTo(z); }
        return o.toByteArray();
    }

    static Measure unpack(byte[] b) throws IOException {
        if (b.length < SIGN.length || !Arrays.equals(Arrays.copyOf(b, SIGN.length), SIGN)) throw new IOException("not measurements of a song");
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new ByteArrayInputStream(b, SIGN.length, b.length - SIGN.length))))) {
            int n = in.readInt(); if (n < 2 || n > 1 << 20) throw new IOException("damaged measurements");
            Object h; try { h = Json.parse(new String(need(in, n), StandardCharsets.UTF_8)); } catch (RuntimeException e) { throw new IOException("damaged measurements"); }
            if (!(h instanceof Map) || !(((Map<?, ?>) h).get("parts") instanceof List)) throw new IOException("damaged measurements");
            Map<?, ?> m = (Map<?, ?>) h; Measure x = new Measure();
            if (num(m, "format") != FORMAT) throw new IOException("measurements of another version");
            if (m.get("seconds") instanceof Number) x.pairs = Math.round(((Number) m.get("seconds")).doubleValue() * RATE);
            x.about.putAll(Json.obj(h, "about")); x.about.put("method", num(m, "method"));
            for (Object o : (List<?>) m.get("parts")) { if (Json.str(o, "name") == null) throw new IOException("damaged measurements"); Part p = new Part(Json.str(o, "name")); x.parts.put(p.name, p);
                for (String c : CURVES) { int k = num((Map<?, ?>) o, c); if (k <= 0) continue; if (k > 1 << 28) throw new IOException("damaged measurements"); int wide = c.equals("tone") ? BANDS : c.equals("hits") ? 3 : c.equals("notes") ? 12 : 1;
                    byte[] in1 = need(in, k), out = new byte[k]; int at = 0; for (int q = 0; q < wide; q++) for (int i = q; i < k; i += wide) out[i] = in1[at++];
                    Bytes to = curve(p, c); to.a = out; to.n = k; } }
            if (in.read() >= 0) throw new IOException("damaged measurements"); // reading to the end also checks the checksum
            return x;
        } catch (EOFException | ZipException e) { throw new IOException("damaged measurements"); }
    }
    private static int num(Map<?, ?> m, String k) { return m.get(k) instanceof Number ? ((Number) m.get(k)).intValue() : 0; }

    // ------------------------------------------------------------------ helpers

    /** Bytes from 0 to 255 in a row. */
    static final class Bytes { byte[] a = new byte[256]; int n; void add(double v) { if (n == a.length) a = Arrays.copyOf(a, n * 2); a[n++] = (byte) Math.max(0, Math.min(255, Math.round(v))); } int at(int i) { return a[i] & 255; } }
    private static double db(double power) { return (10 * Math.log10(power + 1e-12) + 96) * 2; }

    private static final float[] TAPS = taps(48);
    private static float[] taps(int n) { float[] t = new float[n]; double s = 0; for (int i = 0; i < n; i++) { double x = i - (n - 1) / 2.0, v = Math.sin(Math.PI * x * 0.21) / (Math.PI * x) * (0.5 - 0.5 * Math.cos(2 * Math.PI * (i + 0.5) / n)); t[i] = (float) v; s += v; } for (int i = 0; i < n; i++) t[i] /= s; return t; }
    private static final double[] HANN = hann(WINDOW), HANNLONG = hann(LONG);
    private static double[] hann(int n) { double[] w = new double[n]; for (int i = 0; i < n; i++) w[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / n); return w; }
    private static final double POWER = WINDOW * (double) WINDOW * 3 / 16; // so that a full sine is about 0 dB in its band
    private static final int[] BIN = new int[BANDS + 1];
    static { for (int i = 0; i <= BANDS; i++) BIN[i] = Math.max(i == 0 ? 1 : BIN[i - 1] + 1, (int) Math.round(EDGES[i] * (double) WINDOW / RATE)); }

    /** The plain fast Fourier transform, in place, for lengths that are powers of two up to LONG. */
    static final class FFT {
        private static final double[] COS = new double[LONG / 2], SIN = new double[LONG / 2];
        static { for (int i = 0; i < LONG / 2; i++) { COS[i] = Math.cos(2 * Math.PI * i / LONG); SIN[i] = -Math.sin(2 * Math.PI * i / LONG); } }
        static void run(double[] re, double[] im, int n) {
            for (int i = 1, j = 0; i < n; i++) { int bit = n >> 1; for (; (j & bit) != 0; bit >>= 1) j ^= bit; j ^= bit; if (i < j) { double t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t; } }
            for (int len = 2; len <= n; len <<= 1) { int half = len / 2, step = LONG / len;
                for (int i = 0; i < n; i += len) for (int k = 0, w = 0; k < half; k++, w += step) { int a = i + k, b = a + half; double c = COS[w], s = SIN[w], x = re[b] * c - im[b] * s, y = re[b] * s + im[b] * c; re[b] = re[a] - x; im[b] = im[a] - y; re[a] += x; im[a] += y; } }
        }
    }
}
