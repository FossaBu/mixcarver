package mixcarver;

import mixcarver.Model.*;
import java.nio.file.*;
import java.util.*;

/** Live: takes one track out of a pasted list, skips it the second time, then cancels a download. OneTrack <outDir> <videoId> */
public final class OneTrack {
    public static void main(String[] a) throws Exception {
        Source s = YouTube.source("https://youtu.be/" + a[1]);
        YouTube.load(s);
        Item it = s.items.get(0);
        it.lists.put("Pasted", new ArrayList<>(Timestamps.parse("0:00 A - Start\n1:00 B: \"x\" = é日本 - Mid; #1\n1:30 C - End", it.duration, "Ch")));
        it.use = "Pasted"; it.cutChoice = true;
        it.marks().get(0).on = false; it.marks().get(2).on = false;
        Exporter.Options o = new Exporter.Options();
        o.outDir = Paths.get(a[0]); o.format = Exporter.Format.MP3_V0;
        System.out.println(Exporter.export(s, it, null, o, new HashSet<>(), System.out::println, (x, y) -> { }, () -> false));
        long t = System.nanoTime();
        Exporter.export(s, it, null, o, new HashSet<>(), System.out::println, (x, y) -> { }, () -> false);
        System.out.printf("second run %.2fs%n", (System.nanoTime() - t) / 1e9);
        o.skip = false;
        long c = System.nanoTime();
        try { Exporter.export(s, it, null, o, new HashSet<>(), System.out::println, (x, y) -> { }, () -> System.nanoTime() - c > 3e9); System.out.println("NOT CANCELLED"); }
        catch (InterruptedException e) { System.out.printf("cancelled after %.1fs%n", (System.nanoTime() - c) / 1e9); }
        System.exit(0);
    }
}
