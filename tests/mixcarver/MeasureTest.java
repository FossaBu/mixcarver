package mixcarver;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

/** Checks the measurements with sounds whose right answers are known. Usage: MeasureTest <empty folder> */
public class MeasureTest {
    static int wrong;
    static void check(String what, boolean ok) { System.out.println((ok ? "ok    " : "WRONG ") + what); if (!ok) wrong++; }

    interface Sound { double at(double t); }
    static Path wav(Path f, double seconds, boolean floats, Sound l, Sound r) throws IOException {
        int n = (int) (seconds * 44100), size = floats ? 8 : 4; ByteBuffer b = ByteBuffer.allocate(44 + n * size).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * size).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) (floats ? 3 : 1)).putShort((short) 2).putInt(44100).putInt(44100 * size).putShort((short) size).putShort((short) (size * 4)).put("data".getBytes()).putInt(n * size);
        for (int i = 0; i < n; i++) for (Sound s : new Sound[]{l, r}) { double v = s.at(i / 44100.0); if (floats) b.putFloat((float) v); else b.putShort((short) Math.round(v * 32767)); }
        return Files.write(f, b.array());
    }
    static double mid(Measure.Bytes b) { int[] a = new int[b.n]; for (int i = 0; i < a.length; i++) a[i] = b.at(i); Arrays.sort(a); return a[a.length / 2]; }

    public static void main(String[] x) throws Exception {
        Path d = Files.createDirectories(Paths.get(x[0]));
        Sound tune = t -> 0.5 * Math.sin(2 * Math.PI * 440 * t), silent = t -> 0;
        Sound bass = t -> { double s = 0; for (int k = 1; k < 6; k++) s += Math.sin(2 * Math.PI * 55 * k * t) / k; return s * 0.2; };
        Sound clicks = t -> { double b = t % 0.5; return b < 0.05 ? Math.sin(2 * Math.PI * 80 * b) * Math.exp(-b * 60) * 0.8 : 0; };
        Map<String, Path> m = new LinkedHashMap<>();
        m.put("Vocals", wav(d.resolve("v.wav"), 20, true, tune, tune)); m.put("Bass", wav(d.resolve("b.wav"), 20, false, bass, bass));
        m.put("Drums", wav(d.resolve("d.wav"), 20, true, clicks, clicks)); m.put("Other", wav(d.resolve("o.wav"), 20, true, tune, t -> -tune.at(t)));
        m.put("Piano", wav(d.resolve("p.wav"), 20, true, silent, silent));
        Measure q = Measure.of(m, () -> false);
        Measure.Part v = q.parts.get("Vocals"), b = q.parts.get("Bass"), r = q.parts.get("Drums"), o = q.parts.get("Other"), p = q.parts.get("Piano");
        check("length " + q.pairs, q.pairs == 882000);
        check("loudness of a sine at half scale is -9 dB: " + (mid(v.level) / 2 - 96), Math.abs(mid(v.level) / 2 - 96 + 9) < 0.6);
        check("peak -6 dB: " + (mid(v.peak) / 2 - 96), Math.abs(mid(v.peak) / 2 - 96 + 6) < 0.6);
        double note = mid(v.pitch) / 3 + 20, low = mid(b.pitch) / 3 + 20; check("A4 is note 69: " + note, Math.abs(note - 69) < 0.34); check("A1 is note 33: " + low, Math.abs(low - 33) < 0.34);
        check("sure of it: " + mid(v.sure) / 200, mid(v.sure) > 180 && mid(b.sure) > 180);
        int[] c = new int[12]; for (int i = 0; i < v.notes.n; i++) c[i % 12] += v.notes.at(i); int best = 0; for (int i = 0; i < 12; i++) if (c[i] > c[best]) best = i;
        check("the note is A: " + Arrays.toString(c), best == 9 && c[9] > 5 * (Arrays.stream(c).sum() - c[9] + 1));
        int band = 0; for (int i = 0; i < 24; i++) if (v.tone.at(24 * 5 + i) > v.tone.at(24 * 5 + band)) band = i;
        check("its band has 440 Hz: " + Measure.EDGES[band], Measure.EDGES[band] <= 440 && Measure.EDGES[band + 1] > 440);
        check("that band is as loud as the whole: " + (v.tone.at(24 * 5 + band) / 2.0 - 96), Math.abs(v.tone.at(24 * 5 + band) / 2.0 - 96 + 9) < 1.6);
        List<Double> hits = new ArrayList<>(); for (int i = 2; i < r.hits.n / 3 - 2; i++) { int h = r.hits.at(i * 3); if (h > 60 && h >= r.hits.at(i * 3 - 3) && h > r.hits.at(i * 3 + 3)) hits.add(i * 512 / 44100.0); }
        boolean even = hits.size() >= 38 && hits.size() <= 40; for (int i = 1; i < hits.size(); i++) even &= Math.abs(hits.get(i) - hits.get(i - 1) - 0.5) < 0.013; check(hits.size() + " drum hits, half a second apart", even);
        check("opposite sides are all width: " + (mid(o.side) - mid(o.level)) / 2, mid(o.side) == mid(o.level)); check("the same on both sides has none", mid(v.side) == 0);
        Map<String, Path> off = new LinkedHashMap<>(); off.put("Drums", wav(d.resolve("off.wav"), 20, true, t -> 0.1, t -> 0.1)); Measure.Part z0 = Measure.of(off, () -> false).parts.get("Drums");
        check("a constant offset isn't sound: " + mid(z0.level), mid(z0.level) == 0);
        check("silence is silence", mid(p.level) == 0 && Arrays.stream(new int[]{0, 1, 2}).allMatch(i -> p.hits.at(300 + i) == 0) && p.notes.at(30) == 0);
        // the file
        q.about.put("title", "Prüfung"); byte[] a = q.pack(); Measure u = Measure.unpack(a);
        boolean same = u.pairs == q.pairs && u.parts.keySet().equals(q.parts.keySet()) && "Prüfung".equals(u.about.get("title"));
        for (String k : q.parts.keySet()) { Measure.Part f = q.parts.get(k), g = u.parts.get(k); for (Measure.Bytes[] z : new Measure.Bytes[][]{{f.level, g.level}, {f.tone, g.tone}, {f.hits, g.hits}, {f.notes, g.notes}, {f.pitch, g.pitch}, {f.sure, g.sure}, {f.side, g.side}, {f.peak, g.peak}}) same &= z[0].n == z[1].n && Arrays.equals(Arrays.copyOf(z[0].a, z[0].n), Arrays.copyOf(z[1].a, z[1].n)); }
        check("read back the same, " + a.length + " bytes", same);
        int calm = 0; Random rnd = new Random(1);
        for (int i = 0; i < 400; i++) { byte[] z = i < 200 ? Arrays.copyOf(a, rnd.nextInt(a.length)) : a.clone(); if (i >= 200) z[8 + rnd.nextInt(z.length - 8)] ^= (byte) (1 << rnd.nextInt(8)); try { Measure.unpack(z); if (i >= 200) calm++; } catch (IOException e) { calm++; } }
        check("400 damaged ones do no harm: " + calm, calm == 400);
        // speed, with a song of four minutes
        Random n = new Random(2); Path f = wav(d.resolve("long.wav"), 240, true, t -> n.nextGaussian() * 0.1, t -> n.nextGaussian() * 0.1); Map<String, Path> four = new LinkedHashMap<>(); for (String s : List.of("Vocals", "Drums", "Bass", "Other")) four.put(s, f);
        long t = System.nanoTime(); Measure l = Measure.of(four, () -> false); double s = (System.nanoTime() - t) / 1e9; check(String.format("a song of 4 minutes takes %.1f s, %d KB of noise", s, l.pack().length / 1024), s < 10);
        System.out.println(wrong == 0 ? "ALL FINE" : wrong + " WRONG"); System.exit(wrong == 0 ? 0 : 1);
    }
}
