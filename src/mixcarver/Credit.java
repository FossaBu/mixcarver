package mixcarver;

import mixcarver.Model.*;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** Where a saved sound came from, so that samples can be credited later. It goes in the tags, and in a text file next to the sounds if wanted. */
final class Credit {
    /** Whether Sources.txt is written. */
    static volatile boolean list;

    /** end is 0 for a whole song. link and rights may be null. */
    record Origin(String from, double start, double end, String link, String rights) {
        /** The comment of a piece: From "Artist - Title (Drums)", 0:12 to 0:16. https://... */
        String comment() { return "From \"" + from.replace('"', '\'') + "\"" + (end > 0 ? ", " + time(start) + " to " + time(end) : "") + "." + (link == null ? "" : " " + link); }
    }

    private static final Pattern OURS = Pattern.compile("From \"(.*)\"(?:, ([\\d:.]+) to ([\\d:.]+))?\\.(?: (https?://\\S+))?");
    private static final String NAME = "Sources", HEAD = "Where these sounds came from, listed by Mixcarver";

    private Credit() { }

    private static String time(double s) { return Timestamps.show(Math.round(s * 100) / 100.0); }

    /** The link in a comment, or null. */
    static String link(String comment) {
        if (comment == null) return null;
        Matcher m = OURS.matcher(comment.trim());
        if (m.matches()) return m.group(4);
        m = Pattern.compile("(https?://\\S+)(?:\\R[\\s\\S]*)?").matcher(comment.trim()); // show notes can follow it
        return m.matches() ? m.group(1) : null;
    }

    private static String rights(Map<String, String> tags) {
        for (String k : List.of("license", "copyright")) if (!tags.getOrDefault(k, "").isBlank()) return tags.get(k).trim();
        return null;
    }

    /** What a file came from. A piece of a piece still names the first song, with the time in that one. */
    static Origin of(Map<String, String> tags, String artist, String title, double start, double end) {
        String c = tags.getOrDefault("comment", "").trim();
        Matcher m = OURS.matcher(c);
        if (!m.matches()) return new Origin(artist == null || artist.isBlank() ? title : artist + " - " + title, start, end, link(c), rights(tags));
        double from = 0, to = 0;
        if (m.group(2) != null) {
            Double a = Timestamps.parseTime(m.group(2)), b = Timestamps.parseTime(m.group(3));
            if (a != null && b != null) { from = a; to = b; }
        }
        return new Origin(m.group(1), end > 0 ? from + start : from, end > 0 ? from + end : to, m.group(4), rights(tags));
    }

    /** WAV and M4A have no place for a licence, but they do for a copyright note. meta is what ffmpeg reads. */
    static String fit(String meta, String ext) {
        return !Set.of("wav", "m4a").contains(ext) || meta.matches("(?ism).*^copyright=.*") ? meta : meta.replaceFirst("(?im)^license=", "copyright=");
    }

    /** Adds files to the list in their folder. An entry of the same file is replaced, and the others stay. */
    static synchronized void write(Path dir, Map<String, Origin> files, String how) throws IOException {
        if (files.isEmpty()) return;
        Path f = place(dir);
        Map<String, List<String>> all = read(f);
        files.forEach((name, o) -> {
            List<String> l = lines(o);
            if (o.rights != null) l.add("  Licence or copyright: " + line(o.rights));
            if (how != null) l.add("  Changed: " + how);
            all.put(name, l);
        });
        List<String> out = new ArrayList<>(List.of(HEAD));
        all.forEach((name, l) -> { out.add(""); out.add(name); out.addAll(l); });
        Files.createDirectories(dir);
        Files.write(f, out);
    }

    private static Path place(Path dir) {
        Path f = dir.resolve(NAME + ".txt");
        return Files.exists(f) && !ours(f) ? dir.resolve(NAME + " (Mixcarver).txt") : f; // somebody else's stays as it is
    }

    private static Map<String, List<String>> read(Path f) throws IOException {
        Map<String, List<String>> all = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        if (!Files.exists(f)) return all;
        List<String> now = null;
        for (String l : Files.readAllLines(f).stream().skip(1).toList())
            if (l.isBlank()) now = null; else if (now == null) all.put(l, now = new ArrayList<>()); else now.add(l);
        return all;
    }

    private static List<String> lines(Origin o) {
        List<String> l = new ArrayList<>(List.of("  From: " + line(o.from)));
        if (o.end > 0) l.add("  Part: " + time(o.start) + " to " + time(o.end));
        if (o.link != null) l.add("  Link: " + o.link);
        return l;
    }

    /** What a file is called in the list of this folder. In a folder further down that comes before it. */
    static String name(Path dir, Path file) { return dir.relativize(file).toString().replace('\\', '/'); }

    /** Whether this file is listed as exactly this piece. */
    static synchronized boolean same(Path dir, Path file, Origin o) {
        try {
            List<String> l = read(place(dir)).get(name(dir, file)), want = lines(o);
            return l != null && l.size() >= want.size() && l.subList(0, want.size()).equals(want);
        } catch (IOException e) { return false; }
    }

    private static boolean ours(Path f) { try { return Files.readString(f).startsWith(HEAD); } catch (IOException e) { return false; } }
    private static String line(String s) { return s.replaceAll("\\s+", " ").trim(); }
}
