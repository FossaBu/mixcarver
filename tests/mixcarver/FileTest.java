package mixcarver;

import mixcarver.Model.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/**
 * Makes a mix where every track is a different tone, runs it through each format, and listens to both ends of every cut.
 * Nothing is downloaded and no music is involved. Usage: FileTest <empty work folder>
 */
public final class FileTest {
    static final double[] AT = {0, 125.5, 251.2, 380, 500.04}; static final double END = 660;
    static final int[] HZ = {300, 500, 800, 1100, 1500};
    static int bad;
    static synchronized void check(String what, boolean ok, Object info) { if (!ok) { bad++; System.out.println("FAIL " + what + ": " + info); } }
    static void ff(String... a) throws Exception { List<String> c = new ArrayList<>(List.of(Tools.need("ffmpeg").toString(), "-loglevel", "error", "-nostdin", "-y")); c.addAll(List.of(a)); Tools.run(c, l -> { }, () -> false); }

    /** The pitch of 0.2 seconds of a file, by counting waves. from < 0 counts back from the end. */
    static double pitch(Path f, double from) throws Exception {
        Path raw = Files.createTempFile("tone", ".raw");
        try {
            ff("-i", f.toString(), "-map", "0:a:0", "-ac", "1", "-ar", "44100", "-f", "s16le", raw.toString());
            byte[] b = Files.readAllBytes(raw);
            int total = b.length / 2, n = 8820, s = from < 0 ? total + (int) (from * 44100) : (int) (from * 44100), waves = 0;
            int last = 0;
            for (int i = s; i < s + n; i++) { int v = (short) (b[2 * i] & 255 | b[2 * i + 1] << 8); if (v == 0) continue; if (last < 0 && v > 0) waves++; last = v; }
            return waves / 0.2;
        } finally { Files.delete(raw); }
    }

    static Item read(Path p) throws Exception { Item it = new Item(p); Media.read(it, () -> false); return it; }

    static void run(Path dir, Path mix, Exporter.Format f, boolean full) throws Exception {
        String what = Media.ext(mix) + " -> " + f;
        Item it = read(mix);
        check(what + " length", Math.abs(it.duration - END) < 0.2, it.duration);
        check(what + " tracks", it.marks().size() == 5 && it.cut(), it.lists.keySet() + " " + it.marks().size());
        check(what + " tags", it.title.equals("Test = Mix; #1") && it.artist.equals("DJ Ünï") && it.year.equals("2024"), it.title + "|" + it.artist + "|" + it.year);
        Exporter.Options o = new Exporter.Options();
        o.outDir = dir.resolve("out-" + Media.ext(mix) + "-" + f.name()); o.format = f; o.full = full;
        Set<Path> used = new HashSet<>();
        List<Path> out = Exporter.export(Source.files(), it, null, o, used, l -> { }, (a, b) -> { }, () -> false).stream().map(Exporter.Saved::file).toList();
        check(what + " files", out.size() == 5, out);
        double sum = 0;
        for (int i = 0; i < out.size(); i++) {
            Item t = read(out.get(i));
            sum += t.duration;
            double want = (i < 4 ? AT[i + 1] : END) - AT[i];
            check(what + " #" + (i + 1) + " length", Math.abs(t.duration - want) < (what.startsWith("opus") ? 0.25 : 0.12), t.duration + " not " + want);
            double a = pitch(out.get(i), 0.15), z = pitch(out.get(i), -0.4);
            check(what + " #" + (i + 1) + " sound", Math.abs(a - HZ[i]) < 12 && Math.abs(z - HZ[i]) < 12, a + ".." + z + " not " + HZ[i]);
            check(what + " #" + (i + 1) + " tags", t.artist.equals("Artist " + i) && t.title.equals("Song " + i), t.artist + "|" + t.title);
            check(what + " #" + (i + 1) + " album", t.album.equals("Test = Mix; #1") && t.track.startsWith("" + (i + 1)) && "Techno".equals(t.tags.get("genre")), t.album + "|" + t.track + "|" + t.tags);
            boolean pic = !Set.of("ogg", "opus", "wav").contains(Media.ext(out.get(i)));
            check(what + " #" + (i + 1) + " cover", !pic || t.art != null, "none");
            check(what + " #" + (i + 1) + " no chapters", t.lists.isEmpty(), t.lists);
        }
        check(what + " total", Math.abs(sum - END) < 0.7, sum);
        if (full) {
            Path whole = out.get(0).getParent().resolveSibling("Test = Mix; #1." + Media.ext(out.get(0)));
            Item w = read(whole);
            check(what + " uncut", w.marks().size() == 5 && Math.abs(w.duration - END) < 0.3, w.lists.keySet() + " " + w.duration);
            check(what + " uncut cue", w.lists.containsKey("Cue sheet"), w.lists.keySet());
        }
        List<String> log = new ArrayList<>();
        Exporter.export(Source.files(), it, null, o, new HashSet<>(), log::add, (a, b) -> { }, () -> false);
        check(what + " second run skips", log.toString().contains("skipped"), log);
        System.out.println("done " + what);
    }

    public static void main(String[] a) throws Exception {
        Path dir = Files.createDirectories(Paths.get(a[0]));
        StringBuilder tone = new StringBuilder(), cue = new StringBuilder("PERFORMER \"DJ\"\nFILE \"mix.wav\" WAVE\n"), txt = new StringBuilder();
        StringBuilder meta = new StringBuilder(";FFMETADATA1\ntitle=Test \\= Mix\\; \\#1\nartist=DJ Ünï\ndate=2024-05-01\ngenre=Techno\ncomment=hello\n");
        for (int i = 0; i < 5; i++) {
            double e = i < 4 ? AT[i + 1] : END;
            tone.append(i > 0 ? "+" : "").append(String.format(Locale.ROOT, "between(t,%s,%s)*0.4*sin(2*PI*%d*t)", AT[i], e - 1e-6, HZ[i]));
            long f = Math.round(AT[i] * 75);
            cue.append(String.format("TRACK %02d AUDIO\nTITLE \"Song %d\"\nPERFORMER \"Artist %d\"\nINDEX 01 %02d:%02d:%02d\n", i + 1, i, i, f / 4500, f / 75 % 60, f % 75));
            meta.append(String.format("[CHAPTER]\nTIMEBASE=1/1000\nSTART=%d\nEND=%d\ntitle=Artist %d - Song %d\n", Math.round(AT[i] * 1000), Math.round(e * 1000), i, i));
            txt.append(Exporter.hms(AT[i])).append(" Artist ").append(i).append(" - Song ").append(i).append('\n');
        }
        Path m = dir.resolve("meta.txt"), src = dir.resolve("src.wav"), pic = dir.resolve("pic.png");
        Files.writeString(m, meta);
        ff("-f", "lavfi", "-i", "aevalsrc='" + tone + "':s=44100:d=" + END, "-c:a", "pcm_s16le", src.toString());
        ff("-f", "lavfi", "-i", "color=c=teal:s=640x480", "-frames:v", "1", pic.toString());
        List<Path> mixes = new ArrayList<>();
        // wav cannot hold chapters, so it gets a cue sheet; aac gets neither and has a text file
        for (String[] k : new String[][]{{"mp3", "libmp3lame", "1"}, {"m4a", "aac", "1"}, {"flac", "flac", "1"}, {"ogg", "libvorbis", "0"}, {"opus", "libopus", "0"}, {"wav", "pcm_s16le", "0"}, {"aiff", "pcm_s16be", "0"}}) {
            Path d = Files.createDirectories(dir.resolve("in-" + k[0])), f = d.resolve("mix." + k[0]);
            if (Set.of("flac", "ogg", "opus").contains(k[0])) { m = dir.resolve("meta-tags.txt"); Files.writeString(m, Exporter.chapterTags(meta.toString())); } else m = dir.resolve("meta.txt");
            List<String> c = new ArrayList<>(List.of("-i", src.toString(), "-f", "ffmetadata", "-i", m.toString()));
            if (k[2].equals("1")) c.addAll(List.of("-i", pic.toString()));
            c.addAll(List.of("-map", "0:a", "-map_metadata", "1", "-map_chapters", k[0].equals("aiff") || k[0].equals("wav") ? "-1" : "1"));
            if (k[2].equals("1")) c.addAll(List.of("-map", "2:v", "-c:v", "mjpeg", "-disposition:v:0", "attached_pic")); else Files.copy(pic, d.resolve("cover.png"));
            if (k[0].equals("aiff")) c.addAll(List.of("-write_id3v2", "1"));
            c.addAll(List.of("-c:a", k[1], f.toString()));
            ff(c.toArray(String[]::new));
            if (k[0].equals("wav") || k[0].equals("aiff")) Files.writeString(d.resolve("mix.cue"), cue);
            mixes.add(f);
        }
        System.out.println("made " + mixes.size() + " mixes");
        var ex = java.util.concurrent.Executors.newFixedThreadPool(4);
        List<java.util.concurrent.Future<?>> fs = new ArrayList<>();
        for (Path x : mixes) fs.add(ex.submit(() -> { run(dir, x, Exporter.Format.SAME, Set.of("mp3", "m4a", "flac").contains(Media.ext(x))); return null; }));
        for (Exporter.Format f : List.of(Exporter.Format.MP3_320, Exporter.Format.MP3_V0, Exporter.Format.FLAC, Exporter.Format.WAV)) fs.add(ex.submit(() -> { run(dir, mixes.get(f == Exporter.Format.FLAC || f == Exporter.Format.WAV ? 5 : 2), f, false); return null; }));
        for (var f : fs) try { f.get(); } catch (Exception e) { bad++; e.getCause().printStackTrace(System.out); }
        ex.shutdown();

        // a text file next to the audio, a folder and a cue sheet as input, and the original staying as it was
        Path d = Files.createDirectories(dir.resolve("in-txt")), p = d.resolve("DJ - Night.mp3");
        ff("-i", src.toString(), p.toString());
        Files.writeString(d.resolve("DJ - Night.txt"), txt);
        Item it = read(p);
        check("text file", "Text file".equals(it.use) && it.marks().size() == 5 && it.artist.equals("DJ") && it.title.equals("Night"), it.use + it.artist + it.title);
        check("collect cue", Media.collect(List.of(dir.resolve("in-wav/mix.cue")), 9).equals(List.of(dir.resolve("in-wav/mix.wav").toAbsolutePath())), Media.collect(List.of(dir.resolve("in-wav/mix.cue")), 9));
        check("collect folder", Media.collect(List.of(d), 9).size() == 1, "");
        byte[] before = Files.readAllBytes(p);
        Exporter.Options o = new Exporter.Options();
        o.outDir = d; o.pattern = "{artist} - {title}"; o.split = false; // would land exactly on the original
        List<Path> out = Exporter.export(Source.files(), it, null, o, new HashSet<>(Set.of(Paths.get(p.toString().toLowerCase(Locale.ROOT)))), l -> { }, (x, y) -> { }, () -> false).stream().map(Exporter.Saved::file).toList();
        check("original untouched", Arrays.equals(before, Files.readAllBytes(p)) && !out.get(0).equals(p), out);
        check("chapters kept", read(out.get(0)).lists.containsKey("Chapters"), out);
        System.out.println(bad == 0 ? "All file checks passed." : bad + " FAILED");
    }
}
