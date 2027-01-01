package mixcarver;

import mixcarver.Model.*;

import javax.swing.*;
import javax.swing.border.*;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.event.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.function.*;
import java.util.prefs.*;

/**
 * The tutorial while it runs: a window of the app with two practice songs, a checklist, and a bubble that points at what to press next.
 * Everything is done with the real buttons and really saved. Only the splitting is made up, because the stems of the practice beat are known.
 * All other buttons are locked meanwhile, so that no step can go wrong.
 */
final class Lesson {
    enum Part {
        CUT("Cut a mix", "Search, listen, cut and save"), SPLIT("Split a beat", "Take the drums out of a song"), LOOPS("Make drum loops", "Snap, loop, fades and tempo"), QUEUE("Sample pack and queue", "Prepare many songs, save them at once");
        final String label, about;
        Part(String l, String a) { label = l; about = a; }
    }

    /** What to do: use the thing that is pointed at, wait, or nothing more at the end. */
    private enum Way { PRESS, END, WAIT }
    /** also = what may be used as well. spot = the part of the control that is meant, or null for all of it. */
    record Hint(Way way, String text, Component at, Rectangle spot, List<Component> also) { Hint and(Component... c) { return new Hint(way, text, at, spot, List.of(c)); } }
    private static Hint press(String s, Component c) { return new Hint(Way.PRESS, s, c, null, List.of()); }
    private static Hint press(String s, Component c, Rectangle r) { return new Hint(Way.PRESS, s, c, r, List.of()); }
    private static Hint await(String s, Component c) { return new Hint(Way.WAIT, s, c, null, List.of()); }

    /** One line of the checklist. What is pointed at has to work when it is pressed, and using it has to finish the step. */
    private record Act(Part part, String title, Runnable enter, Supplier<Hint> hint, BooleanSupplier done, boolean cut) { }
    private final List<Act> acts = new ArrayList<>();
    private Part adding;
    private boolean cutting;          // the steps that are added now happen in Listen and cut
    private void act(String title, Supplier<Hint> hint, BooleanSupplier done) { act(title, () -> { }, hint, done); }
    private void act(String title, Runnable enter, Supplier<Hint> hint, BooleanSupplier done) { acts.add(new Act(adding, title, enter, hint, done, cutting)); }

    private static final int WIDE = 1422, SIDE = 246; // from this width on there is room beside the columns
    private static final Color MARK = Ring.MARK;
    private static double[] hits = {};  // where the loops begin and end, when those were cut beforehand

    final Preferences prefs;
    final Path queue, out;
    final App app;
    final JPanel side = new JPanel(new BorderLayout()), bar = new JPanel(new BorderLayout());
    final Ring ring = new Ring(8), nextRing = new Ring(5);
    final Bubble bubble = new Bubble();
    int now;                          // which act. After the last one: the end
    private final App main;
    private final Runnable ended;
    private final Runnable back;      // puts things back that are shared by both windows
    final javax.swing.Timer clock = new javax.swing.Timer(120, e -> tick());
    private final Part from;
    private boolean wide, ready, asking, closed, goOn, worked;
    private int heard, ticks;         // for how many ticks it has been playing, and for how many this act has been there
    private boolean named;            // the pack
    private int waited;               // for how many ticks it has been searching
    private String said;              // what the app said when it was done
    private int saidAt;
    private boolean skipped;          // ahead, to the end of the loop
    private Component shownAt;
    private Rectangle seen;           // the spot that was scrolled to, so that the user can scroll away from it

    Lesson(App main, Part from, Path out, Runnable ended) throws IOException {
        this.main = main; this.ended = ended; this.from = from; this.out = out;
        queue = Files.createTempDirectory("mixcarver-tutorial");
        prefs = Preferences.userRoot().node(System.getProperty("mixcarver.settings", "mixcarver") + "-tutorial");
        try { prefs.clear(); } catch (BackingStoreException e) { throw new IOException(e); }
        Rectangle b = main.frame.getBounds();
        prefs.putInt("winX", b.x); prefs.putInt("winY", b.y); prefs.putInt("winW", b.width); prefs.putInt("winH", b.height);
        prefs.putBoolean("winMax", (main.frame.getExtendedState() & JFrame.MAXIMIZED_BOTH) != 0);
        prefs.put("outDir", out.toString()); prefs.put("linkDir", out.toString());
        prefs.putBoolean("processorOnly", Stems.processorOnly); prefs.putBoolean("mlx", Mlx.chosen);
        prefs.put("searchOff", main.prefs.get("searchOff", ""));
        Stems.Folders folders = Stems.folders; boolean list = Credit.list, slow = Stems.processorOnly, mlx = Mlx.chosen; var measure = Library.on;
        back = () -> { Stems.folders = folders; Credit.list = list; Stems.processorOnly = slow; Mlx.chosen = mlx; Library.on = measure; Cutter.own = null; };
        side.setOpaque(false); side.setBorder(new EmptyBorder(12, 0, 0, 12)); side.setPreferredSize(new Dimension(SIDE + 12, 10));
        bar.setOpaque(false); bar.setBorder(new EmptyBorder(10, 12, 0, 12));
        app = new App(this);
        write();
    }

    void open() {
        Cutter.own = prefs;
        app.start(List.of());
        app.stems.pretend = (to, watch, cancel) -> pretend(to, watch, cancel, 85);
        app.sourceStatus.setText(" ");
        app.packName.addActionListener(e -> named = !app.packName.getText().isBlank());
        while (now < acts.size() && acts.get(now).part != from) now++;
        if (from == Part.CUT) ready = true;
        else {
            List<Path> l = new ArrayList<>(List.of(Practice.mix(), Practice.beat()));
            if (from != Part.SPLIT) l.addAll(List.of(stem("Drums"), stem("Other")));
            app.add(l, false);
        }
        if (ready) enter();
        Lock.on(this);
        fit(true); clock.start();
    }

    // =========================================================================== the practice songs

    /** What the parts before this one would have left. */
    static void prepare(Part from, Path out) throws IOException, InterruptedException {
        if (from.ordinal() < Part.LOOPS.ordinal()) return;
        Path song = Files.createDirectories(out).resolve(Practice.BY + " - " + Practice.BEAT + ".flac");
        Files.copy(Practice.beat(), song, StandardCopyOption.REPLACE_EXISTING);
        Stems.Job j = new Stems.Job(song, new Stems.Recipe(Stems.Kind.FOUR, List.of("Drums", "Other"), Stems.Quality.NORMAL, Stems.Format.FLAC), Stems.Folders.ONE, "");
        Stems.split(List.of(j), false, l -> Stems.Choice.REPLACE, l -> { }, (s, d) -> { }, () -> false, (to, watch, cancel) -> pretend(to, watch, cancel, 0));
        double[] h = new double[3];
        for (int i = 0; i < 3; i++) h[i] = Math.round(Hit.near(Tools.need("ffmpeg").toString(), j.root().resolve(j.file("Drums")), Practice.LEAD + i * Practice.LOOP) * 10000) / 10000.0;
        hits = h;
    }

    private static void pretend(Path to, Consumer<String> watch, BooleanSupplier cancel, int pace) throws IOException, InterruptedException {
        for (int p = 0; p <= 100 && pace > 0; p++) { if (cancel.getAsBoolean()) throw new InterruptedException(); watch.accept(p + "%|"); Thread.sleep(pace); }
        for (String s : List.of("drums", "bass", "other", "vocals")) Files.copy(Practice.part(s), to.resolve(s + ".wav"), StandardCopyOption.REPLACE_EXISTING);
    }

    private Path stem(String s) { return out.resolve("Stems").resolve(Practice.BY + " - " + Practice.BEAT + " (" + s + ").flac"); }

    /** The search is a real one, and may fail or take long. Then the tutorial goes on all the same. */
    private boolean searched() { return app.current != null && app.current != app.files; }
    private boolean looking() { return searched() && app.current.loading; }
    private String found() {
        Source s = app.current;
        if (!searched() || s.loading || s.error != null && !s.error.title.startsWith("Nothing found")) return "The search got no answer. Perhaps there is no internet right now. That doesn't matter for the tutorial, and you can try it again afterwards.";
        if (s.error != null || s.items == null || s.items.isEmpty()) return "Nothing was found for that. After the tutorial you can try other words.";
        return "That is how you find music. The list shows what the sites really have for your search. To save some of it, search again after the tutorial.";
    }

    /** The app is done with saving, splitting or the queue. It may take less time than from one look at it to the next, so the app has to say so. */
    void saved(String message) { worked = true; said = message; saidAt = ticks; }

    /** Instead of choosing files. */
    void songs() { if (mix() == null) app.add(List.of(Practice.mix(), Practice.beat()), false); }

    private Item item(Path p) { for (Item i : app.files.items) if (i.file.equals(p)) return i; return null; }
    private Item mix() { return item(Practice.mix()); }
    private Item beat() { return item(Practice.beat()); }
    private Item drums() { return item(stem("Drums")); }
    private static boolean read(Item i) { return i != null && i.detailed; }

    private void setup() {
        app.setMarks(mix(), List.of(new Mark(0, Practice.BY, "Opening"), new Mark(Practice.CUTS[0], Practice.BY, "Main part"), new Mark(Practice.CUTS[1], Practice.BY, "Ending")), "By hand");
        mix().checked = false;
        if (from == Part.QUEUE) {
            List<Mark> l = new ArrayList<>(List.of(new Mark(0, Practice.BY, "Track 1")));
            String[] names = {"Dusty break", "Loose break", "Track 4"};
            for (int i = 0; i < 3; i++) { Mark m = new Mark(hits[i], Practice.BY, names[i]); m.bars = i < 2 ? Practice.BARS : 0; l.add(m); }
            for (Mark m : l) { m.fadeIn = 0.002; m.fadeOut = 0.005; }
            app.setMarks(drums(), l, "By hand");
            drums().checked = true;
        }
        Item i = from == Part.SPLIT ? mix() : drums();
        int r = app.itemModel.rows.indexOf(i);
        app.items.setRowSelectionInterval(r, r); app.itemModel.refresh(); app.choose();
    }

    // =========================================================================== the steps

    private Rectangle row(Item i) { int r = app.itemModel.rows.indexOf(i); return r < 0 ? null : app.items.getCellRect(r, 1, true).union(app.items.getCellRect(r, 3, true)); }
    private Rectangle tick(Item i) { int r = app.itemModel.rows.indexOf(i); return r < 0 ? null : app.items.getCellRect(r, 0, true); }

    /** First the click on the song, then what is to be done with it. */
    private Hint on(Item i, String why, Supplier<Hint> then) {
        if (!read(i)) return await("One moment, the songs are being read…", app.items);
        return app.item == i ? then.get() : press(why + " Click <b>" + i.title + "</b> in the list.", app.items, row(i));
    }

    /** To a time, onto the hit if there is one, and a cut there. */
    private Hint place(String why, double time, boolean snap, String after) {
        Cutter c = cutter();
        String t = Timestamps.show(time).replaceFirst("0$", "");
        if (!snap) t = Timestamps.show(time);
        if (!Double.isNaN(c.typed) && Math.abs(c.typed - time) >= 0.06) return press((c.typed < 0 ? "That couldn't be used as a time here." : "That went to <b>" + Timestamps.show(c.typed) + "</b> instead.")
                + " Click the time again, type <b>" + t + "</b> with a colon after the minutes, and press Enter.", c.time).and(c.playBtn);
        if (Double.isNaN(c.typed)) return press(why + " Click the time, type <b>" + t + "</b> and press Enter.", c.time).and(c.playBtn);
        if (c.player.playing()) { c.player.pause(); c.go(time); } // where it is to be cut
        double hit = Practice.LEAD + Math.round((time - Practice.LEAD) / Practice.LOOP) * Practice.LOOP;
        if (snap && Math.abs(c.line() - hit) > 0.004) return press("The line is only near the drum hit. Press <b>Snap line to hit</b>: it jumps to the exact start of it.", c.snap);
        return press(after, c.cutBtn);
    }
    private boolean cutAt(double t) { Cutter c = cutter(); return c != null && c.rows.stream().anyMatch(r -> Math.abs(r.start - t) < 0.06); }
    private void still() { Cutter c = cutter(); if (c != null) { c.typed = Double.NaN; if (c.player.playing()) c.player.pause(); } }
    private Rectangle line(int r) { Cutter c = cutter(); return c.table.getCellRect(r, 0, true).union(c.table.getCellRect(r, 6, true)); }
    private Hint inRow(int r, String why, Supplier<Hint> then) { Cutter c = cutter(); return c.table.getSelectedRow() == r && c.table.getSelectedRowCount() == 1 ? then.get() : press(why, c.table, line(r)); }
    private boolean each(Predicate<Cutter.Row> p) { Cutter c = cutter(); return c != null && c.rows.size() > 2 && p.test(c.rows.get(1)) && p.test(c.rows.get(2)); }

    private void write() {
        adding = Part.CUT;
        act("Search for a song", () -> app.link.requestFocusInWindow(), () -> looking() ? await("Searching the music sites. This can take some seconds…", app.link)
                : press("Songs start here. Click the box, type an artist or a title you like, and press <b>Enter</b> or <b>Add</b>. This is a real search. You can paste a link here as well.", app.link).and(app.linkBtn), () -> searched() && (!looking() || waited > 165));
        act("Bring in the practice songs", () -> mix() != null ? await("One moment, they are being read…", null) : press(found()
                + "<br><br><b>From here on we use two practice songs.</b> They come with the app, so that every step fits. Press <b>Add files…</b> to bring them in. Outside the tutorial, this button opens the music on your " + Os.PC + ".", app.filesBtn), () -> read(mix()) && read(beat()));
        act("Tick what to save", () -> on(mix(), "These are the two practice songs.", () -> press("Only ticked songs are saved. Tick the box in front of <b>Practice mix</b>.", app.items, tick(mix()))), () -> read(mix()) && mix().checked && app.item == mix());
        act("Open Listen and cut", () -> press("This mix is one long file with three tunes in it. Press <b>Listen and cut</b> to take it apart.", app.listenBtn), () -> cutter() != null);
        cutting = true;
        act("Listen to it", () -> { Cutter c = cutter(); return c.player.playing() ? press("The picture shows how loud it is. This mix changes after 20 seconds, and again after 40. Press <b>Pause</b> when you have heard enough.", c.playBtn) : press("Press <b>Play</b>, or the space bar.", c.playBtn); },
                () -> heard > 0 && !cutter().player.playing());
        act("Cut at the second tune", this::still, () -> place("The second tune begins after 20 seconds.", 20, false, "The line is there now. Press <b>Cut here</b>, or M. Everything after it becomes a new track."), () -> cutAt(20));
        act("Cut at the third tune", this::still, () -> place("The third one begins after 40 seconds.", 40, false, "Press <b>Cut here</b> again."), () -> cutAt(40));
        act("Name a track", () -> { Cutter c = cutter(); return press(c.table.isEditing() ? "Type a name such as <b>Opening</b> and press Enter." : "Double-click the title of the first track to give it a name.", c.table, c.table.getCellRect(0, 4, true)); },
                () -> { Cutter c = cutter(); return c != null && !c.table.isEditing() && !c.rows.get(0).title.startsWith("Track"); });
        act("Hear your track", this::still, () -> inRow(0, "Click the first track, the one you named.", () -> cutter().player.playing()
                ? press("This is exactly what the file will contain: it stops at the next cut. Press <b>Pause</b> when you have heard enough.", cutter().playBtn)
                : press("Before you use the cuts, listen to one. Press <b>Play track</b>.", cutter().hearBtn)), () -> heard > 0 && !cutter().player.playing());
        act("Use the cuts", () -> press("Press <b>Use these cuts</b> to go back with them. Nothing is saved to your " + Os.PC + " yet.", cutter().okBtn), () -> cutter() == null && mix().marks().size() > 2);
        cutting = false;
        act("Save the tracks", () -> press("Now press this. Three files go into the folder shown at <b>Save to</b>.", app.downloadBtn), () -> worked && Files.isDirectory(out.resolve(Practice.MIX)));

        adding = Part.SPLIT;
        act("Choose the beat", () -> { if (read(mix()) && mix().checked) app.itemModel.check(mix(), false); },
                () -> on(beat(), "A song can be taken apart too, into drums, bass and so on. These parts are called stems.", () -> press("Tick it, so that it is saved.", app.items, tick(beat()))), () -> read(beat()) && app.item == beat() && beat().checked);
        act("Split into stems", () -> press("Tick <b>Split into stems</b>.", app.stems.on), () -> beat().stems.on);
        act("Choose 4 stems", () -> press("This chooses the parts. Open it and choose <b>4 stems</b>: vocals, drums, bass and other.", app.stems.kind), () -> beat().stems.recipe.kind() == Stems.Kind.FOUR);
        act("Keep drums and other", () -> {
            for (Component x : app.stems.parts.getComponents()) if (x instanceof JCheckBox b && b.isSelected() && Set.of("Vocals", "Bass").contains(b.getText())) return press("We only need <b>Drums</b> and <b>Other</b>. Untick <b>" + b.getText() + "</b>.", b);
            return press("Tick <b>Drums</b> and <b>Other</b>.", app.stems.parts);
        }, () -> beat().stems.recipe.parts().equals(List.of("Drums", "Other")));
        act("Get them in the list", () -> press("Tick this too. The finished stems are then added to your list, ready to work on.", app.stems.addBox), () -> app.stems.addBox.isSelected());
        act("Save and split", () -> press("Press this to save the song and split it.", app.downloadBtn), () -> worked && read(drums()));

        adding = Part.LOOPS;
        act("Open the drums", () -> { if (read(beat())) { app.itemModel.check(beat(), false); beat().stems.on = false; app.itemModel.refresh(); } }, () -> on(drums(), "The drums are a file of their own now.", () -> press("Only the drums are left in this one. Press <b>Listen and cut</b> to make loops from it.", app.listenBtn)), () -> cutter() != null);
        cutting = true;
        act("Start of the first loop", this::still, () -> place("A loop should begin on the first beat of a bar. In this song, one comes after about five and a half seconds.", 5.6, true, "Now the line is exactly on the hit, and that makes a loop tight. Press <b>Cut here</b>."), () -> cutAt(Practice.LEAD));
        act("Start of the second loop", this::still, () -> place("Four bars later the rhythm changes a little.", 16.7, true, "Press <b>Cut here</b>. The first loop is between the two cuts."), () -> cutAt(Practice.LEAD + Practice.LOOP));
        act("End of the second loop", this::still, () -> place("And four bars after that, the second loop ends.", 27.9, true, "Press <b>Cut here</b>. That makes two loops."), () -> cutAt(Practice.LEAD + 2 * Practice.LOOP));
        act("Hear it repeat", () -> { still(); heard = 0; skipped = false; }, () -> {
            Cutter c = cutter();
            return inRow(1, "Track 2 is the first loop. Click it.", () -> !c.loopBox.isSelected() ? press("Tick <b>Loop</b>, so that it plays over and over.", c.loopBox)
                    : !c.player.playing() ? press("Press <b>Play track</b>.", c.hearBtn)
                    : press("In a moment you hear the end run into the start. A loop that was cut well goes on without a gap. Press <b>Pause</b> when you have heard it.", c.playBtn));
        }, () -> heard > 0 && !cutter().player.playing());
        act("Short fades", () -> inRow(1, "Click track 2 again.", () -> {
            Cutter c = cutter(); Cutter.Row r = c.rows.get(1);
            return r.fadeIn <= 0 ? press("Tick <b>Fade in</b>. For a loop it takes only 2 ms: too short to hear, but it stops clicks.", c.inBox)
                    : r.fadeOut <= 0 ? press("Tick <b>Fade out</b> as well. It is 5 ms long.", c.outBox) : press("Tick <b>Same for every track</b>, and the second loop gets these fades too.", c.everyBox);
        }), () -> each(r -> r.fadeIn > 0 && r.fadeOut > 0));
        act("Tempo", () -> {
            Cutter c = cutter(); int r = c.rows.get(1).bars == Practice.BARS ? 2 : 1;
            return inRow(r, r == 1 ? "Click track 2." : "Now the second loop. Click track 3.", () -> press(r == 1 ? "How long is this loop? Choose <b>4 bars</b>. It then says " + Practice.TEMPO + " BPM, and that goes into the file name." : "This one has <b>4 bars</b> too.", c.barsBox));
        }, () -> each(r -> r.bars == Practice.BARS));
        act("Name the loops", () -> {
            Cutter c = cutter(); int r = c.rows.get(1).title.startsWith("Track") || c.table.isEditing() && c.table.getEditingRow() == 1 ? 1 : 2;
            String s = r == 1 ? "Dusty break" : "Loose break";
            return press(c.table.isEditing() ? "Type a name such as <b>" + s + "</b> and press Enter." : "Double-click the title of track " + (r + 1) + " to give this loop a name.", c.table, c.table.getCellRect(r, 4, true));
        }, () -> each(r -> !r.title.startsWith("Track")) && !cutter().table.isEditing());
        act("Use the loops", this::still, () -> press("Press <b>Use these cuts</b>.", cutter().okBtn), () -> cutter() == null && drums().marks().size() > 3);

        adding = Part.QUEUE; cutting = false;
        act("Leave out the rest", () -> on(drums(), "Back to the drums.", () -> { int r = drums().marks().get(0).on ? 0 : 3; return press("Tracks 2 and 3 are your loops, the others are what was left over. Untick track " + (r + 1) + ", so that it isn't saved.", app.songs, app.songs.getCellRect(r, 0, true)); }),
                () -> read(drums()) && drums().checked && drums().marks().size() > 3 && !drums().marks().get(0).on && !drums().marks().get(3).on);
        act("Start a sample pack", () -> press("Tick <b>Sample pack</b>. Loops from many songs then go into one folder, with short names and a list of where each came from.", app.packBox), () -> app.packBox.isSelected());
        act("Name the pack", () -> { named = false; app.packName.requestFocusInWindow(); }, () -> press("Type a name for the pack such as <b>" + Practice.PACK + "</b> and press Enter. To add to a pack later, use the same name again.", app.packName), () -> named);
        act("Save as WAV", () -> press("Samplers want <b>WAV</b>, so choose that. An MP3 has a tiny gap at the start, and that spoils a loop.", app.formatBox), () -> app.formatBox.getSelectedItem() == Exporter.Format.WAV);
        act("Add the loops to the queue", () -> press("You could save them now. But with more songs to come, press <b>Add to queue</b>: the work waits there, with everything you chose.", app.waitBtn), () -> app.queue != null && app.queue.open() > 0);
        act("Go on with another song", () -> on(mix(), "While the loops wait, you can go on with something else.", () -> press("Tick <b>Practice mix</b>.", app.items, tick(mix()))), () -> app.item == mix() && mix().checked);
        act("Other choices for this one", () -> app.packBox.isSelected() ? press("This one isn't for the pack, so untick <b>Sample pack</b>. The loops in the queue keep their own choices.", app.packBox)
                : press("Choose <b>MP3 320 kbps</b> for this one.", app.formatBox), () -> !app.packBox.isSelected() && app.formatBox.getSelectedItem() == Exporter.Format.MP3_320);
        act("Add it as well", () -> press("Press <b>Add to queue</b> again.", app.waitBtn), () -> app.queue.open() > 1);
        act("Open the queue", () -> press("Two songs are waiting. Press <b>Queue</b> to see them.", app.queueBtn), () -> app.queueBox != null && app.queueBox.isShowing());
        act("What waits there", () -> app.queueBox.table.clearSelection(), () -> press("Each line keeps what you chose for it: the loops become a pack in WAV, the mix becomes three MP3s. Changing a song in the list later doesn't change it here. Click the first line to select it.", app.queueBox.table, app.queueBox.table.getCellRect(0, 0, true).union(app.queueBox.table.getCellRect(0, app.queueBox.table.getColumnCount() - 1, true))),
                () -> app.queueBox.table.getSelectedRow() >= 0);
        act("Start it", () -> press("With many songs it goes like this:<br><b>1.</b> Search for an artist or open a playlist.<br><b>2.</b> Tick songs, cut or split them, choose a format.<br><b>3.</b> Add to queue, and go on with the next search.<br><b>4.</b> Start it once, for example before you go to bed. It is kept when you close the app.<br><br>Press <b>Start queue</b> now.", app.queueBox.go), () -> worked && app.queue.open() == 0);
    }

    // =========================================================================== going on

    private Cutter cutter() { return app.cutter != null && app.cutter.isShowing() ? app.cutter : null; }
    boolean over() { return now >= acts.size(); }
    String title() { return over() ? "" : acts.get(now).title; }
    Part part() { return over() ? null : acts.get(now).part; }
    int count() { return acts.size(); }

    private void enter() { heard = ticks = 0; goOn = worked = false; said = null; waited = 0; if (!over()) acts.get(now).enter.run(); }

    void tick() {
        if (closed) return;
        fit(false);
        if (!ready) {
            if (read(mix()) && read(beat()) && (from == Part.SPLIT || read(drums()))) { ready = true; setup(); enter(); draw(); }
        } else if (!over()) {
            ticks++;
            boolean busy = app.busy();
            waited = looking() ? waited + 1 : 0;
            Cutter c = cutter();
            if (c != null && c.player.playing() && ++heard == 20 && title().equals("Hear it repeat") && !skipped) { skipped = true; c.go(c.rows.get(2).start - 2.6); }
            Act a = acts.get(now);
            List<Path> made = List.of(stem("Drums"), stem("Other"));
            if (worked && !busy && ticks == saidAt + 4 && title().equals("Save and split") && drums() == null && made.stream().allMatch(Files::isRegularFile)) app.add(made, false); // whatever became of the tick box
            if (!busy && !Lock.clicking() && (goOn || a.done.getAsBoolean())) {
                now++;
                if (over() || acts.get(now).part != a.part) main.tour.done(a.part);
                enter(); draw();
            }
        }
        point();
    }

    /** What is to be done now. */
    Hint hint() {
        if (!ready) return await("One moment, the songs are being read…", null);
        if (over()) return new Hint(Way.END, "In <b>" + out.getFileName() + "</b> you find the tracks of the mix, the stems, and a pack with two drum loops, ready for a sampler. <b>Sources.txt</b> in the pack says where they came from.", null, null, List.of());
        if (app.busy()) return await(part() == Part.SPLIT ? splitting() : part() == Part.QUEUE ? "The queue is working. In the app you could go on with other songs meanwhile." : "Saving…", part() == Part.QUEUE ? app.queueBox.table : app.progress);
        if (part() == Part.QUEUE && now == acts.size() - 1 && !app.queueBox.isShowing()) return press("Press <b>Queue</b> to see it again.", app.queueBtn);
        Act a = acts.get(now);
        if (a.cut && cutter() == null) return await("One moment…", null);
        Hint h = a.hint.get();
        return said == null || ticks < saidAt + 50 ? h : new Hint(h.way, "That didn't work. The app says: " + said.replace("<", "&lt;") + "<br><br>" + h.text, h.at, h.spot, h.also); // it should have gone on by now

    }

    private String splitting() {
        Stems.Speed s = app.stems.speed;
        return "Splitting… <b>Note:</b> this song's stems were made beforehand, so it only takes a few seconds. Your own songs take longer: " + (s != null ? "about " + Stems.about(s.song(Stems.Kind.FOUR, Stems.Quality.NORMAL)) + " each on this computer."
                : "from some seconds with a good graphics card to a few minutes without one. The first time, the splitter has to be downloaded too.");
    }

    void forward() { if (over()) app.openFolder(out.resolve(packFolder())); else if (mute()) { goOn = true; tick(); } }
    /** Nothing has played for a while, so perhaps this computer has no sound. Then the step can be passed over. */
    private boolean mute() { return ready && Set.of("Listen to it", "Hear your track", "Hear it repeat").contains(title()) && ticks > 200 && heard == 0; }
    private String packFolder() { for (Queue.Entry e : app.queue.all()) { String p = Json.str(Json.obj(e.all, "opt"), "pack"); if (p != null) return Exporter.safe(p, 80); } return "."; }

    // =========================================================================== ending it

    /** Asks first, unless everything is done. */
    void stop() {
        if (closed || asking) return;
        if (!over()) {
            asking = true;
            still();
            Object[] o = {"End tutorial", "Go on"};
            Window w = cutter() != null ? cutter() : app.queueBox != null && app.queueBox.isShowing() ? app.queueBox : app.frame;
            int r;
            try { r = JOptionPane.showOptionDialog(w, "End the tutorial now?\n\nYou go back to your own list, which is as you left it.\nThe Tutorial button lets you begin again, also with a single part.", "Tutorial", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, o, o[1]); }
            finally { asking = false; }
            if (r != 0) return;
        }
        end();
    }

    void end() {
        if (closed) return;
        closed = true;
        clock.stop(); Lock.on(null);
        ring.leave(); nextRing.leave(); bubble.leave();
        if (app.cutter != null) app.cutter.quit();
        if (app.queueBox != null) app.queueBox.dispose();
        app.cancel = true;
        app.frame.setVisible(false);
        back.run();
        ended.run();
        javax.swing.Timer t = new javax.swing.Timer(200, null);
        t.addActionListener(e -> { // once nothing is being written any more
            if (app.busy()) return;
            t.stop();
            if (app.queue != null) app.queue.close();
            Exporter.deleteTree(queue);
            app.drop();
            try { prefs.removeNode(); } catch (BackingStoreException | IllegalStateException ignored) { /* it is cleared next time */ }
        });
        t.start();
    }

    // =========================================================================== the lock

    /** Lets mouse and keys through only to what the step is about, the tutorial's own buttons, and message boxes. It is put in once, and does nothing without a lesson. */
    private static final class Lock extends EventQueue {
        private static Lock it;
        private Lesson on;
        private boolean held; // the mouse button went down on something that may be used
        private long down;    // since when a button is down, or 0

        static void on(Lesson l) {
            if (it == null) { if (l == null) return; it = new Lock(); Toolkit.getDefaultToolkit().getSystemEventQueue().push(it); }
            it.on = l; it.held = false; it.down = 0;
        }

        /** In the middle of a click, such as the second one of a double-click, which could still untick what the first one ticked. */
        static boolean clicking() { return it != null && it.down != 0 && System.nanoTime() - it.down < 3_000_000_000L; }

        @Override protected void dispatchEvent(AWTEvent e) {
            Lesson l = on;
            if (l != null && !l.asking && !l.closed) {
                if (e instanceof MouseEvent m && !mouse(l, m)) return;
                if (e instanceof KeyEvent k && !l.may(k)) { k.consume(); return; }
            }
            super.dispatchEvent(e);
        }

        private boolean mouse(Lesson l, MouseEvent e) {
            if (e.getID() == MouseEvent.MOUSE_PRESSED) down = System.nanoTime(); else if (e.getID() == MouseEvent.MOUSE_RELEASED) down = 0;
            switch (e.getID()) {
                case MouseEvent.MOUSE_PRESSED -> { held = l.may(e); if (!held) l.bubble.nudge(); return held; }
                case MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED, MouseEvent.MOUSE_DRAGGED -> { return held; }
                case MouseEvent.MOUSE_WHEEL -> { return l.may(e); }
                default -> { return true; }
            }
        }
    }

    /** The app's own windows. Anything else, such as a question, is free. */
    private boolean ours(Window w) { return w == app.frame || w == app.cutter || w == app.queueBox && w != null; }

    private boolean may(MouseEvent e) {
        Component src = e.getComponent();
        Window w = src instanceof Window x ? x : SwingUtilities.getWindowAncestor(src);
        if (!ours(w)) return true;
        Component c = SwingUtilities.getDeepestComponentAt(src, e.getX(), e.getY());
        if (c == null) return false;
        for (Component p = c; p != null; p = p.getParent()) if (p == bubble || p == side || p == bar || p instanceof JPopupMenu) return true;
        if (e.getID() == MouseEvent.MOUSE_PRESSED && e.getButton() != MouseEvent.BUTTON1 || Os.right(e)) return false;
        Hint h = hint();
        if (h.way == Way.PRESS && inside(c, h.at) && (h.spot == null || h.spot.contains(SwingUtilities.convertPoint(src, e.getPoint(), h.at)))) return true;
        return h.also.stream().anyMatch(a -> inside(c, a));
    }
    private static boolean inside(Component c, Component of) { return of != null && (c == of || of instanceof Container x && SwingUtilities.isDescendingFrom(c, x)); }

    private boolean may(KeyEvent e) {
        Window w = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusedWindow();
        if (w != null && !ours(w)) return true;
        Component f = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        int k = e.getKeyCode();
        boolean menu = MenuSelectionManager.defaultManager().getSelectedPath().length > 0, editing = f instanceof JTextComponent && SwingUtilities.getAncestorOfClass(JTable.class, f) != null;
        if (menu) return true;
        if (k == KeyEvent.VK_ESCAPE && !editing) { if (e.getID() == KeyEvent.KEY_PRESSED) SwingUtilities.invokeLater(this::stop); return false; }
        if (k == KeyEvent.VK_TAB || e.getKeyChar() == '\t') return false;
        Hint h = hint();
        List<Component> on = new ArrayList<>(h.also);
        if (h.way == Way.PRESS && h.at != null) on.add(h.at);
        if (f instanceof JTextComponent || f instanceof AbstractButton || f instanceof JComboBox<?>) return on.stream().anyMatch(a -> inside(f, a));
        Cutter c = cutter();
        if (c == null) return false;
        if (e.getID() == KeyEvent.KEY_TYPED) return true; // what they do hangs on the press
        Component b = switch (k) { case KeyEvent.VK_SPACE -> c.playBtn; case KeyEvent.VK_M -> c.cutBtn; case KeyEvent.VK_S -> c.snap; case KeyEvent.VK_L -> c.loopBox; default -> null; };
        return b != null && on.contains(b);
    }

    // =========================================================================== what is shown

    private void fit(boolean force) {
        boolean w = app.frame.getContentPane().getWidth() >= WIDE;
        if (w == wide && !force) return;
        wide = w; draw();
    }

    private static JPanel card(boolean big) {
        JPanel card = new JPanel(new BorderLayout(10, 10));
        card.setBackground(Ui.CARD);
        card.setBorder(new CompoundBorder(new LineBorder(Ui.LINE, 1, true), big ? new EmptyBorder(12, 12, 10, 12) : new EmptyBorder(5, 14, 5, 8)));
        return card;
    }

    private void draw() {
        side.removeAll(); bar.removeAll();
        side.setVisible(wide); bar.setVisible(!wide);
        JPanel card = card(wide);
        JButton end = Ui.small(over() ? "Close the tutorial" : "End tutorial", Glyph.CROSS, e -> stop());
        end.setFocusable(false);
        List<Act> mine = over() ? List.of() : acts.stream().filter(a -> a.part == part()).toList();
        if (wide) {
            JLabel head = Ui.label(over() ? "All done" : "Tutorial"); head.setFont(Ui.font(Font.BOLD, 14));
            JPanel l = new JPanel(); l.setOpaque(false); l.setLayout(new BoxLayout(l, BoxLayout.Y_AXIS));
            for (Part p : Part.values()) {
                boolean past = over() || p.ordinal() < part().ordinal(), here = !over() && p == part();
                line(l, p.ordinal() + 1 + ".  " + p.label, new Dot(past, here), here, past, 0);
                if (here) for (Act a : mine) { int i = acts.indexOf(a); line(l, a.title, new Dot(i < now, i == now), i == now, i < now, 20); }
            }
            card.add(head, BorderLayout.NORTH); card.add(l, BorderLayout.CENTER); card.add(Ui.row(end, Box.createHorizontalGlue()), BorderLayout.SOUTH);
        } else {
            List<Component> r = new ArrayList<>();
            if (over()) r.add(Ui.label("You have done the whole tutorial."));
            else {
                r.add(Ui.label(part().ordinal() + 1 + " of " + Part.values().length + " · " + part().label)); r.add(Box.createHorizontalStrut(10));
                for (Act a : mine) { int i = acts.indexOf(a); JLabel d = new JLabel(new Dot(i < now, i == now)); d.setToolTipText(a.title); r.add(d); }
                JLabel x = Ui.label(title()); x.setForeground(MARK); r.add(Box.createHorizontalStrut(8)); r.add(x);
            }
            r.add(Box.createHorizontalGlue()); r.add(end);
            card.add(Ui.row(r.toArray(Component[]::new)), BorderLayout.CENTER);
        }
        (wide ? side : bar).add(card, BorderLayout.CENTER);
        app.frame.validate(); side.repaint(); bar.repaint();
    }

    private static void line(JPanel l, String s, Icon dot, boolean here, boolean past, int in) {
        JLabel x = Ui.plain(s);
        x.setFont(Ui.font(here ? Font.BOLD : Font.PLAIN, in == 0 ? 13 : 12)); x.setForeground(here && in > 0 ? MARK : past ? Ui.MUTED : Ui.NAVY);
        x.setIcon(dot); x.setIconTextGap(8); x.setBorder(new EmptyBorder(in == 0 ? 6 : 2, in, 2, 0)); x.setAlignmentX(0);
        l.add(x);
    }

    /** Puts the ring and the bubble in the right window and place. */
    private void point() {
        if (closed) return;
        Hint h = hint();
        Window w = h.at != null ? SwingUtilities.getWindowAncestor(h.at) : cutter() != null ? cutter() : app.queueBox != null && app.queueBox.isShowing() ? app.queueBox : app.frame;
        if (!(w instanceof RootPaneContainer pane) || !w.isShowing()) { ring.leave(); nextRing.leave(); bubble.leave(); return; }
        JLayeredPane over = pane.getLayeredPane();
        long mine = acts.stream().filter(a -> a.part == part()).count(), before = acts.subList(0, Math.min(now, acts.size())).stream().filter(a -> a.part == part()).count();
        bubble.say(over() ? "You know your way around now" : !ready ? "Tutorial" : before + 1 + " of " + mine + " · " + title(), h.text, over() ? "Open the pack" : mute() ? "No sound? Skip" : null, over() ? "Finish" : "End tutorial");
        Rectangle at = null;
        if (h.at != null && h.at.isShowing()) {
            Rectangle r = h.spot != null ? h.spot : new Rectangle(0, 0, h.at.getWidth(), h.at.getHeight());
            if (h.spot != null && !h.spot.equals(seen) && h.at instanceof JComponent j) { // in a small window a list may show only a row or two
                Rectangle v = j.getVisibleRect();
                if (r.y < v.y || r.y + Math.min(r.height, v.height) > v.y + v.height) j.scrollRectToVisible(new Rectangle(v.x, r.y, 1, r.height));
            }
            seen = h.spot;
            if (h.at instanceof JComponent j) r = r.intersection(j.getVisibleRect());
            if (!r.isEmpty()) at = SwingUtilities.convertRectangle(h.at, r, over);
        }
        ring.put(over, h.way == Way.PRESS ? at : null, true); // no line around what does nothing when it is pressed
        if (h.at != shownAt) { bubble.moved = null; shownAt = h.at; }
        Rectangle free = at; // the bubble stays off this
        if (at != null && h.at == app.downloadBtn) free = at.union(SwingUtilities.convertRectangle(app.outDir, new Rectangle(0, -12, 1, 1), over)); // and off the folder, which the words are about
        bubble.put(over, free, w == app.frame && side.isVisible() ? SwingUtilities.convertPoint(side, 0, 0, over).x + 4 : over.getWidth(), h.at instanceof JComboBox<?>);
        nextRing.put(over, over() ? SwingUtilities.convertRectangle(bubble.on.getParent(), bubble.on.getBounds(), over) : null, true);
    }

    /** The mark in front of a step: ticked, now, or still to come. */
    private record Dot(boolean yes, boolean now) implements Icon {
        public int getIconWidth() { return 16; }
        public int getIconHeight() { return 16; }
        public void paintIcon(Component c, Graphics g0, int x, int y) {
            Graphics2D g = Ui.smooth(g0.create());
            g.translate(x, y); g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            if (yes) { g.setColor(Ui.TAG); g.fillOval(0, 0, 16, 16); g.setColor(Ui.CARD); g.drawPolyline(new int[]{4, 7, 12}, new int[]{8, 11, 5}, 3); }
            else { g.setColor(now ? MARK : Ui.MUTED); g.drawOval(1, 1, 13, 13); if (now) g.fillOval(5, 5, 6, 6); }
            g.dispose();
        }
    }

    /** The words next to it. It can be dragged out of the way. */
    final class Bubble extends JPanel {
        final JLabel title = Ui.label(""), words = Ui.plain("");
        final JButton on = new Ui.MainButton("Next", 12, 6, 14), away = Ui.quiet("End tutorial", Glyph.CROSS, e -> stop());
        private String said = "", head = "";
        private long until; // for how long it says that the rest is locked
        Point moved; // where the user put it
        private Point held;

        Bubble() {
            super(new BorderLayout(0, 7));
            setOpaque(false); setBorder(new EmptyBorder(11, 14, 9, 12));
            title.setForeground(MARK); words.setFont(Ui.font(Font.PLAIN, 13)); words.setForeground(Ui.NAVY);
            on.addActionListener(e -> forward());
            for (JButton b : List.of(on, away)) b.setFocusable(false); // so that the keys go on working in Listen and cut
            add(title, BorderLayout.NORTH); add(words, BorderLayout.CENTER); add(Ui.row(on, Box.createHorizontalGlue(), away), BorderLayout.SOUTH);
            MouseAdapter m = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { held = e.getPoint(); }
                @Override public void mouseDragged(MouseEvent e) { moved = new Point(getX() + e.getX() - held.x, getY() + e.getY() - held.y); point(); }
            };
            addMouseListener(m); addMouseMotionListener(m);
        }
        void leave() { Container p = getParent(); if (p != null) { p.remove(this); p.repaint(); } }

        /** Something else was pressed. */
        void nudge() { until = System.currentTimeMillis() + 1600; title.setText("Use what has the blue border"); repaint(); }

        void say(String head, String s, String next, String stop) {
            if (until > 0 && System.currentTimeMillis() > until) { until = 0; title.setText(head); repaint(); }
            String all = head + s + next + stop;
            if (all.equals(said)) return;
            said = all; until = 0;
            title.setText(head); words.setText("<html><body style='width:232px'>" + s.replaceAll("<b>(\\d+:[\\d:.]+)</b>", "<b style='font-family:" + Os.CLOCK + ";font-size:14px'>$1</b>") + "</body></html>");
            on.setVisible(next != null); if (next != null) on.setText(next); away.setText(stop);
            setSize(getPreferredSize()); validate(); repaint();
        }

        void put(JLayeredPane over, Rectangle at, int w, boolean above) { // w = where the checklist begins. above = the room below is needed for a list
            if (getParent() != over) { leave(); over.add(this, Integer.valueOf(JLayeredPane.PALETTE_LAYER + 1)); }
            Dimension d = getPreferredSize();
            int h = over.getHeight(), gap = 16; // room for the ring and its pulse
            Point p = moved;
            if (p == null) {
                if (at == null) p = new Point((w - d.width) / 2, (h - d.height) / 2);
                else {
                    int x = Math.max(8, Math.min(w - d.width - 8, at.x)), y = Math.max(8, Math.min(h - d.height - 8, at.y));
                    boolean up = at.y - gap - d.height >= 8;
                    if (above && up) p = new Point(x, at.y - gap - d.height);
                    else if (at.y + at.height + gap + d.height <= h - 8) p = new Point(x, at.y + at.height + gap);
                    else if (up) p = new Point(x, at.y - gap - d.height);
                    else if (at.x + at.width + gap + d.width <= w - 8) p = new Point(at.x + at.width + gap, y);
                    else if (at.x - gap - d.width >= 8) p = new Point(at.x - gap - d.width, y);
                    else p = new Point(w - d.width - 8, h - d.height - 8);
                }
            }
            Rectangle r = new Rectangle(Math.max(0, Math.min((moved == null ? w : over.getWidth()) - d.width, p.x)), Math.max(0, Math.min(h - d.height, p.y)), d.width, d.height);
            if (!getBounds().equals(r)) { setBounds(r); validate(); }
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.smooth(g0.create());
            boolean loud = until > System.currentTimeMillis();
            g.setColor(loud ? new Theme.Shade(0xCFEBFF, 0x24506E) : new Theme.Shade(0xF0F9FF, 0x1B2A38)); g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            g.setColor(MARK); g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            g.dispose();
        }
    }
}
