package mixcarver;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;

/** On a Mac, with real downloads: every helper program starts, a song is split on the graphics chip, and the windows are drawn. Usage: MacTest shotsDir [look] */
public final class MacTest {
    static void ok(String what, boolean b) { System.out.println((b ? "ok    " : "FAIL  ") + what); if (!b) bad++; }
    static int bad;

    public static void main(String[] a) throws Exception {
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> { e.printStackTrace(); System.exit(1); }); // the open windows would keep it running
        Path shots = Files.createDirectories(Path.of(a[0]));
        for (boolean dark : new boolean[]{true, false}) look(shots, dark);
        try (AutoCloseable w = Os.awake()) { Thread.sleep(700); ok("the Mac is kept awake", ProcessHandle.current().children().anyMatch(p -> p.info().command().orElse("").endsWith("caffeinate"))); }
        Thread.sleep(700); ok("and may sleep again", ProcessHandle.current().children().noneMatch(p -> p.info().command().orElse("").endsWith("caffeinate")));
        ok("name for phones: " + Phones.name(), !Phones.name().isBlank() && !Phones.name().contains(".local"));
        if (a.length > 1) System.exit(bad);
        for (String n : List.of("yt-dlp", "ffmpeg", "deno", "uv")) {
            if (Tools.find(n) == null || !Tools.find(n).startsWith(Tools.OWN)) Tools.install(n, (s, p) -> { });
            List<String> out = Collections.synchronizedList(new ArrayList<>());
            Tools.run(List.of(Tools.OWN.resolve(n).toString(), n.equals("ffmpeg") ? "-version" : "--version"), out::add, () -> false);
            ok(n + " " + out.get(0), true);
        }
        System.out.println("chip  " + Stems.card());
        Stems.install((s, p) -> { if (p < 0) System.out.println("      " + s); }, () -> false);
        ok("stems installed: " + Stems.version(), Stems.installed());
        String trouble = Stems.test(() -> false);
        System.out.println("metal " + (trouble == null ? "works" : "not here: " + trouble)); // a rented Mac in a data centre may not offer it
        if (trouble != null) Stems.processorOnly = true;
        Stems.Card card = Stems.card();
        System.out.println("speed " + Stems.measure(card, () -> false));

        Path dir = Files.createTempDirectory("mixcarver-mactest"), song = dir.resolve("Tone.flac");
        // Half a minute of real music, because engines guess differently about what a test tone is: "Bags of Water" by Josh Woodward, CC BY 3.0, from the Internet Archive.
        Tools.run(List.of(Tools.need("yt-dlp").toString(), "--playlist-items", "1", "-f", "bestaudio/best", "-o", dir.resolve("whole").toString(), "https://archive.org/details/jamendo-130638"), l -> { }, () -> false);
        Tools.run(List.of(Tools.need("ffmpeg").toString(), "-loglevel", "error", "-y", "-ss", "60", "-t", "30", "-i", dir.resolve("whole").toString(), "-map", "0:a:0", "-ar", "44100", "-ac", "2", song.toString()), l -> { }, () -> false);
        Files.copy(dir.resolve("whole"), Tools.HOME.resolve("song"), StandardCopyOption.REPLACE_EXISTING); // for LibraryTest
        float[] mix = sound(song);
        Map<String, float[]> first = null;
        Map<String, Double> usual = new HashMap<>(); // the standard engine against itself: it starts at random places, so no two runs are the same
        for (int run = 0; run < 4; run++) {
            boolean fast = run >= 2;
            String who = run == 3 ? "demucs-mlx gently" : fast ? "demucs-mlx" : run == 1 ? "demucs again" : "demucs";
            if (run == 3) { System.out.println("      gentle was " + Mlx.gentle); Mlx.gentle = true; }
            if (run == 2) {
                Mlx.install(s -> System.out.println("      " + s), () -> false);
                ok("demucs-mlx installed", Mlx.installed());
                Stems.processorOnly = false; Mlx.chosen = true;
                ok("demucs-mlx is used", Mlx.use(Stems.card()));
                Stems.Speed fresh = Stems.speed(Stems.card()), later = Stems.measure(Stems.card(), () -> false);
                System.out.println("speed " + fresh + " then " + later);
                ok("the download doesn't count as time", fresh.start() < later.start() * 3 + 10);
                box(shots);
            }
            for (Stems.Kind k : new Stems.Kind[]{Stems.Kind.FOUR, Stems.Kind.VOCALS}) {
                if (run % 2 == 1 && k != Stems.Kind.FOUR) continue;
                long began = System.nanoTime();
                Path d = Files.createDirectories(dir.resolve(who + k)), copy = Files.copy(song, d.resolve("Tone.flac"));
                List<String> said = new ArrayList<>();
                List<Double> steps = Collections.synchronizedList(new ArrayList<>());
                int n = Stems.split(List.of(new Stems.Job(copy, Stems.Recipe.all(k, k == Stems.Kind.VOCALS ? Stems.Quality.HIGH : Stems.Quality.NORMAL, Stems.Format.FLAC), Stems.Folders.ONE, null)), false, c -> Stems.Choice.REPLACE,
                        l -> { said.add(l); System.out.println("     " + l); }, (s, p) -> { if (p >= 0) steps.add(p); }, () -> false);
                ok(who + " split into " + k + " in " + (System.nanoTime() - began) / 1_000_000_000 + " s", n == 1);
                ok(who + " did it itself", said.stream().noneMatch(l -> l.contains("instead")) || !fast && trouble != null);
                boolean up = !steps.isEmpty(); for (int j = 1; j < steps.size(); j++) up &= steps.get(j) >= steps.get(j - 1) || said.stream().anyMatch(l -> l.contains("smaller steps"));
                ok(who + " progress only goes up " + steps, up);
                Map<String, float[]> parts = new TreeMap<>();
                for (String p : k.parts) parts.put(p, sound(d.resolve("Stems").resolve("Tone (" + p + ").flac")));
                float[] sum = new float[mix.length];
                for (float[] p : parts.values()) for (int j = 0; j < Math.min(sum.length, p.length); j++) sum[j] += p[j];
                System.out.printf(Locale.ROOT, "      %s: the parts together differ from the song by %.0f dB%n", who, off(mix, sum));
                ok(who + " parts add up", off(mix, sum) < -15 && parts.values().stream().allMatch(p -> Math.abs(p.length - mix.length) < 9000));
                if (k == Stems.Kind.FOUR) {
                    if (run == 0) first = parts;
                    else for (String p : k.parts) {
                        double o = off(first.get(p), parts.get(p));
                        System.out.printf(Locale.ROOT, "      %s: %s differs from the first run by %.1f dB%n", p, who, o);
                        if (run == 1) usual.put(p, o); else ok(p + " as close as the standard engine is to itself", o < usual.get(p) + 4);
                    }
                }
            }
        }
        Exporter.deleteTree(dir);
        System.out.println(bad == 0 ? "ALL FINE" : bad + " FAILED");
        System.exit(bad);
    }

    static float[] sound(Path f) throws Exception {
        Path raw = Files.createTempFile("mactest", ".raw");
        try {
            Tools.run(List.of(Tools.need("ffmpeg").toString(), "-loglevel", "error", "-y", "-i", f.toString(), "-ac", "2", "-ar", "44100", "-f", "f32le", raw.toString()), l -> { }, () -> false);
            float[] x = new float[(int) (Files.size(raw) / 4)];
            java.nio.ByteBuffer.wrap(Files.readAllBytes(raw)).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(x);
            return x;
        } finally { Files.delete(raw); }
    }

    /** How big the difference is next to the sound itself. */
    static double off(float[] a, float[] b) {
        double s = 1e-12, d = 1e-12;
        for (int i = 0; i < Math.min(a.length, b.length); i++) { s += a[i] * a[i]; d += (a[i] - b[i]) * (a[i] - b[i]); }
        return 10 * Math.log10(d / s);
    }

    /** A picture of the box where the engine is chosen. */
    static void box(Path shots) throws Exception {
        Theme.prefs().putBoolean("mlx", true);
        App[] app = {null};
        SwingUtilities.invokeAndWait(() -> { app[0] = new App(); app[0].start(List.of()); });
        Thread.sleep(4000);
        SwingUtilities.invokeLater(() -> { JButton b = button(app[0].frame); if (b != null) b.doClick(); });
        Thread.sleep(3000);
        SwingUtilities.invokeAndWait(() -> {
            boolean seen = false;
            for (Window w : Window.getWindows()) if (w instanceof JDialog d && d.isShowing()) {
                BufferedImage b = new BufferedImage(d.getContentPane().getWidth() * 2, d.getContentPane().getHeight() * 2, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = b.createGraphics(); g.scale(2, 2); d.getContentPane().printAll(g); g.dispose();
                try { ImageIO.write(b, "png", shots.resolve("engine.png").toFile()); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
                d.dispose(); seen = true;
            }
            ok("engine box", seen);
            app[0].frame.dispose();
        });
    }

    static JButton button(Container c) {
        for (Component x : c.getComponents()) {
            if (x instanceof JButton b && b.getText() != null && b.getText().startsWith("Runs on:")) return b;
            if (x instanceof Container k) { JButton b = button(k); if (b != null) return b; }
        }
        return null;
    }

    static void look(Path shots, boolean dark) throws Exception {
        System.setProperty("mixcarver.queue", Files.createTempDirectory("mixcarver-queue").toString()); // the window before this one still has its own open
        Theme.prefs().putBoolean("dark", dark);
        Os.start(dark); Theme.start();
        App[] app = {null};
        SwingUtilities.invokeAndWait(() -> { app[0] = new App(); app[0].start(List.of()); });
        Thread.sleep(2500);
        SwingUtilities.invokeAndWait(() -> {
            Container c = app[0].frame.getContentPane();
            BufferedImage b = new BufferedImage(c.getWidth() * 2, c.getHeight() * 2, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = b.createGraphics();
            g.scale(2, 2); c.printAll(g); g.dispose();
            try { ImageIO.write(b, "png", shots.resolve("window-" + (dark ? "dark" : "light") + ".png").toFile()); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
            ok("window " + c.getSize(), c.getWidth() > 1000);
            app[0].showQueue();
            Container q = app[0].queueBox.getContentPane(); BufferedImage k = new BufferedImage(q.getWidth() * 2, q.getHeight() * 2, BufferedImage.TYPE_INT_RGB);
            Graphics2D h = k.createGraphics(); h.scale(2, 2); q.printAll(h); h.dispose();
            try { ImageIO.write(k, "png", shots.resolve("queue-" + (dark ? "dark" : "light") + ".png").toFile()); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
            app[0].queueBox.dispose(); app[0].frame.dispose();
        });
    }
}
