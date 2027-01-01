package mixcarver;

import mixcarver.Model.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Makes drum loops from the tutorial's beat the way a person does, near a hit, snap, cut, short fades, and measures whether they are as good as those in a sample pack.
 * Argument: an empty folder, which keeps the loops to listen to.
 */
public final class LoopTest {
    static final int RATE = 44100;
    static final double BAR = Practice.LOOP / Practice.BARS;
    static int wrong;
    static void check(String what, boolean ok, String info) { System.out.println((ok ? "ok    " : "WRONG ") + what + "  " + info); if (!ok) wrong++; }
    static String f(String s, Object... a) { return String.format(Locale.ROOT, s, a); }
    static double db(double x) { return 20 * Math.log10(Math.max(1e-9, x)); }

    static double[][] read(Path p) throws Exception {
        Process x = new ProcessBuilder(Tools.need("ffmpeg").toString(), "-v", "error", "-i", p.toString(), "-f", "f32le", "-ac", "2", "-ar", "" + RATE, "pipe:1").redirectError(ProcessBuilder.Redirect.DISCARD).start();
        byte[] b = x.getInputStream().readAllBytes();
        var d = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
        double[][] v = new double[2][b.length / 8];
        for (int i = 0; i < v[0].length; i++) { v[0][i] = d.get(); v[1][i] = d.get(); }
        return v;
    }
    static double rms(double[] x, int a, int z) { double s = 0; for (int i = Math.max(0, a); i < Math.min(z, x.length); i++) s += x[i] * x[i]; return Math.sqrt(s / Math.max(1, z - a)); }
    static double peak(double[] x, int a, int z) { double s = 0; for (int i = Math.max(0, a); i < Math.min(z, x.length); i++) s = Math.max(s, Math.abs(x[i])); return s; }
    /** How much is in a range of pitch, by comparing filtered loudness. */
    static double band(double[] x, double lo, double hi) {
        double[] y = x.clone();
        for (int k = 0; k < 2; k++) { double a = Math.exp(-2 * Math.PI * lo / RATE), b = 1 - Math.exp(-2 * Math.PI * hi / RATE), h = 0, px = 0, l = 0; for (int i = 0; i < y.length; i++) { h = a * (h + y[i] - px); px = y[i]; l += b * (h - l); y[i] = l; } }
        return rms(y, 0, y.length);
    }

    static void loop(String name, Path file, int bars) throws Exception {
        double[][] x = read(file);
        double[] m = new double[x[0].length]; for (int i = 0; i < m.length; i++) m[i] = (x[0][i] + x[1][i]) / 2;
        int n = m.length; double want = bars * BAR;
        check(name + " is " + bars + " bars long, as close as a person plays", Math.abs(n / (double) RATE - want) < 0.003, f("%.4f s, off by %.2f ms", n / (double) RATE, (n / (double) RATE - want) * 1000));
        double p = Math.max(peak(x[0], 0, n), peak(x[1], 0, n)), first = 0; int at = 0;
        for (int i = 0; i < RATE / 5; i++) first = Math.max(first, Math.abs(m[i]));
        while (Math.abs(m[at]) < first * 0.25) at++;
        check(name + " hits at once", at < 0.005 * RATE, f("the first hit is there after %.2f ms", at * 1000.0 / RATE));
        check(name + " starts and ends silent", Math.abs(m[0]) < 0.004 && Math.abs(m[n - 1]) < 0.004, f("%.5f, %.5f", m[0], m[n - 1]));
        check(name + " is loud enough, and not clipped", db(p) > -4 && db(p) < -0.2, f("peak %.1f dB, average %.1f dB, %.1f dB between them", db(p), db(rms(m, 0, n)), db(p) - db(rms(m, 0, n))));
        // round the corner: the biggest jump between two values there, next to the biggest ones in the loop itself
        double[] two = new double[2 * n]; System.arraycopy(m, 0, two, 0, n); System.arraycopy(m, 0, two, n, n);
        double seam = 0, usual = 0;
        for (int i = n - 30; i < n + 30; i++) seam = Math.max(seam, Math.abs(two[i] - two[i - 1]));
        for (int i = 1; i < n; i++) usual = Math.max(usual, Math.abs(m[i] - m[i - 1]));
        check(name + " doesn't click when it repeats", seam < usual * 0.5, f("step %.3f, the sharpest hit has %.3f", seam, usual));
        // what the cut leaves of the hit before it: a real drummer's loop has some too, but it mustn't be as loud as a hit of its own
        double before = db(rms(m, n - RATE / 50, n - RATE / 200)), inner = 0; for (int b = 1; b < bars; b++) inner += db(rms(m, (int) (b * BAR * RATE) - RATE / 50, (int) (b * BAR * RATE) - RATE / 200)) / (bars - 1);
        check(name + " leads into its start like inside", before < db(p) - 14, f("%.0f dB before the corner, %.0f dB before the other bars", before, inner));
        // the beat against the corner: the start of every bar has to be as strong as the first one
        double low = band(m, 40, 120), mid = band(m, 200, 2000), high = band(m, 5000, 16000);
        check(name + " has lows, mids and highs", Math.abs(db(low) - db(mid)) < 14 && db(high) > db(low) - 26, f("%.0f, %.0f, %.0f dB", db(low), db(mid), db(high)));
        check(name + " sits in the middle", Math.abs(db(rms(x[0], 0, n)) - db(rms(x[1], 0, n))) < 1.5, f("%.1f dB", db(rms(x[0], 0, n)) - db(rms(x[1], 0, n))));
    }

    public static void main(String[] a) throws Exception {
        Path dir = Files.createDirectories(Path.of(a[0]));
        long t = System.nanoTime(); Practice.make(); System.out.println(f("made in %.1f s", (System.nanoTime() - t) / 1e9));
        Path drums = dir.resolve("Practice beat (Drums).flac");
        Tools.run(List.of(Tools.need("ffmpeg").toString(), "-v", "error", "-y", "-i", Practice.part("drums").toString(), "-metadata", "title=Practice beat (Drums)", "-metadata", "artist=Mixcarver", drums.toString()), l -> { }, () -> false);
        String ff = Tools.need("ffmpeg").toString();
        double[] want = {Practice.LEAD, Practice.LEAD + Practice.LOOP, Practice.LEAD + 2 * Practice.LOOP};
        int good = 0, all = 0; double worst = 0;
        for (double w : want) for (double by = -0.06; by <= 0.0601; by += 0.01) { double h = Hit.near(ff, drums, w + by); all++; if (Math.abs(h - w) < 0.002) good++; else System.out.println(f("      from %.2f it goes to %.4f", w + by, h)); if (Math.abs(h - w) < 0.002) worst = Math.max(worst, Math.abs(h - w)); }
        check("snapping finds the first beat from nearby", good == all, good + " of " + all + f(", at most %.2f ms off", worst * 1000));
        double[][] tries = {{0.03, 0.03, 0.03}, {0.05, -0.05, 0.02}, {-0.05, 0.05, -0.03}};
        for (int k = 0; k < tries.length; k++) for (Exporter.Format format : k == 0 ? new Exporter.Format[]{Exporter.Format.WAV, Exporter.Format.SAME} : new Exporter.Format[]{Exporter.Format.WAV}) {
            Item it = new Item(drums); Media.read(it, () -> false);
            List<Mark> l = new ArrayList<>(List.of(new Mark(0, "Mixcarver", "Start")));
            for (int i = 0; i < 3; i++) { Mark m = new Mark(Math.round(Hit.near(ff, drums, want[i] + tries[k][i]) * 10000) / 10000.0, "Mixcarver", i == 0 ? "Dusty break" : i == 1 ? "Loose break" : "Rest"); m.fadeIn = 0.002; m.fadeOut = 0.005; m.bars = i < 2 ? 4 : 0; m.on = i < 2; l.add(m); }
            l.get(0).on = false; it.lists.put("By hand", l); it.use = "By hand"; it.cutChoice = true;
            Exporter.Options o = new Exporter.Options(); o.outDir = dir; o.format = format; o.pack = "try " + (k + 1) + " " + format.name(); o.skip = false;
            Source s = Source.files(); s.items = new ArrayList<>(List.of(it));
            List<Exporter.Saved> f = Exporter.export(s, it, null, o, new HashSet<>(), x -> { }, (x, y) -> { }, () -> false);
            check("two loops, named with their tempo", f.size() == 2 && f.stream().allMatch(x -> x.file().getFileName().toString().contains("86 BPM 4 bars")), f.stream().map(x -> x.file().getFileName().toString()).toList().toString());
            for (Exporter.Saved x : f) loop("try " + (k + 1) + " " + x.mark().title + " " + format.name(), x.file(), 4);
        }
        System.out.println(wrong == 0 ? "ALL FINE" : wrong + " WRONG"); System.exit(wrong);
    }
}
