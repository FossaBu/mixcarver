package mixcarver;

import mixcarver.Model.*;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** The queue: what it keeps, what survives a crash, and that it does what was chosen. Makes its own sound files; stems are only pretended. Argument: an empty folder. */
public final class QueueTest {
    static int wrong;
    static void check(String what, boolean ok) { System.out.println((ok ? "ok    " : "WRONG ") + what); if (!ok) wrong++; }
    static Path dir, music, out;

    static class Fake implements QueueRun.Host {
        final List<String> log = Collections.synchronizedList(new ArrayList<>());
        final List<Integer> groups = new ArrayList<>();
        volatile boolean stop; boolean fail; Runnable before = () -> { };
        public void log(String s) { log.add(s); }
        public void status(String t, double p) { }
        public BooleanSupplier cancel() { return () -> stop; }
        public void split(List<Stems.Job> jobs, boolean skip) throws IOException {
            before.run();
            if (stop) return;
            groups.add(jobs.size());
            if (fail) throw new IOException("The card is on fire.");
            for (Stems.Job j : jobs) {
                for (String p : j.recipe().parts()) Files.createDirectories(j.home(p));
                List<String> notes = new ArrayList<>();
                Path n = j.home("Vocals").resolve("stems.txt");
                if (Files.exists(n)) notes.addAll(Files.readAllLines(n));
                for (String p : j.recipe().parts()) { Files.writeString(j.home(p).resolve(j.file(p)), "x"); notes.add(j.file(p) + " = " + j.recipe().made()); }
                Files.write(n, notes);
            }
        }
    }

    static Path tone(String name, int seconds) throws Exception {
        Path p = music.resolve(name);
        if (!Files.exists(p)) FileTest.ff("-f", "lavfi", "-i", "sine=300:d=" + seconds, p.toString());
        return p;
    }
    static Item file(Path p) throws Exception { Item i = new Item(p); Media.read(i, () -> false); i.detailed = true; return i; }
    static Source files(List<Item> l) { Source s = Source.files(); s.items = new ArrayList<>(l); return s; }
    static Exporter.Options options() { Exporter.Options o = new Exporter.Options(); o.outDir = out; o.format = Exporter.Format.MP3_V0; o.art = Cover.Mode.NONE; return o; }
    static void add(Queue q, Source s, List<Item> l, Exporter.Options o, Collection<Queue.Entry> replace) throws IOException { q.add(s, l, Map.of(), QueueRun.text(o), o.outDir.toString(), i -> QueueRun.describe(i, o), replace); }
    static Stems.Recipe recipe() { return new Stems.Recipe(Stems.Kind.VOCALS, Stems.Kind.VOCALS.parts, Stems.Quality.NORMAL, Stems.Format.FLAC); }
    static Queue open(String name) throws IOException { return Queue.open(dir.resolve(name)); }
    static List<String> saved() throws IOException { try (var s = Files.walk(out)) { return s.filter(Files::isRegularFile).map(p -> out.relativize(p).toString().replace('\\', '/')).filter(x -> !x.contains("Stems/")).sorted().toList(); } }

    public static void main(String[] a) throws Exception {
        dir = Path.of(a[0]); music = Files.createDirectories(dir.resolve("music")); out = Files.createDirectories(dir.resolve("out"));
        if (a.length > 1) { crash(); return; }
        Item mix = file(tone("mix.mp3", 60)), one = file(tone("one.mp3", 4)), two = file(tone("two.mp3", 5));
        mix.artist = "Host"; mix.title = "Big mix"; mix.album = "Big mix";
        mix.lists.put("By hand", new ArrayList<>(List.of(new Mark(0, "A", "First"), new Mark(20, "B", "Second"), new Mark(40, "C", "Third")))); mix.use = "By hand"; mix.cutChoice = true;
        mix.marks().get(1).on = false; mix.marks().get(0).bars = 8; mix.marks().get(2).fadeOut = 2; mix.marks().get(2).stems.on = true; mix.marks().get(2).stems.recipe = recipe();
        mix.cover.pick = Cover.Pick.CUSTOM; mix.cover.custom = new byte[]{1, 2, 3};
        one.artist = "One"; one.title = "Song"; two.artist = "Two"; two.title = "Song";

        // what is kept
        Queue q = open("a");
        Exporter.Options o = options();
        add(q, files(List.of(mix, one)), List.of(mix, one), o, List.of());
        mix.title = "Changed later"; mix.marks().get(0).title = "Changed later"; mix.marks().get(1).on = true; o.format = Exporter.Format.FLAC;
        check("a second window can't use it", open("a") == null);
        q.close(); q = open("a");
        check("what it says: " + q.all().get(0).name + " | " + q.all().get(0).what, q.all().get(0).what.equals("Cut into 2 tracks · MP3 V0 · stems of 1: Vocals + instrumental") && q.open() == 2);
        Item back = q.item(q.all().get(0));
        Media.read(back, () -> false); back.detailed = true; q.pictures.reapply(back);
        check("as it was when added", back.title.equals("Big mix") && back.marks().get(0).title.equals("First") && !back.marks().get(1).on && back.marks().get(2).fadeOut == 2 && back.marks().get(2).stems.on && back.cover.custom.length == 3);
        check("known as waiting", q.waiting(List.of(mix, two)).keySet().equals(Set.of(mix)));

        // doing it
        Fake h = new Fake();
        String m = new QueueRun(q, h).run();
        check(m, m.equals("Saved 3 files and split 1 song into stems.") && q.open() == 0 && q.all().stream().allMatch(e -> e.state == Queue.State.DONE));
        check("files: " + saved(), saved().equals(List.of("Big mix/01 - A - First 96 BPM 8 bars.mp3", "Big mix/03 - C - Third.mp3", "One - Song.mp3")));
        check("the length of a cut", Math.abs(Media.length(out.resolve("Big mix/01 - A - First 96 BPM 8 bars.mp3"), () -> false) - 20) < 0.2);
        check("nothing left to do", new QueueRun(q, new Fake()).run().startsWith("Nothing"));

        // two songs with the same name must not overwrite each other, also in different runs
        two.artist = "One"; add(q, files(List.of(two)), List.of(two), options(), List.of());
        new QueueRun(q, h).run();
        check("same name, other song", saved().contains("One - Song (2).mp3") && Math.abs(Media.length(out.resolve("One - Song.mp3"), () -> false) - 4) < 0.2);

        // stems fail, then work; the song isn't saved again
        one.title = "Split me"; one.stems.on = true; one.stems.recipe = recipe();
        add(q, files(List.of(one)), List.of(one), options(), List.of());
        h.fail = true; m = new QueueRun(q, h).run();
        Queue.Entry e = q.all().get(q.all().size() - 1);
        check("stems that fail are told: " + m + " | " + e.why, e.state == Queue.State.FAILED && e.why.equals("The card is on fire.") && e.files.size() == 1);
        h.fail = false; q.retry(q.all());
        check("only the stems wait", q.get(e.id).state == Queue.State.SAVED);
        m = new QueueRun(q, h).run();
        check(m, m.equals("Split 1 song into stems.") && q.get(e.id).state == Queue.State.DONE);

        // a file that is only split, where it is, with a folder for each stem
        two.stems.on = true; two.stems.recipe = recipe();
        Stems.folders = Stems.Folders.STEM;
        Map<String, Object> apart = QueueRun.text(options());
        Stems.folders = Stems.Folders.ONE; // what is chosen later doesn't count
        q.add(files(List.of(two)), List.of(two), Map.of(two, Session.recipe(two.stems)), apart, "", i -> "Stems only", List.of());
        int before = saved().size();
        m = new QueueRun(q, h).run();
        check("only split: " + m, m.equals("Split 1 song into stems.") && saved().size() == before && Files.exists(music.resolve("Stems/Vocals/two (Vocals).flac")));

        // stems that have to wait aren't a failure, and don't hold up the rest
        two.title = "Waits"; Item next = file(one.file); next.title = "Goes on";
        add(q, files(List.of(two, next)), List.of(two, next), options(), List.of());
        Fake away = new Fake() { @Override public void split(List<Stems.Job> j, boolean skip) throws IOException { throw new QueueRun.Later("The computer is away."); } };
        m = new QueueRun(q, away).run();
        check("stems wait: " + m, m.contains("Saved 2 files") && m.contains("1 song still waits for stems: The computer is away.") && q.open() == 1);
        m = new QueueRun(q, away).run();
        check("and wait again: " + m, q.open() == 1);
        new QueueRun(q, h).run();
        check("and are made later", q.open() == 0);

        // files that changed or went
        Path three = tone("three.mp3", 3), four = tone("four.mp3", 3);
        Item i3 = file(three), i4 = file(four);
        add(q, files(List.of(i3, i4)), List.of(i3, i4), options(), List.of());
        FileTest.ff("-f", "lavfi", "-i", "sine=500:d=9", three.toString()); Files.delete(four);
        q.remove(q.all().stream().filter(x -> x.state == Queue.State.SAVED).toList());
        new QueueRun(q, h).run();
        List<Queue.Entry> l = q.all().subList(q.all().size() - 2, q.all().size());
        check("a changed file: " + l.get(0).why, l.get(0).state == Queue.State.FAILED && l.get(0).why.contains("was changed"));
        check("a missing file: " + l.get(1).why, l.get(1).state == Queue.State.FAILED && l.get(1).why.contains("no longer there"));

        // stopping after this song, and adding and removing while it runs
        List<Item> some = new ArrayList<>();
        for (int i = 0; i < 6; i++) { Item x = file(one.file); x.artist = "Many"; x.title = "S" + i; some.add(x); }
        Queue r = open("b");
        add(r, files(some), some, options(), List.of());
        Queue rr = r;
        QueueRun[] run = {null};
        Fake s = new Fake() { @Override public void log(String t) {
            super.log(t);
            try { if (t.startsWith("[") && t.contains("S1")) { rr.remove(List.of(rr.all().get(3))); Item x = file(two.file); x.title = "Late"; add(rr, files(List.of(x)), List.of(x), options(), List.of()); } if (t.startsWith("[") && t.contains("S4")) run[0].soon = true; } catch (Exception ex) { throw new IllegalStateException(ex); }
        } };
        run[0] = new QueueRun(r, s); run[0].run();
        check("stopped after S4, S3 was taken out: " + s.log.stream().filter(t -> t.startsWith("[")).toList(), r.open() == 2 && saved().contains("Many - S4.mp3") && !saved().contains("Many - S3.mp3") && !saved().contains("Many - S5.mp3"));
        new QueueRun(r, s).run();
        check("goes on later, with the one that was added", r.open() == 0 && saved().contains("Many - S5.mp3") && saved().stream().anyMatch(x -> x.contains("Late")));

        // a whole playlist gets its playlist file, only once it is complete
        Source p = new Source("https://example.com/list", "My list"); p.playlist = true; p.items = new ArrayList<>();
        // (songs from files stand in for links here: only the playlist's folder and numbers matter)
        for (int i = 0; i < 2; i++) { Item x = file(one.file); x.title = "P" + i; x.track = ""; p.items.add(x); }
        add(r, p, p.items, options(), List.of());
        new QueueRun(r, new Fake()).run();
        check("playlist file", Files.exists(out.resolve("My list").resolve("My list.m3u8")) && Files.readAllLines(out.resolve("My list").resolve("My list.m3u8")).stream().filter(x -> x.contains("P0") || x.contains("P1")).count() >= 2);

        // sites that can't be reached keep their songs waiting, and others go on
        System.out.println("      " + System.getProperty("mixcarver.minute"));
        Item web = new Item(); web.id = "x"; web.page = "https://no-such-site.invalid/song"; web.rawTitle = web.title = "Web"; web.duration = 100; web.checked = true;
        Source ws = new Source(web.page, "Web"); ws.items = new ArrayList<>(List.of(web));
        Item local = file(one.file); local.title = "After web";
        Queue w = open("c");
        add(w, ws, List.of(web), options(), List.of()); add(w, files(List.of(local)), List.of(local), options(), List.of());
        Fake wh = new Fake();
        long t0 = System.nanoTime();
        m = new QueueRun(w, wh).run();
        check("no connection: " + m, w.open() == 1 && w.all().get(0).state == Queue.State.WAITING && saved().stream().anyMatch(x -> x.contains("After web")));
        System.out.println("      " + wh.log.stream().filter(x -> x.contains("Trying") || x.contains("Gave up")).count() + " rests in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        w.close();

        // damage: a line cut off, and one broken in the middle
        Queue d = open("d");
        for (Item x : some) add(d, files(some), List.of(x), options(), List.of());
        d.close();
        Path log = dir.resolve("d/queue.log");
        byte[] b = Files.readAllBytes(log);
        Files.write(log, Arrays.copyOf(b, b.length - 25));
        d = open("d");
        check("a cut-off line costs one song", d.all().size() == 5 && d.damaged == 0);
        add(d, files(some), List.of(some.get(5)), options(), List.of());
        d.close(); d = open("d");
        check("and it goes on well", d.all().size() == 6 && d.damaged == 0);
        d.close();
        b = Files.readAllBytes(log);
        // One byte broken, in many places. It costs that line's song; a broken line end costs the two songs next to it; the space after a checksum doesn't matter.
        int tried = 0, odd = 0, ends = 0; Set<Integer> places = new TreeSet<>();
        for (int i = 0; i < b.length; i += 41) places.add(i);
        for (int i = 0; i < b.length - 1; i++) if (b[i] == '\n') for (int k = -2; k <= 10; k++) places.add(i + k);
        for (int i : places) {
            byte[] x = b.clone(); x[i] ^= 4; Files.write(log, x); Files.deleteIfExists(dir.resolve("d/queue-damaged.log"));
            boolean end = b[i] == '\n', space = i == 8 || i > 8 && b[i - 9] == '\n'; int lost = space ? 0 : end && i < b.length - 1 ? 2 : 1;
            d = open("d"); tried++; if (end) ends++;
            if (d.all().size() != 6 - lost || d.damaged != (space || i == b.length - 1 ? 0 : 1) || Files.exists(dir.resolve("d/queue-damaged.log")) != (d.damaged > 0)) { odd++; System.out.println("      at " + i + " of " + b.length + ": " + d.all().size() + " songs, " + d.damaged + " damaged"); }
            d.close();
        }
        check("a broken line costs one song, and a copy is kept: " + tried + " places, " + ends + " of them line ends", odd == 0 && ends == 5);
        d = open("d");
        d.close();

        // many
        List<Item> lots = new ArrayList<>();
        for (int i = 0; i < 1000; i++) { Item x = new Item(); x.id = "id" + i; x.rawTitle = x.title = "Song " + i; x.artist = "Artist"; x.duration = 200; lots.add(x); }
        Source ls = new Source("https://www.youtube.com/playlist?list=PL", "Lots"); ls.playlist = true; ls.items = lots;
        Queue g = open("e");
        long t = System.nanoTime();
        add(g, ls, lots, options(), List.of());
        long addMs = (System.nanoTime() - t) / 1_000_000; t = System.nanoTime();
        for (Queue.Entry x : g.all().subList(0, 200)) g.set(x.id, Queue.State.DONE, "", List.of(new Queue.Out(out.resolve(x.name + ".mp3"), null)));
        long setMs = (System.nanoTime() - t) / 1_000_000;
        g.close(); t = System.nanoTime(); g = open("e");
        long openMs = (System.nanoTime() - t) / 1_000_000;
        check("1000 songs: added in " + addMs + " ms, 200 finished in " + setMs + " ms, opened in " + openMs + " ms, " + Files.size(dir.resolve("e/queue.log")) / 1024 + " KB", g.open() == 800 && addMs < 1000 && openMs < 1000);
        for (int k = 0; k < 6; k++) for (Queue.Entry x : g.all().subList(200, 1000)) g.set(x.id, Queue.State.WAITING, "", List.of());
        check("it is tidied while it grows: " + Files.size(dir.resolve("e/queue.log")) / 1024 + " KB", Files.size(dir.resolve("e/queue.log")) < 3_000_000 && g.open() == 800);
        g.close();

        // killed in the middle, again and again
        int kills = 0;
        while (kills < 12) {
            Process pr = new ProcessBuilder(ProcessHandle.current().info().command().orElse("java"), "-Dstdout.encoding=UTF-8", "-Dmixcarver.home=" + Tools.HOME, "-cp", System.getProperty("java.class.path"), "mixcarver.QueueTest", dir.toString(), "crash").redirectErrorStream(true).start();
            var said = pr.inputReader(); String heard; // counted from when its queue is open, however slow the computer is
            while ((heard = said.readLine()) != null && !heard.equals("GOING")) { }
            boolean end = pr.waitFor(150 + 120L * kills, java.util.concurrent.TimeUnit.MILLISECONDS);
            if (end) break;
            pr.destroyForcibly().waitFor(); kills++;
        }
        Queue c = open("crash");
        long left = c.open();
        new QueueRun(c, new Fake()).run();
        Path co = dir.resolve("crashout");
        List<String> names; try (var x = Files.walk(co)) { names = x.filter(Files::isRegularFile).map(y -> y.getFileName().toString()).sorted().toList(); }
        long parts = names.stream().filter(n -> !n.endsWith(".mp3") && !n.endsWith(".flac") && !n.equals("stems.txt")).count(), songs = names.stream().filter(n -> n.endsWith(".mp3")).count(), stems = names.stream().filter(n -> n.endsWith(".flac")).count();
        check("killed " + kills + " times with " + left + " left; then " + songs + " songs and " + stems + " stems, " + parts + " leftovers", kills > 2 && c.damaged == 0 && c.open() == 0 && songs == 30 && stems == 60 && parts == 0 && c.all().stream().allMatch(x -> x.state == Queue.State.DONE));
        System.out.println(wrong == 0 ? "ALL FINE" : wrong + " WRONG");
        System.exit(wrong);
    }

    /** Fills the queue the first time, then works on it until it is killed. */
    static void crash() throws Exception {
        Queue q = open("crash");
        out = Files.createDirectories(dir.resolve("crashout"));
        if (q.all().isEmpty()) {
            List<Item> l = new ArrayList<>();
            for (int i = 0; i < 30; i++) { Item x = file(music.resolve("one.mp3")); x.artist = "Crash"; x.title = "C" + i; x.stems.on = true; x.stems.recipe = recipe(); x.edited = true; l.add(x); }
            add(q, files(l), l, options(), List.of());
        }
        System.out.println("GOING"); System.out.flush();
        new QueueRun(q, new Fake()).run();
        System.exit(0);
    }
}
