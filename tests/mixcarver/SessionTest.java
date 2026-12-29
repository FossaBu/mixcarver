package mixcarver;

import mixcarver.Model.*;
import javax.swing.*;
import java.awt.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;

/**
 * Keeps the work across a crash and across closing. Each step needs a new start of the app, so run it five times, with step 1 to 5.
 * Usage: SessionTest <folder> <step>. Run with -Dmixcarver.settings=mixcarver-test -Dmixcarver.session=<folder>/session
 */
public final class SessionTest {
    static App app;
    static void press(String b) throws Exception { WindowTest.until("question", 10, () -> WindowTest.dialog() != null); Thread.sleep(200); WindowTest.shot(WindowTest.dialog().getContentPane(), "closing"); SwingUtilities.invokeLater(() -> WindowTest.button(WindowTest.dialog(), b).doClick()); }
    static String state() {
        StringBuilder b = new StringBuilder();
        for (Source s : Collections.list(app.sources.elements())) { b.append(s.title).append('\n'); if (s.items != null) for (Item i : s.items) {
            b.append("  ").append(i.checked).append(' ').append(i.artist).append('|').append(i.title).append('|').append(i.album).append(' ').append(i.use).append(' ').append(i.lists.keySet()).append(' ').append(i.cutChoice).append(' ').append(i.edited).append(' ').append(i.cover.pick).append(' ').append(i.stems.on ? i.stems.recipe : "-").append('\n');
            for (Mark m : i.marks()) b.append("    ").append(m.start).append(' ').append(m.display()).append(' ').append(m.on).append(' ').append(m.fadeIn).append(' ').append(m.fadeOut).append(' ').append(m.cover.pick).append(m.cover.custom == null ? 0 : m.cover.custom.length).append(' ').append(m.stems.on ? m.stems.recipe : "-").append('\n');
        } }
        return b.append(Arrays.toString(app.items.getSelectedRows())).append(' ').append(app.shift.getValue()).append(' ').append(app.current == null ? null : app.current.title).toString();
    }

    public static void main(String[] a) throws Exception {
        if (System.getProperty("mixcarver.settings") == null || System.getProperty("mixcarver.session") == null) throw new IllegalStateException("use test settings");
        Path out = WindowTest.out = Files.createDirectories(Paths.get(a[0])), mix = out.resolve("DJ - Night.mp3"), one = out.resolve("Band - Song.mp3"), kept = out.resolve("state.txt");
        int step = Integer.parseInt(a[1]);
        if (step == 1) for (Path p : List.of(mix, one)) FileTest.ff("-f", "lavfi", "-i", "sine=300:d=" + (p == mix ? 700 : 5), p.toString());
        Theme.start();
        WindowTest.ui(() -> { app = WindowTest.app = new App(); app.start(step == 1 ? List.of(mix.toString(), one.toString()) : List.of()); });
        if (step < 4) WindowTest.until("reading", 20, () -> app.files.items.size() == 2 && app.files.items.stream().allMatch(i -> i.detailed));
        Item m = step < 4 ? app.files.items.get(0) : null, s = step < 4 ? app.files.items.get(1) : null;
        String now;
        switch (step) {
            case 1 -> {
                WindowTest.ui(() -> {
                    Source l = new Source("https://example.invalid/album", "An album"); l.album = true; l.items = new ArrayList<>();
                    for (int i = 1; i < 4; i++) { Item x = new Item(); x.id = "id" + i; x.page = "https://example.invalid/" + i; x.rawTitle = "Raw " + i; x.title = "Title " + i; x.artist = x.channel = "Bj\u00f6rk \"B\""; x.duration = 100 + i; x.index = i; x.checked = i != 2; x.detailed = true; l.items.add(x); }
                    app.sources.addElement(l); app.saveRecent();
                    try { Path got = Files.createDirectories(Heard.dir.resolve("part1")).resolve("audio.webm"); Files.write(got, new byte[3_000_000]); Heard.keep(l.items.get(0), got, false); Files.write(got, new byte[9]); } catch (java.io.IOException e) { throw new RuntimeException(e); }
                    app.useText(m, "0:00 A - One\n3:20 B - Two\n6:40 C - Three", "Pasted");
                    List<Mark> k = m.marks(); k.get(0).cover.pick = Cover.Pick.CUSTOM; k.get(0).cover.custom = new byte[]{1, 2, 3}; k.get(1).on = false; k.get(1).fadeIn = 1.5; k.get(1).fadeOut = 4; k.get(2).stems.on = true; k.get(2).stems.recipe = new Stems.Recipe(Stems.Kind.SIX, List.of("Drums", "Guitar"), Stems.Quality.HIGH, Stems.Format.WAV);
                    app.shift.setValue(1.5); app.items.setRowSelectionInterval(1, 1); app.fTitle.setText("New name");
                });
                Files.writeString(kept, state());
                WindowTest.until("autosaved", 15, () -> app.savedLabel.getText().startsWith("Autosaved"));
                WindowTest.ui(() -> app.items.setRowSelectionInterval(0, 0));
                SwingUtilities.invokeLater(() -> app.listenBtn.doClick());
                WindowTest.until("cutter", 10, () -> CutterTest.open() != null);
                WindowTest.ui(() -> { CutterTest.open().go(500); CutterTest.open().cut(); });
                Thread.sleep(4500);
                System.out.println("step 1: crashing on purpose");
                Runtime.getRuntime().halt(0);
            }
            case 2 -> {
                now = state();
                heard(true);
                WindowTest.check("cut-short download tidied", Files.exists(Heard.dir.resolve("part1")), false);
                WindowTest.check("the cuts being made", m.use + " " + m.marks().size() + " " + m.marks().get(3).start, Session.RESCUED + " 4 500.0");
                WindowTest.check("says so", app.progressLabel.getText(), "Mixcarver didn't close normally last time. Your work was recovered.");
                WindowTest.ui(() -> { m.lists.remove(Session.RESCUED); m.use = "Pasted"; app.items.setRowSelectionInterval(1, 1); });
                WindowTest.check("the rest", state(), Files.readString(kept));
                WindowTest.shot(app.frame.getContentPane(), "back");
                SwingUtilities.invokeLater(() -> app.close()); press("Cancel");
                WindowTest.until("still open", 5, () -> WindowTest.dialog() == null && app.frame.isVisible());
                WindowTest.ui(() -> s.album = "Late change");
                Files.writeString(kept, state());
                SwingUtilities.invokeLater(() -> app.close()); end(); press("Keep"); Thread.sleep(8000);
            }
            case 3 -> {
                WindowTest.check("kept", state(), Files.readString(kept));
                heard(true);
                WindowTest.check("says so", app.progressLabel.getText(), "Your work from last time is back.");
                SwingUtilities.invokeLater(() -> app.close()); end(); press("Clear"); Thread.sleep(8000);
            }
            case 4 -> {
                Thread.sleep(1500);
                WindowTest.check("cleared, links stay", app.files.items.size() + " " + app.sources.size() + " " + app.sources.get(0).title + " " + (app.sources.get(0).items == null), "0 1 An album true");
                heard(false);
                Files.writeString(Paths.get(System.getProperty("mixcarver.session")).resolve("work.json"), "{\"sources\":[{");
                WindowTest.check("a second window keeps nothing", Session.open() == null, true);
                SwingUtilities.invokeLater(() -> app.frame.dispose()); System.out.println("step 4 done, " + WindowTest.bad + " bad"); Runtime.getRuntime().halt(0);
            }
            default -> {
                WindowTest.until("log", 5, () -> app.log.getText().contains("couldn't be read"));
                WindowTest.check("put aside", Files.exists(Paths.get(System.getProperty("mixcarver.session")).resolve("work-unreadable.json")), true);
                app.prefs.removeNode(); System.out.println("step 5 done, " + WindowTest.bad + " bad"); Runtime.getRuntime().halt(0);
            }
        }
    }
    /** Whether the song downloaded in step 1 is found again, by its link alone. */
    static void heard(boolean want) {
        Item x = new Item(); x.page = "https://example.invalid/1";
        WindowTest.check("download there", x.heard(false), want); WindowTest.check("not as M4A", x.heard(true), false);
        WindowTest.check("size", Heard.size(), want ? "1 song (3 MB)" : null);
    }
    /** The app ends the program itself, so the result is told on the way out. */
    static void end() { Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("closed by itself, " + WindowTest.bad + " bad"))); }
}
