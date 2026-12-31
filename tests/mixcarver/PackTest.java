package mixcarver;

import mixcarver.Model.*;
import java.nio.file.*;
import java.util.*;

/** Loops: finding hits, exact WAV cuts, tempo in names, and sample packs. The drums are made here, so every hit is known. Argument: an empty folder. */
public final class PackTest {
    static int wrong;
    static void check(String what, boolean ok, Object info) { System.out.println((ok ? "ok    " : "WRONG ") + what + (ok ? "" : ": " + info)); if (!ok) wrong++; }
    static final int RATE = 44100;
    static final double BEAT = 60 / 92.0, LATE = 0.0337;

    /** kind 0 is a kick, 1 a snare, 2 a hat. */
    static void hit(double[] x, double at, int kind, double loud, Random r) {
        int s = (int) Math.round(at * RATE);
        for (int i = 0; i < RATE * 0.3 && s + i < x.length; i++) {
            double t = i / (double) RATE;
            x[s + i] += loud * switch (kind) { case 0 -> Math.sin(2 * Math.PI * (50 * t + 8 * (1 - Math.exp(-t * 30)))) * Math.exp(-t * 12); case 1 -> (r.nextDouble() * 2 - 1) * Math.exp(-t * 25); default -> (r.nextDouble() * 2 - 1) * Math.exp(-t * 90); };
        }
    }
    static void save(double[] x, Path f, String... tags) throws Exception {
        byte[] b = new byte[x.length * 2];
        for (int i = 0; i < x.length; i++) { int v = (int) Math.round(Math.max(-1, Math.min(1, x[i])) * 32767); b[2 * i] = (byte) v; b[2 * i + 1] = (byte) (v >> 8); }
        Path raw = f.resolveSibling("raw.pcm"); Files.createDirectories(f.getParent()); Files.write(raw, b);
        List<String> c = new ArrayList<>(List.of("-f", "s16le", "-ar", "" + RATE, "-ac", "1", "-i", raw.toString())); for (String t : tags) c.addAll(List.of("-metadata", t)); c.add(f.toString());
        FileTest.ff(c.toArray(String[]::new)); Files.delete(raw);
    }
    static byte[] sound(Path f) throws Exception { Path r = Files.createTempFile("pack", ".pcm"); try { FileTest.ff("-i", f.toString(), "-f", "s16le", "-ac", "1", r.toString()); return Files.readAllBytes(r); } finally { Files.delete(r); } }

    static int at(byte[] b, int i) { return Math.abs((short) (b[2 * i] & 255 | b[2 * i + 1] << 8)); }
    static String tree(Path d) throws Exception { try (var st = Files.walk(d)) { return String.join(", ", st.filter(Files::isRegularFile).map(p -> Credit.name(d, p)).sorted().toList()); } }
    static Item loops(Path f, String title, int bars, double... at) throws Exception {
        Item it = FileTest.read(f); List<Mark> l = new ArrayList<>();
        for (int i = 0; i < at.length; i++) { Mark m = new Mark(at[i], "Me", title == null ? "Track " + (i + 1) : title); m.bars = bars; l.add(m); }
        it.lists.put("By hand", l); it.use = "By hand"; it.cutChoice = true;
        return it;
    }
    static List<Path> save(Item it, Exporter.Options o) throws Exception { return Exporter.export(Source.files(), it, null, o, new HashSet<>(), x -> { }, (a, b) -> { }, () -> false).stream().map(Exporter.Saved::file).toList(); }
    static List<String> names(List<Path> l) { return l.stream().map(p -> p.getFileName().toString()).toList(); }

    public static void main(String[] a) throws Exception {
        Path dir = Files.createDirectories(Path.of(a[0]));
        Random r = new Random(5);
        double[] x = new double[RATE * 24];
        List<Double> hits = new ArrayList<>();
        for (int i = 0; LATE + i * BEAT < 23.5; i++) { double t = LATE + i * BEAT; hits.add(t); hit(x, t, i % 2, 0.7, r); hit(x, t + BEAT / 2, 2, 0.25, r); hits.add(t + BEAT / 2); }
        for (double noise : new double[]{0, 0.004}) for (String ext : List.of("wav", "flac", "mp3")) {
            double[] y = x.clone(); for (int i = 0; i < y.length; i++) y[i] += noise * r.nextGaussian();
            Path f = dir.resolve("hits" + noise + "." + ext); save(y, f);
            double worst = 0; int far = 0;
            for (int i = 0; i < 40; i++) {
                double at = 0.4 + r.nextDouble() * 22, got = Hit.near(Tools.need("ffmpeg").toString(), f, at), want = hits.stream().min(Comparator.comparingDouble(h -> Math.abs(h - at))).get(), off = hits.stream().mapToDouble(h -> Math.abs(h - got)).min().orElse(9);
                if (Double.isNaN(got)) { far++; continue; }
                worst = Math.max(worst, off); if (Math.abs(got - want) > 0.05 && Math.abs(Math.abs(got - at) - Math.abs(want - at)) > 0.05) far++;
            }
            System.out.printf("      %s, noise %s: at most %.2f ms off, another hit than the nearest %d of 40%n", ext, noise, worst * 1000, far);
            check("hits in " + ext, worst < 0.004 && far <= 4, worst);
        }
        save(new double[RATE * 3], dir.resolve("silence.wav")); check("none in silence", Double.isNaN(Hit.near(Tools.need("ffmpeg").toString(), dir.resolve("silence.wav"), 1)), "");
        double[] s = new double[RATE * 3]; for (int i = 0; i < s.length; i++) s[i] = 0.4 * Math.sin(i * 0.05); save(s, dir.resolve("steady.wav")); check("none in a steady tone", Double.isNaN(Hit.near(Tools.need("ffmpeg").toString(), dir.resolve("steady.wav"), 1.5)), "");
        double[] z = new double[RATE * 2]; hit(z, 0, 0, 0.8, r); save(z, dir.resolve("first.wav")); check("one at the very start", Math.abs(Hit.near(Tools.need("ffmpeg").toString(), dir.resolve("first.wav"), 0.2)) < 0.003, Hit.near(Tools.need("ffmpeg").toString(), dir.resolve("first.wav"), 0.2));

        String link = "https://example.org/a";
        Path one = dir.resolve("a/Some Band - Beat (Drums).flac"), two = dir.resolve("b/Other - Groove (Drums).wav");
        save(x, one, "title=Beat (Drums)", "artist=Some Band", "comment=" + link); save(x, two, "title=Groove (Drums)", "artist=Other");
        double bar = 4 * BEAT;
        Exporter.Options o = new Exporter.Options(); o.outDir = dir.resolve("out"); o.format = Exporter.Format.WAV;
        List<Path> l = save(loops(one, "Loop", 2, LATE, LATE + 2 * bar, LATE + 4 * bar), o);
        check("tempo in the name", names(l).contains("02 - Me - Loop 92 BPM 2 bars.wav"), names(l));
        byte[] whole = sound(one), got = sound(l.stream().filter(p -> p.toString().contains("02 - ")).findFirst().get());
        int from = (int) Math.round((LATE + 2 * bar) * RATE);
        check("a WAV cut is exact to the sample", Math.abs(got.length / 2 - Math.round(2 * bar * RATE)) <= 1 && Arrays.equals(Arrays.copyOf(got, 40000), Arrays.copyOfRange(whole, from * 2, from * 2 + 40000)), got.length / 2 + " not " + 2 * bar * RATE);
        o.pattern = "{title} {bpm}-{bars}"; o.outDir = dir.resolve("out2"); check("tokens", names(save(loops(one, "Loop", 2, 0, 2 * bar, 4 * bar), o)).get(1).equals("Loop 92-2 (2).wav") || names(save(loops(one, "Loop", 2, 0, 2 * bar, 4 * bar), o)).get(1).startsWith("Loop 92-2"), "");
        o.outDir = dir.resolve("out3"); check("tokens without bars", names(save(loops(one, "Loop", 0, 0, 5, 9), o)).get(0).equals("Loop.wav"), "");
        o.format = Exporter.Format.MP3_320; o.outDir = dir.resolve("out4"); Item tagged = FileTest.read(save(loops(one, "Loop", 2, 0, 2 * bar, 4 * bar), o).get(1)); check("tempo in the tags", tagged.tags.containsValue("92"), tagged.tags);

        // a pack from two songs
        o = new Exporter.Options(); o.outDir = dir.resolve("packs"); o.format = Exporter.Format.WAV; o.pack = "My: pack"; o.full = true;
        Path pack = o.outDir.resolve("My_ pack");
        Item i1 = loops(one, null, 2, LATE, LATE + 2 * bar, LATE + 4 * bar); check("counted", Exporter.count(i1, o) == 3, Exporter.count(i1, o));
        List<Path> p1 = save(i1, o); System.out.println("      " + names(p1));
        check("flat, short, no intro", p1.size() == 3 && p1.stream().allMatch(p -> p.getParent().equals(pack)) && names(p1).get(0).equals("Beat (Drums) 01 92 BPM 2 bars.wav"), p1);
        Item i2 = loops(two, "Loop", 0, 0, 3), i3 = loops(one, "Loop", 0, 0, 4);
        check("the same name twice", names(save(i2, o)).equals(List.of("Loop.wav", "Loop (2).wav")), "");
        check("nor replaced by another song", names(save(i3, o)).equals(List.of("Loop (3).wav", "Loop (4).wav")), "");
        long when = Files.getLastModifiedTime(pack.resolve("Loop.wav")).toMillis(); Thread.sleep(50);
        check("saving again finds the same ones", names(save(loops(two, "Loop", 0, 0, 3), o)).equals(List.of("Loop.wav", "Loop (2).wav")) && Files.getLastModifiedTime(pack.resolve("Loop.wav")).toMillis() == when, "");
        o.split = false; check("a whole file", names(save(FileTest.read(two), o)).equals(List.of("Groove (Drums).wav")), "");
        String list = Files.readString(pack.resolve("Sources.txt")); long sounds, others; try (var st = Files.list(pack)) { sounds = st.filter(p -> p.toString().endsWith(".wav")).count(); } try (var st = Files.list(pack)) { others = st.count() - sounds; }
        check("one list for all of them", sounds == 8 && others == 1 && list.lines().filter(k -> k.startsWith("  From: ")).count() == 8 && list.contains(link), list);
        Map<String, Object> m = QueueRun.text(o); check("the queue keeps it", "My: pack".equals(QueueRun.options(m).pack) && QueueRun.options(Map.of("dir", "C:/x", "format", "SAME", "art", "OWN", "pattern", "")).pack == null, m);

        // sorted into folders
        o = new Exporter.Options(); o.outDir = dir.resolve("sorted"); o.format = Exporter.Format.WAV; o.pack = "Kit"; o.sort = true; Path kit = o.outDir.resolve("Kit");
        Item s1 = loops(one, "Loop", 2, LATE, LATE + 2 * bar, LATE + 4 * bar); s1.marks().get(1).bars = 0; s1.marks().get(1).title = "Kick";
        check("loops and hits by sound", save(s1, o).stream().map(p -> Credit.name(kit, p)).toList().equals(List.of("Drums/Loops/Loop 92 BPM 2 bars.wav", "Drums/One-shots/Kick.wav", "Drums/Loops/Loop 35.5 BPM 2 bars.wav")), tree(kit));
        Path bass = dir.resolve("c/X (Live) (Bass).flac"), full = dir.resolve("c/Whole song.flac"); save(x, bass, "title=Renamed", "artist=X"); save(x, full, "title=Whole song", "artist=Y");
        save(loops(bass, "Loop", 0, 0, 3), o); save(loops(full, "Loop", 1, 0, 3), o); o.split = false; save(FileTest.read(bass), o); save(FileTest.read(full), o);
        save(FileTest.read(kit.resolve("Drums/Loops/Loop 92 BPM 2 bars.wav")), o); // a loop that was cut before goes back among the loops
        String all = tree(kit); System.out.println("      " + all);
        check("each where it belongs", all.contains("Bass/One-shots/Loop.wav") && all.contains("Bass/One-shots/Loop (2).wav") && all.contains("Mixed/Loops/Loop ") && all.contains("Bass/Renamed.wav") && all.contains("Mixed/Whole song.wav") && all.contains("Drums/Loops/Loop.wav"), all);
        String src = Files.readString(kit.resolve("Sources.txt")); long files = Arrays.stream(all.split(", ")).filter(k -> k.endsWith(".wav")).count();
        check("still one list, for all of them", all.split("Sources").length == 2 && src.lines().filter(k -> k.startsWith("  From: ")).count() == files && src.contains("\nBass/One-shots/Loop (2).wav"), src);
        o.split = true; save(loops(bass, "Loop", 0, 0, 3), o); check("saving again adds nothing", tree(kit).equals(all), tree(kit));
        check("the queue keeps that too", QueueRun.options(QueueRun.text(o)).sort, "");

        // short fades: the edges of a loud steady tone
        double[] loud = new double[RATE * 6]; for (int i = 0; i < loud.length; i++) loud[i] = i % 2 == 0 ? 0.8 : 0.79; Path tone = dir.resolve("tone.wav"); save(loud, tone);
        o = new Exporter.Options(); o.outDir = dir.resolve("fades"); o.format = Exporter.Format.WAV; Item ti = loops(tone, "Tone", 0, 0, 2, 4); for (Mark k : ti.marks()) { k.fadeIn = 0.002; k.fadeOut = 0.005; }
        List<Path> tones = save(ti, o); boolean good = true; String how = "";
        for (Path k : tones) { byte[] v = sound(k); int n = v.length / 2; double top = 0.795 * 32767; double[] is = {at(v, 0) / top, at(v, 44) / top, at(v, 100) / top, at(v, n - 230) / top, at(v, n - 110) / top, at(v, n - 1) / top}; how += Arrays.toString(is); good &= is[0] < 0.03 && Math.abs(is[1] - 0.5) < 0.03 && is[2] > 0.97 && is[3] > 0.97 && Math.abs(is[4] - 0.5) < 0.03 && is[5] < 0.03; }
        check("2 and 5 ms in the file", good && tones.size() == 3, how);
        check("words", Cutter.span(0.005).equals("5 ms") && Cutter.span(0.5).equals("500 ms") && Cutter.span(2.5).equals("2.5 s") && Cutter.span("5ms", 3) == 0.005 && Cutter.span("8", 0.005) == 0.008 && Cutter.span("0.01", 0.005) == 0.01 && Cutter.span("4", 3) == 4 && Cutter.span("2 s", 0.005) == 2 && Cutter.span("0", 3) == 0.001 && Double.isNaN(Cutter.span("x", 3)), "");

        // the window: snapping and tempo
        LinksTest.ui(() -> { Theme.start(); Theme.set(true); LinksTest.app = new App(); LinksTest.app.start(List.of()); });
        Item w = FileTest.read(one); Cutter[] c = {null}; List<Mark>[] back = new List[1];
        LinksTest.ui(() -> c[0] = new Cutter(LinksTest.app.frame, w, w.file, List.of())); javax.swing.SwingUtilities.invokeLater(() -> back[0] = c[0].ask()); Thread.sleep(1500);
        // the line snaps on its own, again and again, and a cut there keeps the exact place
        for (int i = 0; i < 6; i++) {
            double near = 3 + i * 1.37, want = hits.stream().min(Comparator.comparingDouble(h -> Math.abs(h - near))).get(); int n = i;
            LinksTest.ui(() -> { c[0].go(near); check("says the line", c[0].snap.getText().equals("Snap line to hit"), c[0].snap.getText()); c[0].snap(); }); Thread.sleep(500);
            LinksTest.ui(() -> { check("line on hit " + n, Math.abs(c[0].line() - want) < 0.001 && c[0].rows.size() == 1, c[0].line() + " not " + want); if (n == 5) { c[0].cut(); check("cut exactly there", Math.abs(c[0].rows.get(1).start - want) < 0.001 && c[0].snap.getText().equals("Snap cut to hit"), c[0].rows.get(1).start); c[0].remove(); } });
        }
        LinksTest.ui(() -> { c[0].go(8.1); c[0].toggle(); }); Thread.sleep(400); LinksTest.ui(() -> c[0].snap()); Thread.sleep(500); LinksTest.ui(() -> check("stops on a hit while playing", !c[0].player.playing() && hits.stream().anyMatch(h -> Math.abs(h - c[0].line()) < 0.001), c[0].line()));
        LinksTest.ui(() -> { for (double t : new double[]{LATE + 2 * bar + 0.12, LATE + 4 * bar - 0.1}) { c[0].go(t); c[0].cut(); } c[0].table.selectAll(); c[0].snap(); }); Thread.sleep(1500);
        LinksTest.ui(() -> {
            check("three cuts on their hits: " + c[0].note.getText(), Math.abs(c[0].rows.get(1).start - LATE - 2 * bar) < 0.003 && Math.abs(c[0].rows.get(2).start - LATE - 4 * bar) < 0.003 && c[0].table.getSelectedRowCount() == 3, c[0].rows.stream().map(k -> k.start).toList());
            c[0].table.setRowSelectionInterval(1, 1); c[0].barsBox.setSelectedItem(2); check("says the cut", c[0].snap.getText().equals("Snap cut to hit"), c[0].snap.getText()); check("shown", c[0].model.getValueAt(1, 6).equals("92 BPM, 2") && c[0].model.getValueAt(0, 6).equals(""), c[0].model.getValueAt(1, 6));
            c[0].table.setRowSelectionInterval(0, 0); check("per track", c[0].barsBox.getSelectedItem().equals(0), ""); c[0].table.setRowSelectionInterval(1, 1);
            Cutter k = c[0]; check("a loop starts short", k.inTime.getValue().equals(0.002) && k.outTime.getValue().equals(0.005), k.inTime.getValue());
            k.inBox.doClick(); k.outBox.doClick(); check("shown in ms", k.model.getValueAt(1, 5).equals("in 2 ms, out 5 ms"), k.model.getValueAt(1, 5));
            double b0 = k.rows.get(1).start, b1 = k.rows.get(2).start; byte[] v = new byte[4 * RATE]; for (int i = 0; i < v.length; i += 2) { v[i] = 0; v[i + 1] = 64; }
            k.player.fade(v, RATE, b1 - 1, 1.0 / RATE); check("the preview ends silent", at(v, 2 * (RATE - 1)) < 400 && Math.abs(at(v, 2 * (RATE - 110)) - 8192) < 300 && at(v, 2 * (RATE - 300)) == 16384, at(v, 2 * (RATE - 1)));
            StringBuilder down = new StringBuilder(); k.outTime.setValue(1.5); for (int i = 0; i < 25; i++) { Object p = k.outTime.getPreviousValue(); if (p == null) break; k.outTime.setValue(p); down.append(Cutter.span((Double) p)).append(' '); }
            check("the arrows", down.toString().startsWith("1 s 500 ms 400 ms 300 ms") && down.toString().endsWith("3 ms 2 ms 1 ms ") && k.outTime.getNextValue().equals(0.002), down);
            javax.swing.JFormattedTextField f = ((javax.swing.JSpinner.DefaultEditor) k.outTime.getEditor()).getTextField(); f.setText("5 ms"); try { k.outTime.commitEdit(); } catch (java.text.ParseException e) { check("typed", false, e); } check("typed", k.rows.get(1).fadeOut == 0.005 && f.isEditable(), k.rows.get(1).fadeOut);
            c[0].setSize(c[0].getMinimumSize()); c[0].validate();
        });
        Thread.sleep(300); LinksTest.shot(c[0].getRootPane(), dir + "/cutter.png");
        LinksTest.ui(() -> c[0].accept()); Thread.sleep(300); check("kept", back[0].get(1).bars == 2, "");
        w.lists.put("By hand", back[0]); w.use = "By hand"; w.detailed = true; Map<String, Object> kept = Session.item(w, null, new HashMap<>()); check("kept for next time", String.valueOf(kept).contains("bars=2"), kept);
        // shared fades survive closing the window and the app
        Item sh = loops(one, "Loop", 0, 0, 5, 10); sh.detailed = true; sh.marks().get(0).fadeIn = 1.5; sh.marks().get(2).fadeOut = 0.25;
        for (int round = 0; round < 3; round++) {
            Item now = sh; int n = round; Cutter[] w2 = {null}; List<Mark>[] got2 = new List[1];
            LinksTest.ui(() -> w2[0] = new Cutter(LinksTest.app.frame, now, now.file, now.marks())); javax.swing.SwingUtilities.invokeLater(() -> got2[0] = w2[0].ask()); Thread.sleep(700);
            LinksTest.ui(() -> { Cutter k = w2[0]; check("ticked " + n, k.everyBox.isSelected() == n > 0, ""); if (n != 1) { k.table.setRowSelectionInterval(0, 0); k.everyBox.doClick(); }
                String f = k.model.getValueAt(0, 5) + "|" + k.model.getValueAt(1, 5) + "|" + k.model.getValueAt(2, 5); check("fades " + n, f.equals(n < 2 ? "in 1.5 s|in 1.5 s|in 1.5 s" : "in 1.5 s||out 250 ms"), f); k.accept(); });
            Thread.sleep(300); now.lists.put("By hand", got2[0]);
            Map<String, Object> m2 = Session.item(now, null, new HashMap<>()); String text = Json.write(m2);
            check("written " + n, text.contains("\"shared\"") == n < 2, text);
            Session ses = new Session(dir.resolve("ses")); Item kept2 = ses.item(Json.obj(Json.parse("{\"x\":" + text + "}"), "x")); sh = FileTest.read(one); sh.detailed = true; sh.saved = kept2.saved; sh.savedPics = kept2.savedPics; ses.reapply(sh);
        }
        LinksTest.ui(() -> { LinksTest.app.packBox.doClick(); LinksTest.app.packName.setText(""); check("a pack needs a name", LinksTest.app.options().pack.isEmpty() && LinksTest.app.packName.isEnabled(), ""); LinksTest.app.packName.setText("Dusty drums"); LinksTest.app.sortBox.doClick(); check("sorting", LinksTest.app.options().sort, ""); LinksTest.app.frame.setSize(LinksTest.app.frame.getMinimumSize()); LinksTest.app.frame.validate(); });
        Thread.sleep(300); LinksTest.shot(LinksTest.app.frame.getContentPane(), dir + "/app.png");
        LinksTest.app.prefs.removeNode();
        System.out.println(wrong == 0 ? "ALL FINE" : wrong + " WRONG");
        System.exit(wrong);
    }
}
