package mixcarver;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * The songs of the tutorial, which come with the app: a mix of three pieces to cut, and a beat to split and loop.
 * The stems of the beat were made beforehand, with the best model at maximum quality. Only drums and other are there, the two that the tutorial keeps.
 */
final class Practice {
    static final String BY = "Mixcarver", MIX = "Practice mix", BEAT = "Practice beat", PACK = "My first pack";
    static final double[] CUTS = {20, 40};
    /** Where the first loop begins, and how long each of the two is: 4 bars at 86 beats a minute. */
    static final double LEAD = 5.5814, LOOP = 960 / 86.0;
    static final int BARS = 4, TEMPO = 86;
    private static final double LENGTH = 34; // of the beat, in seconds
    private static final String VERSION = "2"; // another one makes them again

    private Practice() { }

    static Path dir() { return Tools.HOME.resolve("practice"); }
    static Path mix() { return dir().resolve(MIX + ".flac"); }
    static Path beat() { return dir().resolve(BEAT + ".flac"); }
    /** A part of the beat as the splitter would leave it: drums, bass, other or vocals. */
    static Path part(String name) { return dir().resolve("parts").resolve(name + ".wav"); }

    /** Unpacks them, unless they are there already. */
    static void make() throws IOException, InterruptedException {
        Path note = dir().resolve("version.txt");
        List<Path> all = List.of(mix(), beat(), part("drums"), part("bass"), part("other"), part("vocals"));
        if (Files.exists(note) && Files.readString(note).equals(VERSION) && all.stream().allMatch(Files::isRegularFile)) return;
        Files.createDirectories(dir().resolve("parts"));
        Files.deleteIfExists(note);
        song("mix", mix(), "-sample_fmt", "s16", "-metadata", "title=" + MIX, "-metadata", "artist=" + BY);
        song("beat", beat(), "-sample_fmt", "s16", "-metadata", "title=" + BEAT, "-metadata", "artist=" + BY);
        for (String s : List.of("drums", "other")) song(s, part(s), "-c:a", "pcm_s24le");
        for (String s : List.of("bass", "vocals")) ffmpeg(part(s), List.of("-f", "lavfi", "-i", "anullsrc=r=44100:cl=stereo", "-t", String.valueOf(LENGTH)), "-c:a", "pcm_s16le");
        Files.writeString(note, VERSION);
    }

    private static void song(String name, Path to, String... how) throws IOException, InterruptedException {
        Path in = Files.createTempFile("mixcarver-", ".opus");
        try (InputStream x = Practice.class.getResourceAsStream("/practice/" + name + ".opus")) {
            if (x == null) throw new IOException("The practice songs are missing from this copy of the app.");
            Files.copy(x, in, StandardCopyOption.REPLACE_EXISTING);
            ffmpeg(to, List.of("-i", in.toString()), how);
        } finally { Files.deleteIfExists(in); }
    }

    private static void ffmpeg(Path to, List<String> from, String... how) throws IOException, InterruptedException {
        String name = to.getFileName().toString();
        Path out = Files.createTempFile(to.getParent(), "new", name.substring(name.lastIndexOf('.')));
        try {
            List<String> c = new ArrayList<>(List.of(Tools.need("ffmpeg").toString(), "-v", "error", "-nostdin", "-y"));
            c.addAll(from); c.addAll(List.of("-map_metadata", "-1", "-ar", "44100")); c.addAll(List.of(how)); c.add(out.toString());
            Tools.run(c, l -> { }, () -> false);
            Files.move(out, to, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(out); }
    }
}
