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

    /** Drags over a made-up recording whose pitch rises, so the pitch heard tells where it was taken from. */
    static void scrub() throws Exception {
        java.nio.file.Path f = java.nio.file.Files.createTempFile("mixcarver-", ".pcm");
        byte[] b = new byte[Scrub.RATE * 60 * 2];
        double ph = 0;
        for (int i = 0; i < b.length / 2; i++) { double t = i / (double) Scrub.RATE; ph += 2 * Math.PI * (200 + 10 * t) / Scrub.RATE; int v = (int) (12000 * Math.sin(ph)); b[i * 2] = (byte) v; b[i * 2 + 1] = (byte) (v >> 8); }
        java.nio.file.Files.write(f, b);
        for (double speed : new double[]{1, 2, 0.5, 0.25, 1.5, 4, -0.5, -1, -2, -4, 20, -20}) {
            Scrub s = new Scrub(f, 30);
            short[] out = new short[Scrub.OUT / 100];
            int cross = 0, n = 0; short last = 0; double loud = 0, jump = 0;
            for (int k = 0; k < 100; k++) {
                s.target = 30 + speed * k * 0.01;
                s.fill(out);
                if (k == 49) last = out[out.length - 1];
                if (k >= 50) for (short v : out) { if (v > 0 != last > 0) cross++; jump = Math.max(jump, Math.abs(v - last)); last = v; loud = Math.max(loud, Math.abs(v)); n++; }
            }
            double hz = cross / 2.0 * Scrub.OUT / n, want = 200 + 10 * (30 + speed * 0.75); // the recording's own pitch at that spot, whatever the speed
            eq("pitch at " + speed + " (" + Math.round(hz) + " for " + Math.round(want) + ")", Math.abs(hz - want) < want * 0.06 + 10 * (Math.abs(speed) > 4 ? Math.abs(speed) * 0.22 : 0), true); // far faster, what is heard trails by half a piece and half of what is looked at together
            eq("heard at " + speed, loud > 8000, true);
            eq("no clicks at " + speed + " " + jump, jump < 12000 * 2 * Math.PI * 700 / Scrub.OUT * 1.5, true);
            double after = 0; // the line stops with the button still down: so does the sound
            for (int k = 0; k < 60; k++) { s.fill(out); for (short v : out) if (k >= 15) after = Math.max(after, Math.abs(v)); }
            eq("silent soon after stopping at " + speed, after, 0.0);
            s.target += 0.02; for (int k = 0; k < 60; k++) { s.fill(out); for (short v : out) after = Math.max(after, Math.abs(v)); }
            eq("an unsteady hand is not a drag", after, 0.0);
            double low = 1e9; // a slow drag moves in hops. The pauses between them are no stops
            for (int k = 0; k < 200; k++) { if (k % 12 == 0) s.target += 0.03; s.fill(out); double most = 0; for (short v : out) most = Math.max(most, Math.abs(v)); if (k >= 60) low = Math.min(low, most); }
            eq("slow drags don't break up " + Math.round(low), low > 3000, true);
            s.close();
        }
        // Sounds that start hard and die away: backwards they must swell and stop hard
        var r = new Random(1);
        for (int i = 0; i < b.length / 2; i++) { int v = (int) (r.nextGaussian() * 9000 * Math.exp(-(i % (Scrub.RATE / 2)) / (Scrub.RATE * 0.12))); v = Math.max(-32000, Math.min(32000, v)); b[i * 2] = (byte) v; b[i * 2 + 1] = (byte) (v >> 8); }
        java.nio.file.Files.write(f, b);
        for (double speed : new double[]{1, 0.5, -1, -0.5, -2, -6}) {
            Scrub s = new Scrub(f, 30);
            short[] out = new short[Scrub.OUT / 100];
            double[] e = new double[300];
            for (int k = 0; k < 300; k++) { s.target = 30 + speed * k * 0.01; s.fill(out); for (short v : out) e[k] += (double) v * v / out.length; e[k] = Math.sqrt(e[k]); }
            s.close();
            double up = 0, down = 0;
            for (int k = 60; k < 300; k++) { up = Math.max(up, e[k] - e[k - 6]); down = Math.max(down, e[k - 6] - e[k]); }
            eq("plays the right way round at " + speed + " " + Math.round(up) + " " + Math.round(down), speed > 0 ? up > down : down > up, true);
        }
        java.nio.file.Files.delete(f);
    }

    /** What the player does to the sound for a fade. */
    static void fade() {
        Player p = new Player("", null, () -> { }, m -> { });
        byte[] b = new byte[44100 * 4];
        for (int i = 0; i < b.length; i += 2) { b[i] = (byte) -20000; b[i + 1] = (byte) (-20000 >> 8); }
        p.gain = t -> Math.max(0, Math.min(1, t - 10)); // from 10 to 11 seconds
        p.fade(b, 44100, 10, 1 / 44100.0);
        double worst = 0;
        for (int i = 0; i < b.length / 2; i++) worst = Math.max(worst, Math.abs((short) (b[i * 2] & 255 | b[i * 2 + 1] << 8) + 20000.0 * (i / 2) / 44100));
        eq("fade while playing " + worst, worst < 2, true);
        eq("fits", Arrays.toString(Exporter.fades(6, 2, 4)) + Arrays.toString(Exporter.fades(1, 2, 4)) + Arrays.toString(Exporter.fades(0, 0, 0)), "[3.0, 1.0][1.0, 2.0][0.0, 0.0]");
    }

    static void json() {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("a \"q\" \\\\ \n\t", java.util.List.of(1.5, true, "Bj\u00f6rk \ud83c\udfb5", java.util.Map.of("x", "")));
        eq("there and back", Json.parse(Json.write(m)), m);
    }


    public static void main(String[] a) throws Exception {
        scrub(); fade(); json();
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


        eq("tidy", Timestamps.tidyTitle("A - B (Official Music Video) [HD]"), "A - B");
        eq("tidy keeps", Timestamps.tidyTitle("A - B (Live) (Remix)"), "A - B (Live) (Remix)");
        eq("song in list", YouTube.source("https://music.youtube.com/watch?v=EXAMPLE_id0&list=PLabc").wantedId, "EXAMPLE_id0");
        eq("list url", YouTube.source("music.youtube.com/playlist?list=PLabc&si=x").url, "https://www.youtube.com/playlist?list=PLabc");
        eq("short", YouTube.source("https://youtu.be/EXAMPLE_id0?si=zz").url, "https://www.youtube.com/watch?v=EXAMPLE_id0");
        eq("liked", YouTube.source("https://music.youtube.com/watch?v=EXAMPLE_id0&list=LM").list, "LM");
        eq("mix without a song", YouTube.source("https://music.youtube.com/playlist?list=RDAMVMEXAMPLE_id0").url, "https://www.youtube.com/watch?v=EXAMPLE_id0&list=RDAMVMEXAMPLE_id0");
        eq("liked reason", Trouble.personal("LM").title, "Liked Music");
        eq("ordinary list", Trouble.personal("PLabc"), null);
        String gone = "[youtube:tab] X: YouTube said: The playlist does not exist.";
        eq("private list", Trouble.of("PLabc", gone).title, "Playlist not found");
        eq("made by YouTube", Trouble.of("RDTMAKabc", gone).title, "Auto-made playlist");
        eq("offline", Trouble.of("PLabc", "Unable to download API page: Failed to resolve 'www.youtube.com'").title, "No connection");
        eq("age", Trouble.of(null, "Sign in to confirm your age. This video may be inappropriate").title, "Age-restricted");
        eq("bot", Trouble.of("PLabc", "Sign in to confirm you\u2019re not a bot").title, "YouTube is refusing");
        eq("unknown", Trouble.of(null, "Something odd").why, "Something odd");
        eq("other site", YouTube.source("soundcloud.com/a/b?si=123&utm_source=x&in=c").url, "https://soundcloud.com/a/b?in=c");
        eq("words with a slash", YouTube.source("AC/DC live").search, true);
        eq("words with a dot", YouTube.source("feat. someone").search, true);
        eq("site", Site.of("https://blazo.bandcamp.com/album/x").name(), "Bandcamp");
        eq("look-alike site", Site.of("https://notbandcamp.com/x").tested(), false);
        eq("amazon", Site.of("https://music.amazon.com.au/albums/x").kind(), Site.Kind.LOCKED);
        eq("slug", Site.slug("https://www.mixcloud.com/a/dj-set-one/?x=1"), "Dj set one");
        eq("slug number", Site.slug("https://api-v2.soundcloud.com/tracks/47127631"), "");
        Site sc = Site.of("https://soundcloud.com/a/b"), vm = Site.of("https://vimeo.com/1"), odd = Site.of("https://www.example.com/x");
        eq("drm", Trouble.of(sc, null, "[soundcloud] 1: This video is DRM protected").title, "Locked song");
        eq("gone", Trouble.of(sc, null, "Unable to download JSON metadata: HTTP Error 404: Not Found").title, "Not found");
        eq("sign-in", Trouble.of(vm, null, "The web client only works when logged-in. Use --cookies").title, "Sign-in needed");
        eq("password", Trouble.of(vm, null, "This video is protected by a password, use the --video-password option").title, "Password needed");
        eq("changed", Trouble.of(vm, null, "Failed to parse JSON; please report this issue on x").title, "Can't read Vimeo");
        eq("wrong page", Trouble.of(sc, null, "Unsupported URL: https://soundcloud.com/").title, "Not a song page");
        eq("unknown site", Trouble.of(odd, null, "Unsupported URL: https://example.com/").why, "The app found no audio on this page. Example.com may not be supported.");
        eq("slow down", Trouble.of(sc, null, "HTTP Error 429: Too Many Requests").stop, true);
        eq("youtube 404", Trouble.of(null, "HTTP Error 404: Not Found").title, "Not found");
        eq("search", YouTube.source("some \"words\"").url, "ytsearch20:some words");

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

        Item web = new Item();
        web.duration = 1000; web.channel = "Ch"; web.use = "x";
        web.lists.put("x", new ArrayList<>(List.of(new Mark(30, "A", "1"), new Mark(200, "B", "2"))));
        eq("intro of a link", Exporter.segments(web, 0).get(0).artist(), "Ch");
        web.duration = 300;
        it = web;
        Exporter.Options o = new Exporter.Options();
        eq("one file", Exporter.count(it, o), 1);
        it.duration = 1000; o.full = true;
        eq("tracks, intro and the mix", Exporter.count(it, o), 4);
        it.stems.on = true; it.moveStems(true);
        eq("stems go to the tracks", it.marks().stream().allMatch(x -> x.stems.on) + " " + it.stems.on, "true false");
        it.moveStems(false);
        eq("and back", it.stems.on, true);
        eq("a link is not ticked, a file is", new Item().checked + " " + new Item(java.nio.file.Path.of("x.mp3")).checked, "false true");
        eq("untouched audio of a link", Exporter.Format.SAME.ext(null) + " " + Exporter.Format.SAME.codec("m4a", java.nio.file.Path.of("a.webm")).get(1) + " " + Exporter.Format.SAME.codec("m4a", java.nio.file.Path.of("a.m4a")).get(1), "m4a aac copy");
        old();
        stems();

        String h = "a".repeat(64);
        eq("sha list", Tools.checksum(h + "  tool.exe\n" + "b".repeat(64) + "  tool_x86.exe", "tool.exe"), h);
        eq("sha ps", Tools.checksum("Algorithm : SHA256\nHash      : " + h + "\nPath      : C:\\x\\f.zip", "f.zip"), h);
        eq("sha absent", Tools.checksum(h + "  other.exe", "tool.exe"), null);
        System.out.println(bad == 0 ? "All checks passed." : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }

    private static java.util.Map<String, String> tag(String album, String artist) { return java.util.Map.of("album", album, "artist", artist); }

    /** The settings of Playlist Archiver come over once, and never replace what was chosen in Mixcarver. */
    static void old() throws Exception {
        var root = java.util.prefs.Preferences.userRoot();
        var from = root.node("mixcarver-selftest-old"); var to = root.node("mixcarver-selftest-new");
        System.setProperty("mixcarver.old", from.name());
        try {
            from.put("recent0", "https://x\n\nX"); from.put("outDir", "D:\\Songs"); from.put("format", "M4A"); from.put("art", "WIDE"); from.put("stems", "SIX"); from.put("dark", "true"); from.putInt("winW", 1300);
            to.put("outDir", "D:\\Cut"); to.put("dark", "false");
            Old.bring(to);
            eq("brought over", to.get("recent0", "").length() + to.get("linkDir", "") + to.get("linkFormat", "") + to.get("linkSquare", "") + to.get("stems", "") + to.get("art", ""), "12D:\\SongsSAMEfalseSIX");
            eq("own settings stay", to.get("outDir", "") + to.get("dark", "") + to.get("winW", ""), "D:\\Cutfalse");
            eq("the old app keeps its own", from.get("format", ""), "M4A");
            from.put("stems", "BEST"); from.put("recent0", "changed"); Old.bring(to); eq("only once", to.get("stems", "") + to.get("recent0", "").startsWith("https"), "SIXtrue");
        } finally { System.clearProperty("mixcarver.old"); from.removeNode(); to.removeNode(); }
    }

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
