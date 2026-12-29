package mixcarver;

import mixcarver.Model.*;
import java.nio.file.*;
import java.util.*;

/** Saves a steady tone with fades in every format and measures how loud it is along the way. Usage: FadeTest <empty folder> */
public final class FadeTest {
    static double[] loud(Path f) throws Exception { // for each tenth of a second, against the tone itself
        Path raw = Files.createTempFile("tone", ".raw");
        try {
            FileTest.ff("-i", f.toString(), "-map", "0:a:0", "-ac", "1", "-ar", "44100", "-f", "s16le", raw.toString());
            byte[] b = Files.readAllBytes(raw);
            double[] out = new double[b.length / 8820];
            for (int i = 0; i < out.length; i++) { double s = 0; for (int k = 0; k < 4410; k++) { int p = (i * 4410 + k) * 2, v = (short) (b[p] & 255 | b[p + 1] << 8); s += (double) v * v; } out[i] = Math.sqrt(s / 4410) / (0.4 * 32768 / Math.sqrt(2)); }
            return out;
        } finally { Files.delete(raw); }
    }

    public static void main(String[] a) throws Exception {
        Path dir = Files.createDirectories(Paths.get(a[0]));
        for (String[] k : new String[][]{{"mp3", "libmp3lame"}, {"m4a", "aac"}, {"flac", "flac"}, {"ogg", "libvorbis"}, {"opus", "libopus"}, {"wav", "pcm_s16le"}}) for (var f : k[0].equals("flac") ? Exporter.Format.values() : new Exporter.Format[]{Exporter.Format.SAME}) {
            Path src = dir.resolve("tone." + k[0]);
            FileTest.ff("-f", "lavfi", "-i", "aevalsrc='0.4*sin(2*PI*440*t)':s=44100:d=31.3", "-c:a", k[1], src.toString());
            Item it = FileTest.read(src);
            Mark x = new Mark(0, "A", "1"), y = new Mark(10, "B", "2"), z = new Mark(20, "C", "3"), n = new Mark(24, "D", "4"), e = new Mark(26, "E", "5");
            x.fadeIn = 2; y.fadeIn = 2; y.fadeOut = 3; e.fadeOut = 4; z.fadeIn = 6; z.fadeOut = 2; // z is only 4 seconds long, so 3 and 1
            it.lists.put("x", List.of(x, y, z, n, e)); it.use = "x"; it.cutChoice = true;
            it.duration = 32; // what a site says is rounded, so it must not be believed
            Exporter.Options o = new Exporter.Options();
            o.outDir = dir.resolve(k[0] + "-" + f); o.format = f; o.full = true;
            var out = Exporter.export(Source.files(), it, null, o, new HashSet<>(), l -> { }, (p, q) -> { }, () -> false);
            double[][] want = {{2, 0, 10}, {2, 3, 10}, {3, 1, 4}, {0, 0, 2}, {0, 4, 5.3}};
            for (int i = 0; i < 5; i++) {
                double[] l = loud(out.get(i).file());
                double worst = 0;
                for (int t = 1; t < want[i][2] * 10 - 2; t++) { double s = t / 10.0 + 0.05, g = Math.min(1, Math.min(want[i][0] > 0 ? s / want[i][0] : 1, want[i][1] > 0 ? (want[i][2] - s) / want[i][1] : 1)); worst = Math.max(worst, Math.abs(l[t] - g)); }
                FileTest.check(k[0] + " " + f.name() + " #" + (i + 1) + " loudness", worst < 0.07, worst);
                FileTest.check(k[0] + " " + f.name() + " #" + (i + 1) + " length", Math.abs(l.length / 10.0 - want[i][2]) < 0.25, l.length);
            }
            try (var st = Files.walk(o.outDir)) { double[] l = loud(st.filter(p -> p.getFileName().toString().matches("tone\\.\\w+") && !p.toString().endsWith("cue")).findFirst().orElseThrow()); FileTest.check(k[0] + " the whole mix has no fades", l[1] > 0.9 && l[100] > 0.9 && l[195] > 0.9, l[1]); }
        }
        System.out.println(FileTest.bad == 0 ? "Fade test passed." : FileTest.bad + " FAILED");
        System.exit(0);
    }
}
