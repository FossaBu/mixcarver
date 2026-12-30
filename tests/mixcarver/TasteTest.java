package mixcarver;

import mixcarver.Model.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Gets the first seconds of songs and mixes from every site for real, and presses the button in the window. Usage: TasteTest <picture to write> [words]. Run with -Dmixcarver.settings=mixcarver-test */
public final class TasteTest {
    static int bad;
    static synchronized void ok(String what, boolean yes) { if (!yes) bad++; System.out.println((yes ? "ok    " : "WRONG ") + what); }

    /** Seconds of sound, and how loud the loudest moment is. */
    static double[] sound(Path f) throws Exception {
        Process p = new ProcessBuilder(Player.decode(Tools.need("ffmpeg").toString(), f, 0, 44100, 1)).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        byte[] b = p.getInputStream().readAllBytes();
        int top = 0;
        for (int i = 0; i + 1 < b.length; i += 2) top = Math.max(top, Math.abs((short) (b[i] & 255 | b[i + 1] << 8)));
        return new double[]{b.length / 88200.0, top / 32768.0};
    }

    static void one(String site, Item i) throws Exception {
        long t = System.nanoTime();
        Path f = Taste.get(i, () -> false);
        double s = (System.nanoTime() - t) / 1e9;
        double[] d = sound(f);
        ok(String.format("%s: %.1f s to get %.0f s of sound, %d KB, of %s (%.0f s)", site, s, d[0], Files.size(f) / 1000, i.rawTitle, i.duration), d[0] > 25 && d[0] < 31 && d[1] > 0.005);
        t = System.nanoTime();
        ok("  the second time it is there at once", Taste.get(i, () -> false).equals(f) && System.nanoTime() - t < 50e6);
    }

    public static void main(String[] a) throws Exception {
        String words = a.length > 1 ? a[1] : "jazz mix";
        ExecutorService pool = Executors.newFixedThreadPool(3);
        List<Future<?>> jobs = new ArrayList<>();
        for (Search.In in : Search.all(false)) jobs.add(pool.submit(() -> {
            Source s = YouTube.source(words, false, List.of(in));
            YouTube.load(s);
            List<Item> l = new ArrayList<>(s.items); l.removeIf(i -> i.preview || i.duration < 60); l.sort(Comparator.comparingDouble(i -> i.duration));
            one(in + ", short", l.get(0)); one(in + ", long", l.get(l.size() - 1));
            if (in == Search.In.YOUTUBE) { Item i = l.get(1); YouTube.ensureDetails(i, () -> false); one(in + ", read before", i); ok("  and what was read is kept", YouTube.known(i) != null); }
            return null;
        }));
        jobs.add(pool.submit(() -> { Source s = YouTube.source("https://archive.org/details/JoshWoodward-Ashes"); YouTube.load(s); one("Internet Archive", s.items.get(0)); return null; }));
        for (Future<?> f : jobs) try { f.get(); } catch (ExecutionException e) { ok("failed: " + e.getCause(), false); }
        Item gone = new Item(); gone.id = "zzzzzzzzzzz"; gone.rawTitle = "gone";
        try { Taste.get(gone, () -> false); ok("a song that is gone", false); } catch (java.io.IOException e) { ok("a song that is gone: " + Trouble.of(gone.site(), null, e.getMessage()).why, true); }

        LinksTest.ui(() -> { Theme.start(); LinksTest.app = new App(); LinksTest.app.start(List.of()); });
        App app = LinksTest.app;
        LinksTest.ui(() -> { app.link.setText("https://archive.org/details/JoshWoodward-Ashes"); app.addLink(); });
        Source s = app.current;
        LinksTest.until(() -> !s.loading);
        Item x = s.items.get(1), y = s.items.get(2);
        LinksTest.ui(() -> app.taste(x)); ok("on its way: " + app.itemStatus.getText(), app.tasting(x) == Grid.Play.LOADING && app.tasting(y) == Grid.Play.READY);
        LinksTest.ui(() -> app.taste(y)); ok("another one instead", app.tasting(x) == Grid.Play.READY && app.tasting(y) == Grid.Play.LOADING);
        LinksTest.until(() -> app.tasting(y) != Grid.Play.LOADING);
        ok("plays: " + app.itemStatus.getText(), app.tasting(y) == Grid.Play.PLAYING && app.tasting(x) == Grid.Play.READY && y.checked && app.items.getSelectedRow() == 0);
        LinksTest.ui(() -> app.items.hoverRow = -1);
        LinksTest.shot(app.frame, a[0]);
        LinksTest.ui(() -> app.taste(y)); ok("stops: " + app.itemStatus.getText(), app.tasting(y) == Grid.Play.READY && app.itemStatus.getText().endsWith("songs"));
        LinksTest.ui(() -> { app.taste(y); app.showSource(null); }); Thread.sleep(300); ok("stops with the list", app.tasting(y) == Grid.Play.READY);
        app.prefs.removeNode();
        System.out.println(bad == 0 ? "ALL FINE" : bad + " WRONG");
        System.exit(bad);
    }
}
