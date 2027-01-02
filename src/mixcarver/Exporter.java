package mixcarver;

import mixcarver.Model.*;

import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.*;
import java.util.regex.*;

/** Turns one song into tagged files: whole, or a mix cut into tracks. It comes from a link or from a file on this PC, which is never changed. */
final class Exporter {
    enum Format {
        SAME("Same as the file (no quality loss)"), MP3_320("MP3 320 kbps"), MP3_V0("MP3 V0 (smaller)"), FLAC("FLAC (lossless)"), WAV("WAV 24-bit (for samplers)");
        final String label;
        Format(String l) { label = l; }
        @Override public String toString() { return label; }

        String label(boolean link) { return !link ? label : this == SAME ? "M4A (original AAC audio)" : label; }
        /** Uncompressed files become FLAC, which sounds identical and can hold tags. source is null for a link. */
        String ext(Path source) {
            if (this == FLAC) return "flac";
            if (this == WAV) return "wav";
            if (this != SAME) return "mp3";
            if (source == null) return "m4a"; // a link: most sites offer it, and it can hold tags and a cover
            return switch (Media.ext(source)) { case "mp3" -> "mp3"; case "m4a", "aac" -> "m4a"; case "ogg" -> "ogg"; case "opus" -> "opus"; default -> "flac"; };
        }

        List<String> codec(String ext, Path source) {
            return switch (this) {
                case MP3_320 -> List.of("-c:a", "libmp3lame", "-b:a", "320k");
                case MP3_V0 -> List.of("-c:a", "libmp3lame", "-q:a", "0");
                case FLAC -> List.of("-c:a", "flac");
                case WAV -> List.of("-c:a", "pcm_s24le");
                case SAME -> ext.equals("flac") ? List.of("-c:a", "flac") : ext.equals("m4a") && !Set.of("m4a", "aac").contains(Media.ext(source)) ? List.of("-c:a", "aac", "-b:a", "256k") : List.of("-c:a", "copy");
            };
        }
    }

    static final class Options {
        Path outDir;
        Format format = Format.SAME;
        Cover.Mode art = Cover.Mode.OWN;
        boolean square = false;
        boolean split = true, full = false, skip = true;
        String pattern = "{nn} - {artist} - {title}";
        double shift = 0;
        String pack; // name of a sample pack: everything goes into one folder with short names and a list of sources
        boolean sort;    // inside the pack: a folder per sound, and in there loops apart from single hits
        int written; // counts the files really written
        Path last;   // the folder of the latest file or mix
    }

    /** One output track. end is null when it runs to the end of the file. */
    record Seg(int number, double start, Double end, String artist, String title, boolean on, Mark mark) {
        String display() { return artist == null || artist.isBlank() ? title : artist + " - " + title; }
    }

    static List<Seg> segments(Item it, double shift) {
        List<Mark> ms = new ArrayList<>(it.marks());
        ms.sort(Comparator.comparingDouble(m -> m.start));
        List<Double> starts = new ArrayList<>();
        List<Mark> kept = new ArrayList<>();
        for (Mark m : ms) {
            double s = Math.max(0, m.start + shift);
            if (starts.isEmpty() && s <= 5 && it.duration >= Model.LONG) s = 0; // the first track takes in any few seconds before it
            if (!starts.isEmpty() && s <= starts.get(starts.size() - 1)) s = starts.get(starts.size() - 1) + 1;
            if (it.duration > 0 && s >= it.duration - (it.duration >= Model.LONG ? 1 : 0.04)) break;
            starts.add(s); kept.add(m);
        }
        List<Seg> out = new ArrayList<>();
        if (!starts.isEmpty() && starts.get(0) > 0)
            out.add(new Seg(0, 0, starts.get(0), it.by(), "Intro", kept.stream().allMatch(m -> m.on), null));
        for (int i = 0; i < kept.size(); i++) {
            Mark m = kept.get(i);
            out.add(new Seg(i + 1, starts.get(i), i + 1 < kept.size() ? starts.get(i + 1) : null, m.artist, m.title, m.on, m));
        }
        return out;
    }

    /** How long the fades of a track of this length really are. Longer than the track together, they are shortened to fit. */
    static double[] fades(double in, double out, double length) {
        double fit = in + out > length ? Math.max(0, length) / (in + out) : 1;
        return new double[]{in * fit, out * fit};
    }

    /** How many files this will give, counting an intro and the uncut mix. */
    static int count(Item it, Options o) {
        return !o.split || !it.cut() ? 1 : (int) segments(it, o.shift).stream().filter(s -> s.on() && (o.pack == null || s.mark() != null)).count() + (o.full && o.pack == null ? 1 : 0);
    }

    /** The tempo of a piece that is this many bars of 4 beats long, such as 92 or 92.5. */
    static String bpm(int bars, double length) {
        double v = Math.round(bars * 2400 / length) / 10.0;
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }
    private static String tempo(Seg s, double total) { return bpm(s.mark().bars, (s.end() != null ? s.end() : total) - s.start()); }

    /** Puts the tempo in a name: where {bpm} and {bars} are, or else at the end. */
    private static String timed(String name, Seg s, double total) {
        int n = s.mark() == null ? 0 : s.mark().bars;
        if (n == 0 || total <= 0 && s.end() == null) return name.replaceAll("[\\s.\\-]*\\{(bpm|bars)}", "");
        String t = tempo(s, total);
        return name.contains("{bpm}") || name.contains("{bars}") ? name.replace("{bpm}", t).replace("{bars}", String.valueOf(n)) : name + " " + t + " BPM " + n + (n == 1 ? " bar" : " bars");
    }

    static Path folder(Options o, Source s) { return o.pack != null ? o.outDir.resolve(safe(o.pack, 80)) : s.local ? o.outDir : o.outDir.resolve(s.playlist ? safe(s.title, 90) : "Singles"); }

    /**
     * Writes one item's results, after downloading it if it is behind a link. used holds the names taken in this run (and every original, so none is ever overwritten).
     * Returns the files in listening order, including any that were already there.
     */
    static List<Saved> export(Source src, Item it, Ahead ahead, Options o, Set<Path> used, Consumer<String> log, BiConsumer<String, Double> status, BooleanSupplier cancel)
            throws IOException, InterruptedException {
        status.accept("Reading details…", -1.0);
        boolean link = it.file == null;
        if (link) {
            if (ahead != null) ahead.await(it);
            YouTube.ensureDetails(it, cancel);
        } else if (!Files.isRegularFile(it.file)) throw new IOException("The file is no longer there.");
        Map<String, String> tags = !link ? it.tags : it.license.isBlank() ? Map.of("comment", it.link()) : Map.of("comment", it.link(), "license", it.license);
        if (!it.notes.isBlank()) { tags = new LinkedHashMap<>(tags); tags.put("comment", it.link() + "\n" + it.notes); }
        String type = o.format.ext(it.file), ext = "." + type;
        boolean cut = o.split && it.cut();
        it.moveStems(cut);
        List<Seg> segs = cut ? segments(it, o.shift) : List.of();
        List<Job> jobs = new ArrayList<>();
        Path dir = folder(o, src);
        String mix = it.mix();
        boolean pack = o.pack != null;

        if (cut) {
            if (!pack) dir = dir.resolve(safe(mix, 90));
            int last = segs.isEmpty() ? 0 : segs.get(segs.size() - 1).number(), digits = Math.max(2, String.valueOf(last).length());
            if (o.full && !pack) jobs.add(new Job(unique(dir.resolve(safe(mix, 120) + ext), used), 0, null, meta(mix, it.by(), mix, it.by(), it.year, "", tags, true, segs, it.duration), true, null));
            Path td = o.full && !pack ? dir.resolve("Tracks") : dir;
            for (Seg s : segs) {
                if (!s.on() || pack && s.mark() == null) continue;
                String nn = String.format("%0" + digits + "d", s.number()), name = timed(name(o.pattern, nn, s.artist(), s.title(), mix), s, it.duration);
                if (pack) name = timed(safe(s.title().matches("Track( \\d+)?") ? safe(it.title, 50) + " " + nn : s.title(), 60), s, it.duration); // a sampler has a small screen
                Map<String, String> about = new LinkedHashMap<>(tags);
                if (!link) { // a piece of a file says what it is from, because its own name may be a new one
                    about.keySet().retainAll(Set.of("genre", "license", "copyright"));
                    about.put("comment", Credit.of(tags, it.artist, it.title, s.start(), s.end() != null ? s.end() : it.duration).comment());
                }
                else if (!it.notes.isBlank()) about.put("comment", it.link()); // the notes are about the whole show
                if (s.mark() != null && !s.mark().label.isBlank()) about.put("publisher", s.mark().label);
                if (s.mark() != null && s.mark().bars > 0) about.put(type.equals("mp3") ? "TBPM" : "BPM", tempo(s, it.duration));
                jobs.add(new Job(pack ? free(dir, sorted(o, dir, it, tags, s.mark().bars > 0 ? "Loops" : "One-shots"), name, ext, origin(it, tags, s.start(), s.end()), used) : unique(td.resolve(name + ext), used), s.start(), s.end(),
                        meta(s.title(), s.artist(), pack ? o.pack : mix, pack ? "" : it.by(), it.year, pack ? "" : s.number() + "/" + last, about, true, List.of(), 0), false, s.mark()));
            }
            if (jobs.stream().allMatch(Job::full)) throw new IOException("Every track in this mix is unticked.");
        } else if (pack) {
            jobs.add(new Job(free(dir, sorted(o, dir, it, tags, whole(it, tags)), safe(it.title, 60), ext, origin(it, tags, 0, null), used), 0, null, meta(it.title, it.artist, o.pack, "", it.year, "", tags, true, List.of(), 0), false, null));
        } else if (link) {
            int width = src.items == null ? 2 : Math.max(2, String.valueOf(src.items.size()).length());
            String nn = src.playlist ? String.format("%0" + width + "d", it.index) : "", album = !it.album.isBlank() ? it.album : src.album ? src.title : "";
            List<Seg> ch = it.duration >= Model.LONG ? segments(it, o.shift) : List.of(); // not cutting, but still useful as chapters in long ones
            jobs.add(new Job(unique(dir.resolve(name(o.pattern, nn, it.artist, it.title, src.title) + ext), used), 0, null,
                    meta(it.title, it.artist, album, "", it.year, src.album ? it.index + "/" + src.items.size() : "", tags, true, ch, it.duration), false, null));
        } else {
            String no = it.track.replaceFirst("/.*", "").trim();
            String nn = no.matches("\\d{1,4}") ? String.format("%02d", Integer.parseInt(no)) : "";
            List<Seg> ch = it.marks().isEmpty() ? List.of() : segments(it, o.shift); // not cutting, but still useful as chapters
            jobs.add(new Job(unique(dir.resolve(name(o.pattern, nn, it.artist, it.title, it.album) + ext), used), 0, null,
                    meta(it.title, it.artist, it.album, it.tags.getOrDefault("album_artist", ""), it.year, it.track, it.tags, true, ch, it.duration), false, null));
        }

        List<Job> todo = jobs.stream().filter(j -> !(o.skip && !it.edited && Files.exists(j.out))).toList();
        if (todo.isEmpty()) log.accept("  Already saved, skipped.");
        else {
            Path tmp = Files.createTempDirectory("mixcarver-");
            try {
                Path audio = !link ? it.file : it.heard(o.format == Format.SAME) ? it.audio : YouTube.download(it, tmp, o.format == Format.SAME, status, cancel);
                status.accept(cut ? "Cutting into tracks…" : "Writing file…", -1.0);
                Map<Job, Path> covers = Set.of("ogg", "opus", "wav").contains(type) ? Map.of() : covers(it, todo, o, tmp, status, cancel);
                // A station's MP3 is cut as it is: making an MP3 from an MP3 would only lose quality
                boolean keep = link && it.site().station() && type.equals("mp3") && Media.ext(audio).equals("mp3");
                write(todo, audio, covers, keep ? Format.SAME : o.format, type, it.onlyLook, tmp, status, cancel);
                o.written += todo.size();
                Library.saved(link ? it.link() : Credit.link(it.tags.get("comment")),
                        todo.stream().map(j -> new Object[]{j.out, j.mark != null ? j.mark.title : cut && !j.full ? "Intro" : it.title, j.mark != null && !j.mark.artist.isBlank() ? j.mark.artist : it.artist, cut && !j.full ? j.start : null, cut && !j.full ? j.end : null}).toList());
                log.accept("  Saved " + (todo.size() == 1 ? todo.get(0).out.getFileName() : todo.size() + " files")
                        + (todo.size() < jobs.size() ? " (" + (jobs.size() - todo.size()) + " already there)" : ""));
            } finally { deleteTree(tmp); }
        }
        if (Credit.list || pack) sources(it, jobs, tags, pack ? dir : null);
        o.last = dir;
        if (cut && !pack) {
            if (o.full) {
                String f = jobs.get(0).out.getFileName().toString();
                Files.writeString(dir.resolve(f.substring(0, f.length() - ext.length()) + ".cue"), cue(f, it, segs), StandardCharsets.UTF_8);
            }
            List<Path> tracks = jobs.stream().filter(j -> !j.full).map(Job::out).toList();
            // Picking a few tracks out must not replace the playlist file of a complete earlier run.
            if (segs.stream().allMatch(Seg::on)) m3u(tracks.get(0).resolveSibling(safe(mix, 120) + ".m3u8"), tracks);
        }
        return jobs.stream().filter(j -> !j.full).map(j -> new Saved(j.out, j.mark)).toList();
    }

    private static Credit.Origin origin(Item it, Map<String, String> tags, double start, Double end) {
        boolean part = start > 0 || end != null;
        return Credit.of(tags, it.file == null ? it.channel : it.artist, it.file == null ? it.rawTitle : it.title, part ? start : 0, !part ? 0 : end != null ? end : it.duration);
    }

    private static final Pattern STEM = Pattern.compile(".*\\((" + String.join("|", Stems.NAMES) + ")\\)(?: \\(\\d+\\))?"), BARS = Pattern.compile(".* BPM \\d+ bars?(?: \\(\\d+\\))?");

    /** Which stem a song is, by the name of its file or of what it was cut from, or "Mixed". */
    static String sound(Item it, Map<String, String> tags) {
        List<String> names = new ArrayList<>();
        if (it.file != null) names.add(it.file.getFileName().toString().replaceFirst("\\.[^.]*$", ""));
        names.add(it.title);
        names.add(origin(it, tags, 0, null).from());
        for (String n : names) { Matcher m = STEM.matcher(n); if (m.matches()) return m.group(1); }
        return "Mixed";
    }

    /** A whole file can be a loop or a hit that was cut out earlier. Anything else, such as a whole stem, is neither. */
    private static String whole(Item it, Map<String, String> tags) {
        if (origin(it, tags, 0, null).end() <= 0) return "";
        return BARS.matcher(it.file == null ? "" : it.file.getFileName().toString().replaceFirst("\\.[^.]*$", "")).matches() || tags.containsKey("bpm") || tags.containsKey("tbpm") ? "Loops" : "One-shots";
    }

    private static Path sorted(Options o, Path pack, Item it, Map<String, String> tags, String kind) { return o.sort ? pack.resolve(sound(it, tags)).resolve(kind) : pack; }

    /** A name in a pack that no other sound has. The same piece of the same song gets the name it had before. */
    private static Path free(Path pack, Path dir, String name, String ext, Credit.Origin o, Set<Path> used) {
        for (int i = 1; ; i++) {
            Path p = dir.resolve(name + (i == 1 ? "" : " (" + i + ")") + ext);
            if (Files.exists(p) && !Credit.same(pack, p, o)) continue;
            if (used.add(Paths.get(p.toString().toLowerCase(Locale.ROOT)))) return p;
        }
    }

    /** Lists where these files came from, in each of their folders. Files that were already there are listed too. */
    private static void sources(Item it, List<Job> jobs, Map<String, String> tags, Path pack) throws IOException {
        Map<Path, Map<String, Credit.Origin>> all = new LinkedHashMap<>();
        for (Job j : jobs) {
            boolean part = j.start > 0 || j.end != null;
            Credit.Origin o = origin(it, tags, j.start, j.end);
            if (pack != null || part || o.link() != null) all.computeIfAbsent(pack != null ? pack : j.out.getParent(), k -> new LinkedHashMap<>()).put(Credit.name(pack != null ? pack : j.out.getParent(), j.out), o);
        }
        for (var e : all.entrySet()) Credit.write(e.getKey(), e.getValue(), null);
    }

    /** A finished file. mark is the track it was cut from, or null for a whole file or an intro. */
    record Saved(Path file, Mark mark) { }

    /** The picture for each file, written once even if many tracks share it. */
    private static Map<Job, Path> covers(Item it, List<Job> jobs, Options o, Path tmp, BiConsumer<String, Double> status, BooleanSupplier cancel) throws IOException, InterruptedException {
        if (jobs.stream().anyMatch(j -> j.cover(it).missing(it, j.mark, o.art))) status.accept("Looking up pictures on Deezer…", -1.0);
        jobs.parallelStream().forEach(j -> { if (!cancel.getAsBoolean()) j.cover(it).find(it, j.mark, o.art); });
        if (cancel.getAsBoolean()) throw new InterruptedException("Cancelled");
        if (it.file == null && o.art != Cover.Mode.NONE) YouTube.art(it);
        Map<Job, Path> out = new HashMap<>();
        Map<byte[], Path> files = new IdentityHashMap<>();
        for (Job j : jobs) {
            byte[] b = j.cover(it).image(it, j.mark, o.art, true);
            if (b == null) continue;
            Path p = files.get(b);
            if (p == null) {
                byte[] x = o.square && crops(it, b) ? jpeg(b, true, it.file == null) : b;
                files.put(b, p = tmp.resolve("cover" + files.size() + ".jpg"));
                Files.write(p, x == null ? b : x);
            }
            out.put(j, p);
        }
        return out;
    }

    private record Job(Path out, double start, Double end, String meta, boolean full, Mark mark) {
        Cover cover(Item it) { return mark == null ? it.cover : mark.cover; }
        /** The filter for its fades, or null. */
        String fade(double total) {
            if (mark == null || mark.fadeIn <= 0 && mark.fadeOut <= 0) return null;
            double length = (end != null ? end : total > start ? total : Double.MAX_VALUE) - start;
            double[] x = fades(mark.fadeIn, mark.fadeOut, length);
            List<String> l = new ArrayList<>();
            if (x[0] > 0) l.add("afade=t=in:st=0:d=" + sec(x[0]));
            if (x[1] > 0 && length < 1e9) l.add("afade=t=out:st=" + sec(length - x[1]) + ":d=" + sec(x[1]));
            return l.isEmpty() ? null : String.join(",", l);
        }
    }

    /** Sound that is changed can't be copied as it is, so it is written again in the same kind, at high quality. */
    private static List<String> again(String ext) {
        return switch (ext) {
            case "mp3" -> List.of("-c:a", "libmp3lame", "-b:a", "320k");
            case "m4a" -> List.of("-c:a", "aac", "-b:a", "256k");
            case "ogg" -> List.of("-c:a", "libvorbis", "-q:a", "8");
            case "opus" -> List.of("-c:a", "libopus", "-b:a", "192k");
            default -> List.of("-c:a", "flac");
        };
    }

    /** Ways to cut Ogg sound: without what comes before the cut, while reading, and written again. ffmpeg 9.1 keeps up to several seconds from before the cut unless it is told not to. */
    enum Way { STRICT, READ, AGAIN }
    static List<Way> ways = List.of(Way.values());

    /** Whether a piece is as long as it should be when played. A cut that went wrong gives no error. */
    private static boolean right(Path piece, double want, BooleanSupplier cancel) throws InterruptedException {
        double[] got = {0};
        try {
            Tools.run(List.of(Tools.need("ffmpeg").toString(), "-loglevel", "error", "-nostdin", "-i", piece.toString(), "-map", "0:a:0", "-af", "asetpts=N/SR/TB", "-f", "null", "-progress", "pipe:1", "-"),
                    l -> { if (l.matches("out_time_us=\\d+")) got[0] = Long.parseLong(l.substring(12)) / 1e6; }, cancel);
        } catch (IOException e) { return false; }
        return want > 1e6 ? got[0] > 0 : got[0] > want * 0.5 && Math.abs(got[0] - want) < Math.max(0.5, want * 0.02);
    }

    /** Runs a few ffmpeg processes side by side; each writes to a temporary name first, so no half files are left. */
    private static void write(List<Job> jobs, Path source, Map<Job, Path> covers, Format f, String ext, boolean sameAudio, Path tmp, BiConsumer<String, Double> status, BooleanSupplier cancel)
            throws IOException, InterruptedException {
        String ffmpeg = Tools.need("ffmpeg").toString();
        // Cuts in these files would land up to a second off, so their audio is first moved, untouched, into a container with exact times.
        boolean ogg = Set.of("ogg", "opus").contains(Media.ext(source)) && jobs.stream().anyMatch(j -> j.start > 0 || j.end != null);
        Path audio = ogg ? tmp.resolve("exact.mka") : source;
        if (ogg) Tools.run(List.of(ffmpeg, "-loglevel", "error", "-nostdin", "-y", "-i", source.toString(), "-map", "0:a:0", "-c", "copy", audio.toString()), l -> { }, cancel);
        double whole = 0; // exactly, since a fade out of the last track has to end with the sound
        if (ogg || jobs.stream().anyMatch(j -> j.end == null && j.mark != null && j.mark.fadeOut > 0)) whole = Media.length(audio, cancel);
        double total = whole;
        ExecutorService ex = Executors.newFixedThreadPool(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)));
        AtomicBoolean failed = new AtomicBoolean();
        BooleanSupplier stop = () -> cancel.getAsBoolean() || failed.get();
        try {
            List<Future<?>> fs = new ArrayList<>();
            AtomicInteger done = new AtomicInteger();
            status.accept("Writing files…", 0.0);
            for (int i = 0; i < jobs.size(); i++) {
                Job j = jobs.get(i);
                Path cover = covers.get(j);
                Path mf = tmp.resolve("meta" + i + ".txt"), part = tmp.resolve("out" + i + "." + ext);
                fs.add(ex.submit(() -> {
                    if (stop.getAsBoolean()) throw new InterruptedException();
                    Files.writeString(mf, Set.of("flac", "ogg", "opus").contains(ext) ? chapterTags(j.meta) : Credit.fit(j.meta, ext), StandardCharsets.UTF_8);
                    String fade = j.fade(total);
                    boolean copy = ogg && fade == null && f.codec(ext, source).contains("copy");
                    for (Way way : copy ? ways : List.of(Way.AGAIN)) {
                        List<String> c = new ArrayList<>(List.of(ffmpeg, "-hide_banner", "-loglevel", "error", "-nostdin", "-y"));
                        List<String> range = new ArrayList<>();
                        if (j.start > 0) range.addAll(List.of("-ss", sec(j.start)));
                        if (j.end != null) range.addAll(List.of("-t", sec(j.end - j.start)));
                        if (way != Way.READ) c.addAll(range);
                        c.addAll(List.of("-i", audio.toString(), "-f", "ffmetadata", "-i", mf.toString()));
                        if (cover != null) c.addAll(List.of("-i", cover.toString()));
                        c.addAll(List.of("-map", "0:a:0", "-map_metadata", "1", "-map_metadata:s:a", ext.equals("ogg") || ext.equals("opus") ? "1:g" : "-1", "-map_chapters", "1"));
                        if (cover != null) c.addAll(List.of("-map", "2:v:0", "-c:v", "copy", "-disposition:v:0", "attached_pic",
                                "-metadata:s:v", "title=Album cover", "-metadata:s:v", "comment=Cover (front)"));
                        if (fade != null) c.addAll(List.of("-af", fade));
                        c.addAll(copy && way == Way.AGAIN || fade != null && f == Format.SAME ? again(ext) : f.codec(ext, source));
                        if (ext.equals("mp3")) c.addAll(List.of("-id3v2_version", "3"));
                        if (ext.equals("m4a")) c.addAll(List.of("-movflags", "+faststart"));
                        if (way == Way.STRICT && j.start > 0) c.addAll(List.of("-copypriorss", "0"));
                        if (way == Way.READ) c.addAll(range);
                        c.add(part.toString());
                        try { Tools.run(c, l -> { }, stop); } catch (IOException e) { failed.set(true); throw e; }
                        if (!copy || right(part, j.end != null || total > j.start ? (j.end != null && (total <= 0 || j.end < total) ? j.end : total) - j.start : Double.MAX_VALUE, stop)) break;
                    }
                    try {
                        Files.createDirectories(j.out.getParent());
                        var before = sameAudio && Files.exists(j.out) ? Files.getLastModifiedTime(j.out) : null; // so its stems still count as up to date
                        Files.move(part, j.out, StandardCopyOption.REPLACE_EXISTING);
                        if (before != null) Files.setLastModifiedTime(j.out, before);
                    } catch (IOException e) { failed.set(true); throw e; }
                    int k = done.incrementAndGet();
                    status.accept("Writing files… " + k + "/" + jobs.size(), (double) k / jobs.size());
                    return null;
                }));
            }
            IOException err = null;
            boolean stopped = false;
            for (Future<?> x : fs) {
                try { x.get(); } catch (ExecutionException e) {
                    if (e.getCause() instanceof IOException io) { if (err == null) err = io; }
                    else if (e.getCause() instanceof InterruptedException) stopped = true;
                    else throw new IOException(e.getCause());
                }
            }
            if (err != null) throw err;
            if (stopped) throw new InterruptedException("Cancelled");
        } finally {
            failed.set(true);
            ex.shutdown();
            ex.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    // ------------------------------------------------------------------ tags, art, lists

    /** Set by the app, or about the old file rather than the music. */
    private static final Set<String> OURS = Set.of("title", "artist", "album", "album_artist", "date", "year", "track", "encoder", "encoded_by", "major_brand",
            "minor_version", "compatible_brands", "creation_time", "cuesheet", "handler_name", "vendor_id", "language", "duration");

    /** all = keep every other tag the file had; a cut track only keeps the genre. */
    static String meta(String title, String artist, String album, String albumArtist, String year, String track, Map<String, String> old, boolean all, List<Seg> chapters, double total) {
        StringBuilder b = new StringBuilder(";FFMETADATA1\n");
        String[][] kv = {{"title", title}, {"artist", artist}, {"album", album}, {"album_artist", albumArtist}, {"date", year}, {"track", track}};
        for (String[] p : kv) if (p[1] != null && !p[1].isBlank()) b.append(p[0]).append('=').append(esc(p[1])).append('\n');
        old.forEach((k, v) -> { if (!v.isBlank() && (all ? !OURS.contains(k) : k.equals("genre"))) b.append(esc(k)).append('=').append(esc(v)).append('\n'); });
        for (Seg s : chapters) {
            double end = s.end() != null ? s.end() : Math.max(total, s.start() + 1);
            b.append("[CHAPTER]\nTIMEBASE=1/1000\nSTART=").append(Math.round(s.start() * 1000)).append("\nEND=").append(Math.round(end * 1000))
                    .append("\ntitle=").append(esc(s.display())).append('\n');
        }
        return b.toString();
    }

    /** ffmpeg can't store chapters in FLAC and OGG, and rounds their times wrongly in OPUS, so they go in as CHAPTER001 tags, which many players understand. */
    static String chapterTags(String meta) {
        Map<String, String> tags = new LinkedHashMap<>();
        List<Mark> ch = new ArrayList<>();
        Media.metadata(List.of(meta.split("\n")), tags, ch);
        if (ch.isEmpty()) return meta;
        StringBuilder b = new StringBuilder(meta.substring(0, meta.indexOf("[CHAPTER]")));
        for (int i = 0; i < ch.size(); i++) {
            long ms = Math.round(ch.get(i).start * 1000);
            b.append(String.format("CHAPTER%03d=%02d:%02d:%02d.%03d\nCHAPTER%03dNAME=%s\n", i + 1, ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000, i + 1, esc(ch.get(i).title)));
        }
        return b.toString();
    }

    private static String esc(String s) { return s.replaceAll("([=;#\\\\])", "\\\\$1").replaceAll("\\R", "\\\\\n"); }

    /** Whether "Square" is about this picture. For links that is only the site's own one, which has bars or background at the sides. */
    static boolean crops(Item it, byte[] b) { return it.file != null || b == it.art || b == it.thumb; }

    static byte[] jpeg(byte[] raw, boolean square) { return jpeg(raw, square, false); }

    /** Re-saves an image as JPEG, optionally removing YouTube's letterbox bars and cropping to the middle square. */
    static byte[] jpeg(byte[] raw, boolean square, boolean bars) {
        try {
            BufferedImage b = ImageIO.read(new ByteArrayInputStream(raw));
            if (b == null) return null;
            int w = b.getWidth(), h = b.getHeight();
            if (bars && w * 3 == h * 4) { int nh = w * 9 / 16; b = b.getSubimage(0, (h - nh) / 2, w, nh); h = nh; }
            if (square) { int s = Math.min(w, h); b = b.getSubimage((w - s) / 2, (h - s) / 2, s, s); w = h = s; }
            BufferedImage rgb = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = rgb.createGraphics();
            g.setColor(Color.WHITE); g.fillRect(0, 0, w, h);
            g.drawImage(b, 0, 0, null);
            g.dispose();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            ImageWriter wr = ImageIO.getImageWritersByFormatName("jpg").next();
            ImageWriteParam p = wr.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(0.92f);
            try (MemoryCacheImageOutputStream os = new MemoryCacheImageOutputStream(bo)) {
                wr.setOutput(os);
                wr.write(null, new IIOImage(rgb, null, null), p);
            } finally { wr.dispose(); }
            return bo.toByteArray();
        } catch (IOException e) { return null; }
    }

    static void m3u(Path file, List<Path> tracks) throws IOException {
        StringBuilder b = new StringBuilder("#EXTM3U\n");
        for (Path t : tracks) b.append(file.getParent().relativize(t)).append('\n');
        Files.createDirectories(file.getParent());
        Files.writeString(file, b, StandardCharsets.UTF_8);
    }

    static String cue(String file, Item it, List<Seg> segs) {
        StringBuilder b = new StringBuilder();
        b.append("PERFORMER \"").append(q(it.by())).append("\"\nTITLE \"").append(q(it.mix())).append("\"\nFILE \"").append(q(file))
                .append(file.endsWith(".mp3") ? "\" MP3\n" : "\" WAVE\n");
        int i = 1;
        for (Seg s : segs) {
            long f = Math.round(s.start() * 75);
            b.append(String.format("  TRACK %02d AUDIO\n    TITLE \"%s\"\n    PERFORMER \"%s\"\n    INDEX 01 %02d:%02d:%02d\n",
                    i++, q(s.title()), q(s.artist()), f / 75 / 60, f / 75 % 60, f % 75));
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ names

    static String name(String pattern, String nn, String artist, String title, String album) {
        // Drop the tokens that have no value together with the separator after them.
        String p = pattern;
        if (nn.isEmpty()) p = p.replaceAll("\\{nn}[\\s.\\-_]*", "");
        if (artist == null || artist.isBlank()) p = p.replaceAll("\\{artist}[\\s.\\-_]*", "");
        Map<String, String> v = Map.of("nn", nn, "artist", artist == null ? "" : artist, "title", title == null || title.isBlank() ? "Untitled" : title, "album", album == null ? "" : album);
        String r = java.util.regex.Pattern.compile("\\{(nn|artist|title|album)}").matcher(p)
                .replaceAll(m -> java.util.regex.Matcher.quoteReplacement(v.get(m.group(1))));
        return safe(r, 140);
    }

    private static Path unique(Path p, Set<Path> used) {
        String f = p.getFileName().toString();
        int dot = f.lastIndexOf('.');
        Path r = p;
        for (int i = 2; !used.add(Paths.get(r.toString().toLowerCase(Locale.ROOT))); i++)
            r = p.resolveSibling(f.substring(0, dot) + " (" + i + ")" + f.substring(dot));
        return r;
    }

    static String safe(String name, int max) {
        String s = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").replaceAll("\\s+", " ").trim();
        if (s.length() > max) s = s.substring(0, Character.isHighSurrogate(s.charAt(max - 1)) ? max - 1 : max);
        s = s.replaceAll("[. ]+$", "");
        if (s.matches("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?")) s = "_" + s;
        return s.isEmpty() ? "untitled" : s;
    }

    static String hms(double sec) {
        long s = Math.round(sec);
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
    }

    private static String sec(double s) { return String.format(Locale.ROOT, "%.6f", s); }
    static String q(String s) { return s == null ? "" : s.replace('"', '\''); }

    static void deleteTree(Path dir) {
        try (var st = Files.walk(dir)) {
            st.sorted(Comparator.reverseOrder()).forEach(p -> { try { Files.delete(p); } catch (IOException ignored) { } });
        } catch (IOException ignored) { }
    }
}
