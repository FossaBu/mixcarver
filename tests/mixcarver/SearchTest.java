package mixcarver;

import mixcarver.Model.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Searches every site for real, reads a result of each and saves a short one. Needs an internet connection: SearchTest <words> */
public final class SearchTest {
    static int bad;
    static synchronized void ok(String what, boolean yes) { if (!yes) bad++; System.out.println((yes ? "ok    " : "WRONG ") + what); }

    static Source search(boolean lists, List<Search.In> in, String words) throws Exception {
        Source s = YouTube.source(words, lists, in);
        long t = System.nanoTime();
        YouTube.load(s);
        List<String> first = new ArrayList<>();
        for (Item i : s.items.subList(0, Math.min(3, s.items.size()))) first.add(i.site().name() + ": " + i.artist + " - " + i.title + " (" + (int) i.duration + " s" + (i.preview ? ", preview" : "") + ")");
        for (Found f : s.found.subList(0, Math.min(3, s.found.size()))) first.add(f.title() + " / " + f.about());
        System.out.printf("      %s %s: %d in %.1f s%s%n         %s%n", lists ? "lists" : "songs", in, s.items.size() + s.found.size(), (System.nanoTime() - t) / 1e9, s.missed == null ? "" : ", " + s.missed, String.join("\n         ", first));
        return s;
    }

    static void rules() throws Exception {
        ok("all sites at first", Search.on(false, "").size() == 4 && Search.on(true, "").size() == 2 && Search.label(false, "").equals("All sites"));
        String off = Search.flip(Search.In.YOUTUBE, false, "");
        ok("one off: " + off, !Search.on(false, off).contains(Search.In.YOUTUBE) && Search.label(false, off).equals("3 sites"));
        off = Search.flip(Search.In.MIXCLOUD, false, Search.flip(Search.In.SOUNDCLOUD, false, off));
        ok("one left: " + Search.label(false, off), Search.label(false, off).equals("HearThis.at"));
        ok("the last one stays on", Search.flip(Search.In.HEARTHIS, false, off).equals(off));
        ok("and back on", Search.flip(Search.In.YOUTUBE, false, off).equals("SOUNDCLOUD,MIXCLOUD"));
        Search.Query q = new Search.Query(true, List.of(Search.In.YOUTUBE, Search.In.ARCHIVE), "a: b, 50% & ü?");
        ok("kept as an address", Search.of(q.url()).equals(q));
        ok("searches of older versions", Search.of("ytsearch20:some: words").equals(new Search.Query(false, List.of(Search.In.YOUTUBE), "some: words")));
        ok("links are not searches", Search.of("https://soundcloud.com/a:b:c:d") == null && !YouTube.source("https://www.mixcloud.com/a/b/", false, Search.all(false)).search);
    }

    public static void main(String[] a) throws Exception {
        rules();
        ExecutorService pool = Executors.newFixedThreadPool(3);
        List<Future<?>> jobs = new ArrayList<>();
        for (Search.In in : Search.In.values()) for (boolean lists : new boolean[]{false, true}) if (in.has(lists)) jobs.add(pool.submit(() -> {
            Source s = search(lists, List.of(in), a[0]);
            if (lists) {
                ok(in + " lists", s.items.isEmpty() && s.found.size() > 3);
                if (in == Search.In.ARCHIVE) for (Found f : s.found.subList(0, 3)) { Source r = YouTube.source(f.url()); YouTube.load(r); ok("recording opens: " + r.title + ", " + r.items.size() + " songs", !r.items.isEmpty()); }
                return null;
            }
            ok(in + " songs", s.found.isEmpty() && s.items.size() > 3 && s.items.stream().allMatch(i -> i.site().name().equals(in.label) && !i.checked && i.index > 0 && i.duration > 0));
            Item i = null;
            double before = 0;
            for (Item x : s.items.stream().filter(x -> !x.preview && x.duration > 40).sorted(Comparator.comparingDouble(x -> x.duration)).limit(4).toList()) { // some are copy-protected, which only shows now
                i = x; before = x.duration;
                YouTube.ensureDetails(x, () -> false);
                if (!x.locked) break;
                System.out.println("      locked: " + x.title);
            }
            ok(in + " read: " + i.artist + " - " + i.title + ", " + i.marks().size() + " timestamps", i.detailed && Math.abs(i.duration - before) < 5 && !i.locked);
            byte[] pic = YouTube.small(i);
            ok(in + " picture", pic != null && pic.length > 500);
            if (in == Search.In.SOUNDCLOUD && i.duration < 600) {
                Path dir = Files.createTempDirectory("mixcarver-search-");
                try {
                    Exporter.Options o = new Exporter.Options(); o.outDir = dir; o.format = Exporter.Format.SAME;
                    Path f = Exporter.export(s, i, null, o, new HashSet<>(), x -> { }, (m, d) -> { }, () -> false).get(0).file();
                    ok("saved as " + dir.relativize(f), Files.size(f) > 100000 && f.getParent().equals(dir.resolve("Singles")));
                } finally { Exporter.deleteTree(dir); }
            }
            return null;
        }));
        for (Future<?> f : jobs) try { f.get(); } catch (ExecutionException e) { ok("failed: " + e.getCause(), false); }
        Source s = search(false, Search.all(false), a[0]);
        ok("mixed: the first four are from four sites", s.mixed() && s.missed == null && s.items.stream().limit(4).map(i -> i.site().name()).distinct().count() == 4);
        search(true, Search.all(true), a[0]);
        try { search(false, List.of(Search.In.HEARTHIS), "qzxwvkjhgq"); ok("nothing found", false); } catch (Trouble t) { ok("nothing found: " + t.title, t.title.equals("Nothing found")); }
        pool.shutdown();
        System.out.println(bad == 0 ? "ALL FINE" : bad + " WRONG");
        System.exit(bad);
    }
}
