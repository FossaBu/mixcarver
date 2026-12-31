package mixcarver;

import mixcarver.Model.*;
import java.nio.file.*;
import java.util.*;

/** Saves a cut mix and really splits a song into stems with the measurements switched on. Usage: LibraryTest <song> <empty folder>, with -Dmixcarver.library set to a folder in it. */
public class LibraryTest {
    static int wrong;
    static void check(String what, boolean ok) { System.out.println((ok ? "ok    " : "WRONG ") + what); if (!ok) wrong++; }
    public static void main(String[] a) throws Exception {
        Path song = Paths.get(a[0]), dir = Files.createDirectories(Paths.get(a[1])); String ff = Tools.need("ffmpeg").toString();
        Path cut = dir.resolve("Song = 1; #x.mp3"), copy = dir.resolve("other name.mp3");
        Tools.run(List.of(ff, "-loglevel", "error", "-y", "-ss", "30", "-t", "40", "-i", song.toString(), "-map", "0:a:0", "-b:a", "192k", "-metadata", "title=A = b; c\\d #1", "-metadata", "comment=https://example.org/x?a=1&b=2", cut.toString()), l -> { }, () -> false);
        Tools.run(List.of(ff, "-loglevel", "error", "-y", "-i", cut.toString(), "-c", "copy", "-metadata", "title=New", copy.toString()), l -> { }, () -> false);
        check("the same sound under another name and title is the same recording", Library.id(cut, ff, () -> false).equals(Library.id(copy, ff, () -> false)));
        Item it = new Item(cut); Media.read(it, () -> false); it.lists.put("By hand", new ArrayList<>(List.of(new Mark(0, "A", "One"), new Mark(20, "B", "Two")))); it.use = "By hand"; it.cutChoice = true;
        Source s = Source.files(); s.items.add(it); Exporter.Options o = new Exporter.Options(); o.outDir = dir.resolve("out"); o.format = Exporter.Format.SAME;
        Exporter.export(s, it, null, o, new HashSet<>(), System.out::println, (x, p) -> { }, () -> false);
        check("nothing is noted while it is off", !Files.exists(Library.DIR));
        Library.on = () -> true; o.outDir = dir.resolve("out2"); List<Exporter.Saved> f = Exporter.export(s, it, null, o, new HashSet<>(), System.out::println, (x, p) -> { }, () -> false);
        List<Object> l = Library.read(); check("two tracks noted: " + l, l.size() == 2 && Json.str(l.get(1), "title").equals("Two") && Json.str(l.get(1), "link").equals("https://example.org/x?a=1&b=2") && Double.parseDouble(Json.str(l.get(1), "start")) == 20 && Paths.get(Json.str(l.get(0), "file")).equals(f.get(0).file().toAbsolutePath()));
        // a line cut off in the middle, as by a power cut
        Files.writeString(Library.DIR.resolve("list.log"), "1234abcd {\"do\":\"sav", StandardOpenOption.APPEND); Library.saved(null, List.<Object[]>of(new Object[]{cut, "T", "A", null, null}));
        check("goes on after a broken line", Library.read().size() == 3);
        long t = System.nanoTime(); Stems.split(List.of(new Stems.Job(cut, Stems.Recipe.all(Stems.Kind.FOUR, Stems.Quality.NORMAL, Stems.Format.MP3), Stems.Folders.ONE, "")), false, x -> Stems.Choice.REPLACE, System.out::println, (x, p) -> { }, () -> false); System.out.printf("      split in %.1f s%n", (System.nanoTime() - t) / 1e9);
        String id = Library.id(cut, ff, () -> false); Measure m = Measure.unpack(Files.readAllBytes(Library.file(id)));
        check("measured: " + m.about, m.parts.size() == 4 && id.equals(m.about.get("id")) && "A = b; c\\d #1".equals(m.about.get("title")) && "https://example.org/x?a=1&b=2".equals(m.about.get("link")) && m.about.get("model").equals("htdemucs") && Math.abs(m.pairs / 44100.0 - 40) < 0.2);
        Stems.split(List.of(new Stems.Job(copy, Stems.Recipe.all(Stems.Kind.VOCALS, Stems.Quality.NORMAL, Stems.Format.MP3), Stems.Folders.ONE, "")), false, x -> Stems.Choice.REPLACE, System.out::println, (x, p) -> { }, () -> false);
        check("two stems don't replace four", Measure.unpack(Files.readAllBytes(Library.file(id))).parts.size() == 4);
        String[] said = {""}; Library.measure(cut, Map.of("Vocals", dir.resolve("not there.wav")), "x", "x", 1, "", ff, x -> said[0] = x, () -> false); check("trouble is only said: " + said[0], said[0].contains("Couldn't measure"));
        try (var w = Files.walk(Library.DIR)) { check("no leftovers", w.noneMatch(p -> p.toString().endsWith(".tmp"))); }
        System.out.println(wrong == 0 ? "ALL FINE" : wrong + " WRONG"); System.exit(wrong);
    }
}
