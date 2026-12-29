package mixcarver;

import mixcarver.Model.*;
import java.nio.file.*;
import java.util.*;

/** Real downloads from the command line: Live <outDir> <format> <maxItems> <link or search>. */
public final class Live {
    public static void main(String[] a) throws Exception {
        long t = System.nanoTime();
        Source s = YouTube.source(a[3]);
        YouTube.load(s);
        System.out.printf("%s | playlist=%b album=%b items=%d (%.1fs)%n", s.title, s.playlist, s.album, s.items.size(), (System.nanoTime() - t) / 1e9);
        for (Item i : s.items.subList(0, Math.min(5, s.items.size()))) System.out.println("   " + i.index + " " + i.id + " " + i.artist + " / " + i.title + " / " + i.duration + " checked=" + i.checked);
        Exporter.Options o = new Exporter.Options();
        o.outDir = Paths.get(a[0]); o.format = Exporter.Format.valueOf(a[1]); o.full = true;
        Set<Path> used = new HashSet<>();
        int n = Integer.parseInt(a[2]);
        for (Item i : s.items) {
            if (n-- <= 0) break;
            YouTube.ensureDetails(i, () -> false);
            System.out.println(i.artist + " / " + i.title + " / " + i.album + " / " + i.year + " lists=" + i.lists.keySet() + " use=" + i.use + " n=" + i.marks().size() + " cut=" + i.cut());
            for (Mark m : i.marks().subList(0, Math.min(4, i.marks().size()))) System.out.println("      " + Exporter.hms(m.start) + " " + m.display());
            for (Exporter.Saved p : Exporter.export(s, i, null, o, used, System.out::println, (x, y) -> { }, () -> false)) System.out.println("    -> " + p.file().getFileName());
        }
        System.out.printf("total %.1fs%n", (System.nanoTime() - t) / 1e9);
        System.exit(0);
    }
}
