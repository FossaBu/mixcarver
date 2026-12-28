package mixcarver;

import mixcarver.Model.*;
import java.util.*;

/** Offline checks. Run with test.bat. */
public final class SelfTest {
    static int bad = 0;
    static void eq(String what, Object got, Object want) {
        if (!Objects.equals(got, want)) { bad++; System.out.println("FAIL " + what + "\n  got  " + got + "\n  want " + want); }
    }
    static String show(List<Mark> l) {
        StringBuilder b = new StringBuilder();
        for (Mark m : l) b.append((int) m.start).append('|').append(m.artist).append('|').append(m.title).append(';');
        return b.toString();
    }
    static String p(String t, double dur) { return show(Timestamps.parse(t, dur, "Ch")); }

    static String names(javax.swing.JPopupMenu m) {
        var s = new java.util.StringJoiner(" ");
        for (var c : m.getComponents()) if (c instanceof javax.swing.JMenuItem i) s.add(i.getText().equals("Paste") ? "Paste" : i.getText() + ":" + i.isEnabled());
        return s.toString();
    }

    public static void main(String[] a) throws Exception {
        long began = System.nanoTime();
        var said = new ArrayList<String>();
        Tools.run(List.of("cmd.exe", "/c", "echo hello& start /b ping -n 12 127.0.0.1 >&2"), said::add, () -> false);
        eq("left-behind process", said + " " + ((System.nanoTime() - began) / 1e9 < 9), "[hello] true");
        var words = new javax.swing.JTextField("some words");
        eq("text menu", names(Ui.editMenu(words)), "Cut:false Copy:false Paste Select all:true");
        words.selectAll();
        eq("text menu, selected", names(Ui.editMenu(words)), "Cut:true Copy:true Paste Select all:true");
        words.setEditable(false);
        eq("text menu, fixed text", names(Ui.editMenu(words)), "Copy:true Select all:true");
        String want = "0|A|One;200|B|Two;3700|C|Three;";
        eq("time first", p("Tracklist:\n0:00 A - One\n3:20 B - Two\n1:01:40 C - Three\nThanks!", 4000), want);
        eq("numbered", p("01. [00:00] A - One\n02. [03:20] B – Two\n03. [1:01:40] C — Three", 4000), want);
        eq("time last", p("A - One 0:00\nB - Two (3:20)\nC - Three | 1:01:40", 4000), want);
        eq("ranges", p("0:00 - 3:20 A - One\n3:20 - 1:01:40 B - Two\n1:01:40 - 1:06:00 C - Three", 4000), want);
        eq("own line", p("0:00\nA - One\n\n3:20\nB - Two\n1:01:40\nC - Three", 4000), want);
        eq("lengths", p("1. A - One 3:20\n2. B - Two 3:00\n3. C - Three 4:00", 620), "0|A|One;200|B|Two;380|C|Three;");
        eq("no artist", p("0:00 One\n3:20 Two", 400), "0|Ch|One;200|Ch|Two;");
        eq("digit titles", p("0:00 99 Bottles\n3:20 7 Days\n5:00 1-800", 400), "0|Ch|99 Bottles;200|Ch|7 Days;300|Ch|1-800;");
        eq("chatter", p("3:20 is the best bit, 1:10 too\nand 2:00", 400), "");
        eq("past the end", p("0:00 One\n3:20 Two\n50:00 Three", 400), "0|Ch|One;200|Ch|Two;");
        eq("symbols", p("0:00 ✘ One\n3:20 🎵 Two ▶", 400), "0|Ch|One;200|Ch|Two;");
        eq("plain text", p("Out 12.12.2024, 16:9 video", 400), "");
        eq("time typed", Timestamps.parseTime("1:03:20"), 3800.0);
        eq("minutes typed", Timestamps.parseTime("63"), 3780.0);
        eq("not a time", Timestamps.parseTime("abc"), null);


        eq("name", Exporter.name("{nn} - {artist} - {title}", "", "Aa/Bb", "X.Y.Z.", ""), "Aa_Bb - X.Y.Z");
        eq("name tokens in data", Exporter.name("{artist} - {title}", "", "{title}", "$1 x", ""), "{title} - $1 x");
        eq("reserved", Exporter.safe("CON", 50), "_CON");
        eq("escape", Exporter.meta("a=b;c#d\\e\nf", "", "", "", "", "", java.util.Map.of("genre", "X", "encoder", "Y"), true, List.of(), 0), ";FFMETADATA1\ntitle=a\\=b\\;c\\#d\\\\e\\\nf\ngenre=X\n");
        files();

        Item it = new Item(java.nio.file.Path.of("x.mp3"));
        it.duration = 1000; it.artist = "Ch"; it.use = "x";
        it.lists.put("x", new ArrayList<>(List.of(new Mark(30, "A", "1"), new Mark(200, "B", "2"), new Mark(5000, "C", "3"))));
        List<Exporter.Seg> s = Exporter.segments(it, 0);
        eq("intro + drop past end", s.size(), 3);
        eq("intro end", s.get(0).end(), 30.0);
        eq("last runs to end", s.get(2).end(), null);
        eq("auto cut", it.cut(), true);
        it.duration = 300; eq("short not auto cut", it.cut(), false);

        stems();

        String h = "a".repeat(64);
        eq("sha list", Tools.checksum(h + "  tool.exe\n" + "b".repeat(64) + "  tool_x86.exe", "tool.exe"), h);
        eq("sha ps", Tools.checksum("Algorithm : SHA256\nHash      : " + h + "\nPath      : C:\\x\\f.zip", "f.zip"), h);
        eq("sha absent", Tools.checksum(h + "  other.exe", "tool.exe"), null);
        System.out.println(bad == 0 ? "All checks passed." : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }

    private static java.util.Map<String, String> tag(String album, String artist) { return java.util.Map.of("album", album, "artist", artist); }

    /** The file side of keeping stem versions apart, with empty stand-in files. */
    static void stems() throws Exception {
        eq("rough times", Stems.about(8.6) + "|" + Stems.about(43) + "|" + Stems.about(152) + "|" + Stems.about(1065) + "|" + Stems.about(6900), "9 seconds|45 seconds|2.5 minutes|18 minutes|2 hours");
        eq("effort", Math.round(Stems.effort(Stems.Kind.FOUR, Stems.Quality.NORMAL)) + " " + Math.round(Stems.effort(Stems.Kind.FOUR, Stems.Quality.MAX)) + " " + Math.round(Stems.effort(Stems.Kind.BEST, Stems.Quality.MAX)), "1 15 60");
        var K = Stems.Kind.VOCALS; var F = Stems.Format.FLAC; var N = Stems.Quality.NORMAL; var M = Stems.Quality.MAX;
        java.nio.file.Path at = java.nio.file.Files.createTempDirectory("mixcarver-album-");
        try {
            var alb = at.resolve("Album - Brothers Grimm");
            eq("album with guests", Stems.albums(alb, List.of(tag("Brothers Grimm", "Drapht"), tag("Album - Brothers Grimm", "Drapht, Dazastah"), tag("Brothers Grimm (Deluxe)", "Drapht feat. X"))).toString(), "[Brothers Grimm - Drapht, Brothers Grimm - Drapht, Brothers Grimm - Drapht]");
            eq("various artists", Stems.albums(alb, List.of(tag("Brothers Grimm", "A"), tag("Brothers Grimm", "B"), tag("Brothers Grimm", "C"))).get(0), "Brothers Grimm");
            eq("mixed playlist", Stems.albums(at.resolve("Road trip"), List.of(tag("X", "A"), tag("X", "A"), tag("Y", "B"))).toString(), "[Road trip, Road trip, Road trip]");
            eq("two albums side by side", Stems.albums(at.resolve("Music"), List.of(tag("X", "A"), tag("Y", "B"), tag("X", "A"), tag("Y", "B"))).toString(), "[X - A, Y - B, X - A, Y - B]");
            eq("no tags", Stems.albums(at.resolve("Singles"), List.of(java.util.Map.of())).toString(), "[Singles]");
            eq("like the folder", Stems.albums(alb, List.of(tag("Brothers Grimm", "Drapht"))).toString(), "[Brothers Grimm - Drapht]");
            java.nio.file.Files.createDirectories(alb.resolve("Stems/Brothers Grimm - Drapht (Vocals)"));
            eq("one more song joins the album", Stems.albums(alb, List.of(tag("Brothers Grimm", "Someone Else"))).toString(), "[Brothers Grimm - Drapht]");
        } finally { Exporter.deleteTree(at); }
        Stems.Folders was = Stems.folders;
        try { for (Stems.Folders own : Stems.Folders.values()) {
            Stems.folders = own;
            java.nio.file.Path root = java.nio.file.Files.createTempDirectory("mixcarver-test-"), song = root.resolve("01 - A = B (Live).m4a"), all = root.resolve("Stems");
            java.nio.file.Path old = all.resolve("01 - A = B (Live)"), dir = own == Stems.Folders.SONG ? old : own == Stems.Folders.STEM ? all.resolve("Vocals") : all;
            String a = "01 - A = B (Live) (Vocals).flac";
            try {
                java.nio.file.Files.createFile(song);
                Stems.Job max = new Stems.Job(song, Stems.Recipe.all(K, M, F)), high = new Stems.Job(song, Stems.Recipe.all(K, Stems.Quality.HIGH, F));
                eq("names", String.join("|", max.recipe().parts().stream().map(max::file).toList()), a + "|01 - A = B (Live) (Instrumental).flac");
                eq("no stems, no clash", Stems.clash(max), null); eq("nothing to rename", Stems.adopt(max), false);
                java.nio.file.Files.createDirectories(old);
                for (String f : List.of("Vocals.flac", "Instrumental.flac", "Vocals.wav", "my notes.txt")) java.nio.file.Files.writeString(old.resolve(f), "old " + f);
                java.nio.file.Files.writeString(old.resolve("stems.txt"), "Vocals.flac = htdemucs HIGH\nInstrumental.flac = htdemucs HIGH\n");
                eq("renamed", Stems.adopt(max), true); eq("once", Stems.adopt(max), false);
                eq("same content", java.nio.file.Files.readString(dir.resolve(a)), "old Vocals.flac");
                eq("old names gone", java.nio.file.Files.exists(old.resolve("Vocals.flac")), false);
                eq("own files stay", java.nio.file.Files.exists(old.resolve("my notes.txt")), true);
                eq("clash", Stems.clash(max), "htdemucs HIGH"); eq("same settings", Stems.clash(high), null);
                eq("done", Stems.done(high), true); eq("not done", Stems.done(max), false);
                eq("other format is no clash", Stems.clash(new Stems.Job(song, Stems.Recipe.all(K, M, Stems.Format.MP3))), null);
                eq("other model clashes", Stems.clash(new Stems.Job(song, Stems.Recipe.all(Stems.Kind.BEST, Stems.Quality.HIGH, F))), "htdemucs HIGH");
                eq("not separated yet", Stems.target(max, "Vocals"), dir);
                java.nio.file.Path other = root.resolve("02 - C.m4a");
                java.nio.file.Files.createFile(other);
                Stems.Job next = new Stems.Job(other, max.recipe());
                java.nio.file.Files.createDirectories(next.home("Vocals"));
                java.nio.file.Files.writeString(next.home("Vocals").resolve("02 - C (Vocals).flac"), "c");
                Stems.separate(max);
                eq("moved", java.nio.file.Files.readString(dir.resolve("High quality").resolve(a)), "old Vocals.flac");
                eq("no note means normal", java.nio.file.Files.exists(dir.resolve("Normal quality/01 - A = B (Live) (Vocals).wav")), true);
                eq("own folder", Stems.target(max, "Vocals"), dir.resolve("Maximum quality"));
                eq("best folder", Stems.target(new Stems.Job(song, Stems.Recipe.all(Stems.Kind.BEST, M, F)), "Vocals"), dir.resolve("Best model, Maximum quality"));
                eq("no more questions", Stems.clash(max), null); eq("still done", Stems.done(high), true); eq("new still to do", Stems.done(max), false);
                eq("other songs stay together", Stems.target(next, "Vocals"), next.home("Vocals")); eq("and in place", java.nio.file.Files.exists(next.home("Vocals").resolve("02 - C (Vocals).flac")), true);
                // The folder option changes: everything follows, versions included, and goes back again.
                for (Stems.Folders f : Stems.Folders.values()) if (f != own) {
                Stems.Job flip = new Stems.Job(song, high.recipe(), f, "Some album");
                eq("follows the option", Stems.adopt(flip), true); eq("done there too", Stems.done(flip), true); eq("not here", Stems.done(high), false);
                eq("and back", Stems.adopt(high), true); eq("done again", Stems.done(high), true); }
                // Never over a file that is already there.
                java.nio.file.Files.createDirectories(old.resolve("High quality"));
                java.nio.file.Files.writeString(old.resolve("High quality/Vocals.flac"), "second");
                Stems.adopt(high);
                eq("nothing overwritten", java.nio.file.Files.readString(dir.resolve("High quality").resolve(a)) + "|" + java.nio.file.Files.readString(old.resolve("High quality/Vocals.flac")), "old Vocals.flac|second");
            } finally { Exporter.deleteTree(root); }
        } } finally { Stems.folders = was; }
    }

    static void files() {
        String cue = "\uFEFFPERFORMER \"DJ\"\nTITLE \"Mix\"\nFILE \"my mix.wav\" WAVE\n  TRACK 01 AUDIO\n    TITLE \"One \"\"x\"\"\"\n    INDEX 01 00:00:00\n"
                + "  TRACK 02 AUDIO\n    TITLE \"Two\"\n    PERFORMER \"Bob\"\n    INDEX 00 03:18:00\n    INDEX 01 63:20:37\n";
        var m = Media.cue(cue);
        eq("cue file", m.keySet().toString(), "[my mix.wav]");
        eq("cue tracks", show(m.get("my mix.wav")), "0|DJ|One \"\"x\"\";3800|Bob|Two;");
        eq("not a cue", Media.cue("0:00 A - B\n3:20 C - D").isEmpty(), true);
        var tags = new java.util.LinkedHashMap<String, String>();
        var ch = new ArrayList<Mark>();
        Media.metadata(List.of(";FFMETADATA1", "Title=a\\=b\\", "second", "[STREAM]", "title=no", "[CHAPTER]", "TIMEBASE=1/1000", "START=1500", "END=9", "title=Ch\\;1"), tags, ch);
        eq("tags", tags.toString(), "{title=a=b\nsecond}");
        eq("chapter", ch.get(0).start + ch.get(0).title, "1.5Ch;1");
        eq("time shown", Timestamps.show(200.4933) + " " + Timestamps.show(200) + " " + Timestamps.show(59.999), "3:20.49 3:20 1:00");
        for (String[] t : new String[][]{{"NVIDIA GeForce RTX 3090, 24576, 610.88, 8.6", "cu130"}, {"NVIDIA GeForce GTX 1080, 8192, 581.15, 6.1", "cu126"}, {"NVIDIA GeForce RTX 2060, 6144, 552.22, 7.5", "cu126"},
                {"NVIDIA GeForce RTX 5070, 12282, 576.02, 12.0", "cu128"}, {"NVIDIA GeForce GTX 1650, 4096, 591.44, 7.5", "cu130"}, {"NVIDIA GeForce GT 1030, 2048, 581.15, 6.1", "cu126"}, {"NVIDIA GeForce GTX 780, 3072, 475.14, 3.5", "cpu"}})
            eq(t[0], Stems.build(Stems.card(t[0])), t[1]);
        var six = new Stems.Recipe(Stems.Kind.SIX, List.of("Drums", "Bass"), Stems.Quality.HIGH, Stems.Format.WAV);
        var four = Stems.Recipe.all(Stems.Kind.FOUR, Stems.Quality.NORMAL, Stems.Format.FLAC);
        var vox = Stems.Recipe.all(Stems.Kind.VOCALS, Stems.Quality.NORMAL, Stems.Format.FLAC);
        var sharp = new Ui.Sharp(56, Ui::icon);
        eq("sharp when enlarged", sharp.getWidth(null) + " " + sharp.getResolutionVariant(70, 70).getWidth(null) + " " + sharp.getResolutionVariant(112, 112).getWidth(null), "56 70 112");
        var wide = new java.awt.image.BufferedImage(1600, 900, 1);
        var cover = new Ui.Sharp(500, n -> Pictures.fit(wide, n)).getResolutionVariant(750, 422);
        eq("wide picture", cover.getWidth(null) + "x" + cover.getHeight(null), "750x422");
        eq("stem text, longest", Stems.Recipe.all(Stems.Kind.FOUR, Stems.Quality.MAX, Stems.Format.FLAC).brief(), "4 stems · Max · FLAC");
        eq("stem text", six.brief() + "|" + four.brief(), "Drums, Bass · High · WAV 24-bit|4 stems · FLAC");
        var js = new ArrayList<Stems.Job>();
        for (int i = 0; i < 12; i++) js.add(new Stems.Job(java.nio.file.Path.of(i + ".mp3"), i == 1 ? six : i == 2 ? vox : four));
        eq("stem batches", Stems.batches(js).stream().map(b -> b.size()).toList().toString(), "[10, 1, 1]");
        eq("no card", Stems.build(null) + Stems.card("Failed"), "cpunull");
        eq("wav becomes flac", Exporter.Format.SAME.ext(java.nio.file.Path.of("a.WAV")), "flac");
    }
}
