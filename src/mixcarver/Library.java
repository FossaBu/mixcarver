package mixcarver;

import java.io.*;
import java.nio.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import java.util.zip.CRC32;

/**
 * What a player will want to know about the songs Mixcarver saved: where each came from, and what its stems sound like. Only written when the user switches it on, and only kept here.
 *
 * list.log has a line for every file saved and every song measured. songs\ has one file of measurements for each recording.
 * A recording is known by a hash of its sound as it is stored in the file, so it is found again after renaming, moving or new tags.
 * The same song from two sites is two recordings, because it may be another mix or quality. The player can tell that they are alike from the measurements.
 */
final class Library {
    static final Path DIR = Paths.get(System.getProperty("mixcarver.library", Tools.HOME.resolve("library").toString()));
    /** The user's choice. */
    static BooleanSupplier on = () -> false;

    private Library() { }

    /** Notes files that were just saved. link is null for the user's own files; start and end say which piece of it each one is, or are null for all of it. */
    static void saved(String link, List<Object[]> files) {
        if (!on.getAsBoolean() || files.isEmpty()) return;
        try {
            List<Map<String, Object>> l = new ArrayList<>();
            for (Object[] f : files) { // path, title, artist, start, end
                Path p = (Path) f[0]; Map<String, Object> m = new LinkedHashMap<>();
                m.put("do", "saved"); m.put("at", System.currentTimeMillis()); m.put("file", p.toAbsolutePath().toString()); m.put("size", Files.size(p));
                m.put("title", f[1]); m.put("artist", f[2]); if (link != null) m.put("link", link); if (f[3] != null) m.put("start", f[3]); if (f[4] != null) m.put("end", f[4]);
                l.add(m);
            }
            write(l);
        } catch (IOException | RuntimeException ignored) { /* the song itself is saved, and that is what matters */ }
    }

    /** Measures the stems of a song while they are there. tags is what ffmpeg says about the song. Trouble here must never cost the user their stems. */
    static void measure(Path song, Map<String, Path> stems, String model, int shifts, String tags, String ffmpeg, Consumer<String> log, BooleanSupplier cancel) throws InterruptedException {
        if (!on.getAsBoolean() || song.toAbsolutePath().startsWith(TEMP) && System.getProperty("mixcarver.library") == null) return; // a phone's songs are only guests here
        try {
            String id = id(song, ffmpeg, cancel);
            Path to = file(id);
            Measure m = Measure.of(stems, cancel);
            Map<String, String> t = tags(tags);
            m.about.put("id", id); m.about.put("engine", "demucs " + Stems.DEMUCS); m.about.put("model", model); m.about.put("shifts", shifts); m.about.put("measured", System.currentTimeMillis());
            for (String k : List.of("title", "artist", "album", "track", "date")) if (t.containsKey(k)) m.about.put(k, t.get(k));
            String link = t.getOrDefault("comment", ""); if (link.matches("https?://\\S+")) m.about.put("link", link);
            if (Files.exists(to)) try { if (Measure.unpack(Files.readAllBytes(to)).parts.size() > stems.size()) return; } catch (IOException ignored) { } // more stems tell more
            Files.createDirectories(to.getParent());
            Path tmp = Files.createTempFile(to.getParent(), "new-", ".tmp");
            try { Files.write(tmp, m.pack()); Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); } finally { Files.deleteIfExists(tmp); }
            Map<String, Object> l = new LinkedHashMap<>(); l.put("do", "measured"); l.put("at", System.currentTimeMillis()); l.put("id", id); l.put("file", song.toAbsolutePath().toString()); l.put("size", Files.size(song));
            write(List.of(l));
        } catch (IOException | RuntimeException e) { log.accept("  Couldn't measure " + song.getFileName() + " for the player: " + e.getMessage()); }
    }

    static Path file(String id) { return DIR.resolve("songs").resolve(id.substring(0, 2)).resolve(id + ".mixdata"); }

    /** The same for every copy of the file, whatever its name and tags. */
    static String id(Path song, String ffmpeg, BooleanSupplier cancel) throws IOException, InterruptedException {
        StringBuilder b = new StringBuilder();
        Tools.run(List.of(ffmpeg, "-loglevel", "error", "-nostdin", "-i", song.toString(), "-map", "0:a:0", "-c", "copy", "-f", "md5", "-"), b::append, cancel);
        String s = b.toString().trim();
        if (!s.matches("MD5=[0-9a-f]{32}")) throw new IOException("ffmpeg said \"" + s + "\"");
        return s.substring(4);
    }

    /** Reads the list, without lines that were damaged. */
    static List<Object> read() throws IOException {
        List<Object> l = new ArrayList<>(); Path f = DIR.resolve("list.log");
        if (Files.exists(f)) for (String s : new String(Files.readAllBytes(f), StandardCharsets.UTF_8).split("\n")) if (s.length() > 10 && crc(s.substring(9).getBytes(StandardCharsets.UTF_8)).equals(s.substring(0, 8))) l.add(Json.parse(s.substring(9)));
        return l;
    }

    private static final Path TEMP = Paths.get(System.getProperty("java.io.tmpdir")).toAbsolutePath();
    private static String crc(byte[] b) { CRC32 c = new CRC32(); c.update(b); return String.format(Locale.ROOT, "%08x", c.getValue()); }

    /** Lines are added in one go. The lock keeps two windows from mixing theirs. */
    private static synchronized void write(List<Map<String, Object>> l) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream(); o.write('\n'); // ends a line that was cut off by a power cut; empty lines don't count
        for (Map<String, Object> m : l) { byte[] b = Json.write(m).getBytes(StandardCharsets.UTF_8), c = (crc(b) + " ").getBytes(StandardCharsets.US_ASCII); o.write(c, 0, c.length); o.write(b, 0, b.length); o.write('\n'); }
        Files.createDirectories(DIR);
        try (FileChannel c = FileChannel.open(DIR.resolve("list.log"), StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND); FileLock k = c.lock()) { ByteBuffer b = ByteBuffer.wrap(o.toByteArray()); while (b.hasRemaining()) c.write(b); }
    }

    /** From ffmpeg's own format, where = ; # \ and line ends have a backslash before them. */
    static Map<String, String> tags(String text) {
        Map<String, String> m = new HashMap<>(); StringBuilder k = null, b = new StringBuilder();
        for (int i = 0; i <= text.length(); i++) {
            char c = i < text.length() ? text.charAt(i) : '\n';
            if (c == '\\' && i + 1 < text.length()) b.append(text.charAt(++i));
            else if (c == '=' && k == null) { k = b; b = new StringBuilder(); }
            else if (c == '\n') { if (k != null) m.putIfAbsent(k.toString().toLowerCase(Locale.ROOT), b.toString().trim()); k = null; b = new StringBuilder(); }
            else if (c != '\r') b.append(c);
        }
        return m;
    }
}
