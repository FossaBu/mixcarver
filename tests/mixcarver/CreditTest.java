package mixcarver;

import mixcarver.Model.*;
import java.nio.file.*;
import java.util.*;

/** From a song to stems to loops, with the source kept all the way. Makes real stems if they are installed. Argument: an empty folder. */
public final class CreditTest {
    static int wrong;
    static void check(String what, boolean ok, Object info) { System.out.println((ok ? "ok    " : "WRONG ") + what + (ok ? "" : ": " + info)); if (!ok) wrong++; }
    static final String LINK = "https://example.org/song?id=1", FREE = "Creative Commons Attribution license (reuse allowed)";

    static List<Path> cut(Path f, Path out, Exporter.Format format, double... at) throws Exception {
        Item it = FileTest.read(f);
        List<Mark> l = new ArrayList<>();
        for (int i = 0; i < at.length; i++) l.add(new Mark(at[i], "Me", "Loop " + (i + 1)));
        it.lists.put("By hand", l); it.use = "By hand"; it.cutChoice = true;
        Exporter.Options o = new Exporter.Options(); o.outDir = out; o.format = format;
        return Exporter.export(Source.files(), it, null, o, new HashSet<>(), x -> { }, (a, b) -> { }, () -> false).stream().map(Exporter.Saved::file).toList();
    }

    /** What ffmpeg says about pieces, to see what a new version does with them. */
    static void facts(List<Path> l) throws Exception {
        for (Path f : l) {
            Process p = new ProcessBuilder(Tools.need("ffmpeg").toString(), "-hide_banner", "-nostdin", "-i", f.toString(), "-f", "null", "-").redirectErrorStream(true).start();
            List<String> s = new String(p.getInputStream().readAllBytes()).lines().filter(x -> x.contains("Duration") || x.contains("Audio:") && !x.contains("pcm") || x.contains("time=")).map(x -> x.trim().replaceAll(" bitrate.*", "")).toList(); p.waitFor();
            System.out.println("      " + f.getFileName() + ", " + Files.size(f) + " bytes: " + String.join(" | ", s));
        }
    }

    /** Whether the tone is there from start to end, and as long as it should be. */
    static boolean sound(Path f, double length) throws Exception {
        Path raw = Files.createTempFile("credit", ".raw");
        try {
            FileTest.ff("-i", f.toString(), "-map", "0:a:0", "-ac", "1", "-ar", "8000", "-f", "s16le", raw.toString());
            byte[] b = Files.readAllBytes(raw); double got = b.length / 16000.0; int quiet = 0;
            for (int s = 0; s + 1600 <= b.length; s += 1600) { int top = 0; for (int i = s; i < s + 1600; i += 2) top = Math.max(top, Math.abs((short) (b[i] & 255 | b[i + 1] << 8))); if (top < 1000) quiet++; }
            boolean ok = Math.abs(got - length) < 0.25 && quiet <= 1;
            if (!ok) System.out.println("      " + f + ": " + got + " s instead of " + length + ", quiet parts: " + quiet);
            return ok;
        } finally { Files.delete(raw); }
    }

    /** When a piece can't be cut: what ffmpeg says about each step, whether it always happens, and which other ways work. */
    static void explain(Path f, Path dir) throws Exception {
        String ff = Tools.need("ffmpeg").toString(), in = f.toString(), out = dir.resolve("x." + Media.ext(f)).toString();
        Path meta = Files.writeString(dir.resolve("x.txt"), ";FFMETADATA1\ntitle=x\n");
        for (String k : List.of("mka", "nut")) {
            String m = dir.resolve("x." + k).toString();
            say("to " + k, 1, ff, "-i", in, "-map", "0:a:0", "-c", "copy", m); System.out.println("      " + Files.size(Path.of(m)) + " bytes");
            say(k + " whole", 5, ff, "-i", m, "-c", "copy", out);
            say(k + " start", 5, ff, "-t", "1.5", "-i", m, "-c", "copy", out);
            say(k + " end", 5, ff, "-ss", "1.5", "-i", m, "-c", "copy", out);
            say(k + " end with tags", 5, ff, "-ss", "1.5", "-i", m, "-f", "ffmetadata", "-i", meta.toString(), "-map", "0:a:0", "-map_metadata", "1", "-c", "copy", out);
            say(k + " end, read through", 5, ff, "-i", m, "-ss", "1.5", "-c", "copy", out);
        }
        say("tags alone", 5, ff, "-f", "ffmetadata", "-i", meta.toString(), "-i", in, "-map", "1:a:0", "-c", "copy", out);
        say("straight from the file", 5, ff, "-ss", "1.5", "-i", in, "-c", "copy", out);
    }

    static void say(String what, int times, String ff, String... a) throws Exception {
        int bad = 0; List<String> heard = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            List<String> c = new ArrayList<>(List.of(ff, "-hide_banner", "-loglevel", "verbose", "-nostdin", "-y")); c.addAll(List.of(a));
            Process p = new ProcessBuilder(c).redirectErrorStream(true).start(); String s = new String(p.getInputStream().readAllBytes());
            if (p.waitFor() != 0 && bad++ == 0) heard = s.lines().toList();
        }
        System.out.println("  why " + what + ": " + (times - bad) + " of " + times + " worked"); heard.forEach(l -> System.out.println("      " + l));
    }

    public static void main(String[] a) throws Exception {
        Path dir = Files.createDirectories(Path.of(a[0]));
        Credit.list = true;
        String tail = " " + LINK;
        for (String ext : List.of("flac", "wav", "mp3", "m4a", "ogg", "opus")) {
            Path song = Files.createDirectories(dir.resolve(ext)).resolve("Some Band - Song (Drums)." + ext);
            FileTest.ff("-f", "lavfi", "-i", "sine=f=300:d=20", "-metadata", "title=Song (Drums)", "-metadata", "artist=Some Band", "-metadata", "comment=" + LINK, "-metadata", (Set.of("wav", "m4a").contains(ext) ? "copyright=" : "license=") + FREE, song.toString());
            List<Path> loops = cut(song, dir.resolve(ext), Exporter.Format.SAME, 0, 4.25, 8.5);
            Item two = FileTest.read(loops.get(1));
            check(ext + " a loop says where it is from", two.tags.getOrDefault("comment", "").equals("From \"Some Band - Song (Drums)\", 0:04.25 to 0:08.50." + tail), two.tags);
            check(ext + " and its licence", FREE.equals(two.tags.getOrDefault("license", two.tags.get("copyright"))), two.tags);
            check(ext + " its own name stays", two.title.equals("Loop 2") && two.artist.equals("Me"), two.title);
            facts(loops);
            List<Path> again;
            try { again = cut(loops.get(1), dir.resolve(ext).resolve("again"), Exporter.Format.SAME, 0, 1.5); } catch (java.io.IOException e) { explain(loops.get(1), dir.resolve(ext)); throw e; }
            Item piece = FileTest.read(again.get(1));
            check(ext + " a piece of a loop names the song and the time in it", piece.tags.getOrDefault("comment", "").matches("\\QFrom \"Some Band - Song (Drums)\", 0:05.75 to 0:08.\\E(4|5|6)\\d\\Q." + tail + "\\E"), piece.tags);
            check(ext + " pieces and whole loops have their sound", sound(again.get(0), 1.5) && sound(again.get(1), 2.75) && sound(cut(loops.get(1), dir.resolve(ext).resolve("whole"), Exporter.Format.SAME).get(0), 4.25), "");
            String list = Files.readString(loops.get(0).resolveSibling("Sources.txt"));
            check(ext + " list", list.contains(loops.get(2).getFileName().toString()) && list.contains("  Part: 0:04.25 to 0:08.5") && list.contains("  Link: " + LINK) && list.contains(FREE), list);
        }
        // each way to cut Ogg sound. Some don't work in every ffmpeg, so only all together and the last one have to.
        List<Exporter.Way> ways = Exporter.ways;
        for (Exporter.Way w : ways) for (String ext : List.of("ogg", "opus")) {
            Exporter.ways = List.of(w);
            Path song = dir.resolve(ext).resolve("Some Band - Song (Drums)." + ext), out = dir.resolve("way" + w);
            List<Path> l = cut(song, out, Exporter.Format.SAME, 0, 4.25, 8.5); facts(l);
            boolean ok = sound(l.get(0), 4.25) && sound(l.get(1), 4.25) && sound(l.get(2), 11.5) && FileTest.read(l.get(1)).codec.equals(ext.equals("ogg") ? "vorbis" : "opus");
            if (w == Exporter.Way.AGAIN) check(ext + " written again", ok, ""); else System.out.println("      " + ext + " cut by " + w + (ok ? " works" : " doesn't work with this ffmpeg"));
        }
        Exporter.ways = ways;

        System.out.println(Files.readString(Files.walk(dir.resolve("flac")).filter(p -> p.endsWith("Sources.txt")).findFirst().get()));

        // the list: entries are replaced and kept, and somebody else's file is left alone
        Path d = Files.createDirectories(dir.resolve("list"));
        Credit.write(d, Map.of("b.wav", new Credit.Origin("Old", 0, 0, null, null)), null); Credit.write(d, Map.of("a.wav", new Credit.Origin("A", 1, 2, null, null)), null); Credit.write(d, Map.of("B.wav", new Credit.Origin("New", 0, 0, null, null)), "drums");
        String s = Files.readString(d.resolve("Sources.txt"));
        check("replaced and kept", !s.contains("Old") && s.contains("New") && s.indexOf("a.wav") > 0 && s.indexOf("a.wav") < s.toLowerCase().indexOf("b.wav") && s.contains("Changed: drums"), s);
        Path e = Files.createDirectories(dir.resolve("mine")); Files.writeString(e.resolve("Sources.txt"), "My own notes");
        Credit.write(e, Map.of("a.wav", new Credit.Origin("A", 1, 2, null, null)), null);
        check("somebody else's list is left alone", Files.readString(e.resolve("Sources.txt")).equals("My own notes") && Files.exists(e.resolve("Sources (Mixcarver).txt")), "");
        check("other comments aren't links", Credit.link("ripped by me https://x.y") == null && LINK.equals(Credit.link(LINK)) && Credit.link(null) == null, "");
        Credit.list = false;
        cut(dir.resolve("mp3/Some Band - Song (Drums).mp3"), dir.resolve("off"), Exporter.Format.SAME, 0, 5);
        check("no list unless wanted", Files.walk(dir.resolve("off")).noneMatch(p -> p.endsWith("Sources.txt")), "");
        Credit.list = true;

        if (Stems.installed()) for (Stems.Folders f : Stems.Folders.values()) {
            Path song = Files.createDirectories(dir.resolve("stems " + f)).resolve("Some Band - Beat.mp3");
            FileTest.ff("-f", "lavfi", "-i", "anoisesrc=d=8:a=0.3", "-metadata", "title=Beat", "-metadata", "artist=Some Band", "-metadata", "album=Beats", "-metadata", "comment=" + LINK, "-metadata", "license=" + FREE, song.toString());
            Stems.Job j = new Stems.Job(song, new Stems.Recipe(Stems.Kind.FOUR, List.of("Drums"), Stems.Quality.NORMAL, Stems.Format.WAV), f, "");
            Credit.list = true; // the window sets it to what was chosen last
            check("nothing yet", Stems.files(j).isEmpty(), "");
            Stems.split(List.of(j), true, x -> Stems.Choice.REPLACE, x -> { }, (x, y) -> { }, () -> false);
            List<Path> l = Stems.files(j);
            check(f + ": the drums are found: " + l, l.size() == 1 && Files.isRegularFile(l.get(0)), l);
            Item drums = FileTest.read(l.get(0));
            check("tags", LINK.equals(drums.tags.get("comment")) && FREE.equals(drums.tags.get("copyright")) && drums.title.equals("Beat (Drums)"), drums.tags);
            String t = Files.readString(l.get(0).resolveSibling("Sources.txt"));
            check("listed", t.contains("From: Some Band - Beat") && t.contains("drums only") && t.contains(LINK) && t.contains(FREE), t);
            Item loop = FileTest.read(cut(l.get(0), dir.resolve("loops " + f), Exporter.Format.FLAC, 0, 2).get(1));
            check("a loop of the drums", loop.tags.get("comment").startsWith("From \"Some Band - Beat (Drums)\", 0:02 to 0:0") && loop.tags.get("comment").endsWith(LINK), loop.tags);
            if (f != Stems.Folders.ONE) continue;
            LinksTest.ui(() -> { Theme.start(); LinksTest.app = new App(); LinksTest.app.start(List.of()); });
            App app = LinksTest.app;
            LinksTest.ui(() -> { app.stems.addBox.setSelected(false); app.listStems(List.of(j)); }); Thread.sleep(500);
            check("not added unless wanted", app.files.items.isEmpty(), "");
            LinksTest.ui(() -> { app.stems.addBox.setSelected(true); app.listStems(List.of(j)); app.listStems(List.of(j)); }); Thread.sleep(2500);
            check("in the list once, unticked", app.files.items.size() == 1 && !app.files.items.get(0).checked && app.files.items.get(0).detailed && app.current == app.files, app.files.items.size());
            LinksTest.shot(app.frame.getContentPane(), dir + "/app.png");
        }
        if (LinksTest.app != null) LinksTest.app.prefs.removeNode();
        System.out.println(wrong == 0 ? "ALL FINE" : wrong + " WRONG");
        System.exit(wrong);
    }
}
