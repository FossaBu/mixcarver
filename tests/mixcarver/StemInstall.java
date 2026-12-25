package mixcarver;

import java.nio.file.*;
import java.util.*;

/** Installs the stems add-on into -Dmixcarver.home (choose the version with -Dstems.build) and splits a song. Then checks that a failed replacement leaves the installed version working. Usage: StemInstall <song> */
public final class StemInstall {
    public static void main(String[] a) throws Exception {
        long t = System.nanoTime();
        Stems.install((m, f) -> { }, () -> false);
        System.out.printf("%s installed in %ds: %s", System.getProperty("stems.build"), (System.nanoTime() - t) / 1000000000, Files.readString(Stems.DIR.resolve("ready.txt")));
        t = System.nanoTime();
        int n = Stems.split(List.of(new Stems.Job(Paths.get(a[0]), new Stems.Recipe(Stems.Kind.FOUR, List.of("Drums"), Stems.Quality.NORMAL, Stems.Format.MP3))), false, c -> Stems.Choice.REPLACE,
                System.out::println, (m, f) -> { }, () -> false);
        System.out.println(System.getProperty("stems.build") + " split " + n + " in " + (System.nanoTime() - t) / 1000000000 + "s");
        if (n != 1) throw new AssertionError("not split");
        System.setProperty("stems.build", "nothing");
        try { Stems.install((m, f) -> { }, () -> false); throw new AssertionError("a made-up version was installed"); } catch (java.io.IOException expected) { }
        if (!Stems.installed() || Stems.split(List.of(new Stems.Job(Paths.get(a[0]), new Stems.Recipe(Stems.Kind.FOUR, List.of("Bass"), Stems.Quality.NORMAL, Stems.Format.MP3))), false, c -> Stems.Choice.REPLACE,
                System.out::println, (m, f) -> { }, () -> false) != 1) throw new AssertionError("the old version was lost");
        System.out.println("A failed replacement kept the old version (" + Stems.version() + ").");
    }
}
