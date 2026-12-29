package mixcarver;

import java.nio.file.*;
import java.util.*;

/** Splits songs into a folder for each stem and checks the cue sheets there. Usage: SheetTest <folder with two or more short songs of one album, named after that album> */
public final class SheetTest {
    static int bad;
    static void check(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { bad++; System.out.println("FAIL " + what + ": " + got + " not " + want); } }
    static List<Path> all(Path dir, String end) throws Exception { try (var st = Files.walk(dir)) { return st.filter(p -> p.toString().endsWith(end)).sorted().toList(); } }
    static int split(List<Path> songs, Stems.Folders f) throws Exception {
        Stems.folders = f;
        var r = Stems.Recipe.all(Stems.Kind.VOCALS, Stems.Quality.NORMAL, Stems.Format.FLAC);
        return Stems.split(songs.stream().map(p -> new Stems.Job(p, r)).toList(), true, c -> Stems.Choice.SEPARATE, System.out::println, (m, d) -> { }, () -> false);
    }
    public static void main(String[] a) throws Exception {
        Path dir = Paths.get(a[0]);
        List<Path> songs = all(dir, ".mp3");
        split(songs.subList(0, 1), Stems.Folders.STEM);
        check("one song", Media.cue(Files.readString(all(dir, ").cue").get(0))).size(), 1);
        split(songs, Stems.Folders.STEM);
        List<Path> cues = all(dir, ").cue");
        check("a sheet for each stem", cues.size(), 2);
        for (Path c : cues) {
            System.out.println(dir.relativize(c) + "\n" + Files.readString(c));
            check("named like its folder", c.getFileName().toString(), c.getParent().getFileName() + ".cue");
            check("opens every stem", Media.collect(List.of(c), 99), all(c.getParent(), ".flac").stream().map(Path::toAbsolutePath).toList());
            check("songs", all(c.getParent(), ".flac").size(), songs.size());
        }
        var before = Files.getLastModifiedTime(cues.get(0));
        check("nothing new", split(songs, Stems.Folders.STEM), 0); check("sheet left alone", Files.getLastModifiedTime(cues.get(0)), before);
        Files.writeString(cues.get(1), "my own"); Files.delete(cues.get(0));
        split(songs, Stems.Folders.STEM);
        check("written again", Files.exists(cues.get(0)), true); check("never over someone's own", Files.readString(cues.get(1)), "my own");
        Files.delete(cues.get(1)); split(songs, Stems.Folders.STEM);
        check("nothing to split", split(songs, Stems.Folders.ONE), 0);
        check("sheets and folders gone", all(dir, ").cue").size() + " " + all(dir, ").flac").size() + " " + Files.exists(cues.get(0).getParent()), "0 " + songs.size() * 2 + " false");
        System.out.println(bad == 0 ? "Sheet test passed." : bad + " FAILED");
    }
}
