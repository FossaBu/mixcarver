package mixcarver;

import mixcarver.Model.*;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.*;
import java.util.stream.*;
import java.util.*;
import java.util.List;

/**
 * Cuts by ear in the real window: a made-up mix and, if one is given, a link. What it plays is silent.
 * Usage: CutterTest <empty folder> [link to one short song]. Run with -Dmixcarver.settings=mixcarver-test
 */
public final class CutterTest {
    static Cutter open() { for (Window w : Window.getWindows()) if (w instanceof Cutter c && c.isShowing()) return c; return null; }
    static void near(String what, double got, double want, double by) { WindowTest.check(what + " (" + got + ")", Math.abs(got - want) <= by, true); }
    static void mouse(Component c, int id, int x) { c.dispatchEvent(new MouseEvent(c, id, 1, InputEvent.BUTTON1_DOWN_MASK, x, 60, 1, false, MouseEvent.BUTTON1)); }

    /** Drags the line with the mouse, back and forth, while it plays at another speed. */
    static void scrub(Cutter c) throws Exception {
        WindowTest.until("sound", 20, () -> { c.grab(300); boolean there = c.scrubbing(); c.drop(); return there; });
        WindowTest.ui(() -> { c.go(400); c.speedBox.setSelectedItem("2×"); c.toggle(); });
        Thread.sleep(400); double from = c.player.at(); long t = System.nanoTime();
        Thread.sleep(2000); double sec = (System.nanoTime() - t) / 1e9; near("twice as fast", c.player.at() - from, 2 * sec, 0.35);
        double[] mark = {c.rows.get(1).start};
        int[] x = {0};
        WindowTest.ui(() -> { x[0] = c.close.getWidth() / 2; mouse(c.close, 501, x[0]); WindowTest.check("held", c.scrubbing() + " " + c.player.playing(), "true false"); });
        double start = c.line(), span = c.close.span();
        for (int i = 0; i < 40; i++) { int k = i; WindowTest.ui(() -> mouse(c.close, 506, x[0] - k * 5)); Thread.sleep(12); }
        near("dragged back", c.line(), start - 195 * span / c.close.getWidth(), 0.3);
        double[] was = {c.line()};
        for (int i = 0; i < 20; i++) { WindowTest.ui(() -> mouse(c.close, 506, -60)); Thread.sleep(40); }
        WindowTest.check("goes on past the edge", c.line() < was[0] - 3, true);
        WindowTest.ui(() -> { was[0] = c.line(); mouse(c.close, 502, -60); near("let go there", c.player.at(), was[0], 0.2); WindowTest.check("dragging pauses", c.player.playing(), false); c.speedBox.setSelectedItem("1×"); });
        near("no cut moved", c.rows.get(1).start, mark[0], 0);
        WindowTest.ui(() -> { c.go(c.rows.get(1).start); int k = c.close.x(c.line()); mouse(c.close, 501, k); mouse(c.close, 506, k + 40); mouse(c.close, 502, k + 40); });
        near("on top of a cut the line moves, not the cut", c.rows.get(1).start, mark[0], 0);
        WindowTest.ui(() -> { c.go(200); c.zoom(-9); near("closest", c.close.span(), 2, 0); c.zoom(1, 0); near("one step out", c.close.span(), 5, 0); c.zoom(9); near("all of it", c.close.span(), 600, 0); WindowTest.check("name", c.zoomed.getText(), "10 min"); c.zoom(-4); });
        WindowTest.ui(() -> { while (c.close.span() > 10) c.zoom(-1); });
        Thread.sleep(200); WindowTest.shot(c.getContentPane(), "zoomed");
        WindowTest.ui(() -> { while (c.close.span() < 60) c.zoom(1); c.go(115); });
    }

    static boolean on(Cutter c) { return c.player.playing(); }

    /** One track or its fade plays to the next cut and stops there. Play goes on. A tap keeps either going. */
    static void playing(Cutter c) throws Exception {
        double end = c.rows.get(2).start, start = c.rows.get(1).start;
        WindowTest.ui(() -> { c.toggle(); if (c.player.playing()) c.toggle(); c.table.setRowSelectionInterval(1, 1); c.outTime.setValue(1.0); c.fadeBtn.doClick(); });
        WindowTest.until("the fade ends", 6, () -> !on(c)); near("at the next cut", c.player.at(), end, 0.001);
        WindowTest.ui(() -> { c.hear(); near("this track from its start", c.player.at(), start, 0.3); while (c.close.span() < 60) c.zoom(1); c.go(end - 10); });
        Thread.sleep(200);
        WindowTest.ui(() -> { int k = c.close.x(end - 2); mouse(c.close, 501, k); mouse(c.close, 506, k + 2); mouse(c.close, 502, k + 2); WindowTest.check("a tap plays on", c.player.playing(), true); near("from there", c.player.at(), end - 2, 0.3); });
        WindowTest.until("the track ends", 6, () -> !on(c)); near("still at the cut", c.player.at(), end, 0.001);
        WindowTest.ui(() -> { c.go(end - 1.5); c.toggle(); }); Thread.sleep(2500); WindowTest.check("Play goes through cuts", on(c) + " " + (c.player.at() > end + 0.4), "true true");
        WindowTest.ui(() -> { int k = c.close.x(end - 1); mouse(c.close, 501, k); mouse(c.close, 502, k); }); Thread.sleep(2000); WindowTest.check("after a tap too", on(c) + " " + (c.player.at() > end + 0.4), "true true");
        WindowTest.ui(() -> { c.toggle(); c.hear(); c.go(end - 1); c.toggle(); c.toggle(); }); Thread.sleep(2000); WindowTest.check("pausing goes back to playing on", on(c) + " " + (c.player.at() > end + 0.4), "true true");
        WindowTest.ui(() -> { c.toggle(); c.hear(); int k = c.close.getWidth() / 2; mouse(c.close, 501, k); mouse(c.close, 506, k + 30); mouse(c.close, 502, k + 30); WindowTest.check("a drag stops it", c.player.playing(), false); c.go(start + 20); c.hear(); c.go(start + 30); c.cut(); });
        Thread.sleep(700); WindowTest.check("a cut made while it plays doesn't stop it", on(c) + " " + c.rows.size(), "true 4");
        WindowTest.ui(() -> { c.toggle(); c.table.setRowSelectionInterval(2, 2); c.remove(); });
    }

    /** One track over and over, without a gap. */
    static void loops(Cutter c) throws Exception {
        double[] was = new double[2];
        WindowTest.ui(() -> {
            was[0] = c.rows.get(1).start; was[1] = c.rows.get(2).start;
            c.rows.get(2).start = was[0] + 1.3; // a short one, as a drum loop would be
            c.table.setRowSelectionInterval(1, 1); c.loopBox.doClick(); c.hear();
        });
        Thread.sleep(700);
        double from = was[0], last = c.line(), far = 0; int rounds = 0; long t = System.nanoTime(); boolean in = true;
        while (System.nanoTime() - t < 6_000_000_000L) { double now = c.line(); in &= now >= from - 0.02 && now <= from + 1.35; if (now < last - 0.5) { rounds++; far += 1.3; } far += now - last; last = now; Thread.sleep(5); }
        WindowTest.check("still playing, inside the track", c.player.playing() + " " + in, "true true");
        WindowTest.check("it went round", rounds >= 4 && rounds <= 5, true);
        near("no gaps: seconds of sound in 6 seconds", far, 6, 0.12);
        WindowTest.ui(() -> { c.rows.get(2).start = was[0] + 2; }); Thread.sleep(4000);
        WindowTest.check("a cut moved meanwhile", c.player.playing() && c.line() >= from - 0.02 && c.line() <= from + 2.05, true);
        WindowTest.ui(c::toggle); WindowTest.check("paused", c.player.playing(), false);
        WindowTest.ui(c::toggle); Thread.sleep(300); WindowTest.check("play goes on with the loop", c.player.playing() && c.line() >= from && c.line() <= from + 2.05, true);
        WindowTest.ui(() -> c.loopBox.doClick()); Thread.sleep(3200); WindowTest.check("off: it stops at the end", c.player.playing(), false); near("there", c.line(), from + 2, 0.02);
        WindowTest.ui(() -> { c.rows.get(2).start = was[1]; c.go(0); });
    }

    /** Fades of a track, of several, and of all of them. */
    static void fades(Cutter c) throws Exception {
        WindowTest.ui(() -> {
            c.table.setRowSelectionInterval(1, 1);
            c.inTime.setValue(2.0); c.outTime.setValue(4.0);
            WindowTest.check("off until ticked", c.rows.get(1).fadeIn + " " + c.rows.get(1).fadeOut, "0.0 0.0");
            c.inBox.doClick(); c.outBox.doClick();
            WindowTest.check("shown", c.model.getValueAt(1, 5) + "|" + c.model.getValueAt(0, 5), "in 2 s, out 4 s|");
        });
        Thread.sleep(200);
        double s = c.rows.get(1).start, e = c.rows.get(2).start;
        near("silent at the start", c.gain(s), 0, 0.001); near("half", c.gain(s + 1), 0.5, 0.001); near("all", c.gain(s + 5), 1, 0); near("half gone", c.gain(e - 2), 0.5, 0.001); near("next one plain", c.gain(e + 0.1), 1, 0);
        WindowTest.ui(() -> { c.zoom(-9); c.zoom(4); c.go(e - 6); }); Thread.sleep(200); WindowTest.shot(c.getContentPane(), "fades");
        WindowTest.ui(() -> {
            c.table.setRowSelectionInterval(2, 2); WindowTest.check("unticked for another", c.inBox.isSelected() + " " + c.outBox.isSelected(), "false false");
            c.table.setRowSelectionInterval(0, 1); WindowTest.check("the first of several", c.inBox.isSelected(), false);
            c.outTime.setValue(3.0); c.outBox.doClick(); WindowTest.check("only what was changed", c.model.getValueAt(0, 5) + "|" + c.model.getValueAt(1, 5), "out 3 s|in 2 s, out 3 s");
            c.table.setRowSelectionInterval(1, 1); c.everyBox.doClick(); WindowTest.check("all", c.model.getValueAt(0, 5) + "|" + c.model.getValueAt(2, 5), "in 2 s, out 3 s|in 2 s, out 3 s");
            c.table.setRowSelectionInterval(0, 0); c.outTime.setValue(5.0); WindowTest.check("shared while ticked", c.model.getValueAt(1, 5) + "|" + c.model.getValueAt(2, 5), "in 2 s, out 5 s|in 2 s, out 5 s");
            int n = c.rows.size(); c.go((s + e) / 2); c.cut(); int r = c.table.getSelectedRow(); WindowTest.check("a new cut shares them", c.rows.size() + " " + c.model.getValueAt(r, 5), n + 1 + " in 2 s, out 5 s"); c.remove();
            c.table.setRowSelectionInterval(0, 0); c.outTime.setValue(3.0); c.everyBox.doClick(); WindowTest.check("each has its own back", c.model.getValueAt(0, 5) + "|" + c.model.getValueAt(1, 5) + "|" + c.model.getValueAt(2, 5) + "|" + c.outTime.getValue(), "out 3 s|in 2 s, out 3 s||3.0");
            c.table.setRowSelectionInterval(1, 1); c.outTime.setValue(4.0); WindowTest.check("alone again", c.model.getValueAt(0, 5) + "|" + c.model.getValueAt(1, 5), "out 3 s|in 2 s, out 4 s"); c.everyBox.doClick(); c.go((s + e) / 2); c.cut(); int fresh = c.table.getSelectedRow();
            c.everyBox.doClick(); WindowTest.check("one cut meanwhile has none", c.model.getValueAt(fresh, 5) + "|" + c.model.getValueAt(fresh - 1, 5) + "|" + c.model.getValueAt(0, 5), "|in 2 s, out 4 s|out 3 s"); c.table.setRowSelectionInterval(fresh, fresh); c.remove();
            c.table.setRowSelectionInterval(1, 1); c.outTime.setValue(3.0); c.everyBox.doClick(); c.everyBox.doClick(); c.table.setRowSelectionInterval(2, 2); c.outTime.setValue(3.0); c.outBox.doClick();
            c.table.setRowSelectionInterval(0, 0); c.outBox.doClick(); WindowTest.check("off again", c.model.getValueAt(0, 5), "");
            WindowTest.check("one by one again", c.model.getValueAt(1, 5), "in 2 s, out 3 s");
            WindowTest.check("no fade out to play", c.fadeBtn.isEnabled(), false); c.table.setRowSelectionInterval(1, 1);
            for (double f : new double[]{1, 3, 8}) { c.outTime.setValue(f); c.fadeBtn.doClick(); near("starts before a fade of " + f, c.player.at(), e - f - 2, 0.3); }
            c.outTime.setValue(3.0);
        });
    }

    public static void main(String[] a) throws Exception {
        if (System.getProperty("mixcarver.settings") == null) throw new IllegalStateException("use test settings");
        Path out = WindowTest.out = Files.createDirectories(Paths.get(a[0])), mix = out.resolve("DJ - Night.mp3");
        // three tones with swelling loudness, and silence from 100 to 130 seconds
        FileTest.ff("-f", "lavfi", "-i", "aevalsrc='if(between(t,100,130),0,(0.2+0.6*abs(sin(t/7)))*sin(2*PI*t*(300+200*floor(t/115))))':s=44100:d=700", mix.toString());
        Theme.prefs().putBoolean("dark", Boolean.getBoolean("dark"));
        Theme.start();
        WindowTest.ui(() -> { WindowTest.app = new App(); WindowTest.app.start(List.of(mix.toString())); });
        App app = WindowTest.app;
        WindowTest.until("reading", 20, () -> app.item != null && app.item.detailed && app.listenBtn.isEnabled());
        WindowTest.ui(() -> app.outDir.setText(out.resolve("saved").toString()));
        Thread.sleep(300); WindowTest.shot(app.frame, "app");
        SwingUtilities.invokeLater(() -> app.listenBtn.doClick());
        WindowTest.until("window", 10, () -> open() != null);
        Cutter c = open(); near("opens at 20 seconds", c.close.span(), 20, 0);
        Thread.sleep(1500);
        WindowTest.ui(() -> { c.go(103); c.cut(); c.cut(); });
        WindowTest.check("not twice", c.rows.size(), 2);
        WindowTest.ui(() -> { c.go(101); c.toggle(); });
        Thread.sleep(2500);
        WindowTest.ui(() -> { WindowTest.check("playing", c.player.playing(), true); near("moves in real time", c.player.at(), 103.2, 0.6); c.toggle(); });
        double[] at = {c.player.at()};
        Thread.sleep(300); near("stands still", c.player.at(), at[0], 0.001);
        WindowTest.ui(() -> { // typing a time
            WindowTest.check("read times", Stream.of("1:05", "1:05.25", "1:02:03", "65,5", "1:", "x", "", "1:2:3:4").map(Cutter::moment).toList(), List.of(65.0, 65.25, 3723.0, 65.5, Double.NaN, Double.NaN, Double.NaN, Double.NaN));
            for (String[] x : new String[][]{{"3:20.5", "200.5"}, {"11:45", "200.5"}, {"soon", "200.5"}, {"1.45", "105"}, {"2,05", "125"}, {"12.30", "12.3"}, {"1:43.5", "103.5"}}) { c.time.setText(x[0]); c.time.postActionEvent(); near("typed " + x[0], c.line(), Double.parseDouble(x[1]), 0.001); }
        });
        Thread.sleep(200); WindowTest.ui(() -> WindowTest.check("shows it", c.time.getText(), "1:43.50"));
        WindowTest.ui(() -> { c.go(115); c.nudge(5); near("nudge moves the cut", c.rows.get(1).start, 108, 0.001); c.go(250); c.cut(); c.go(400); c.cut(); c.model.setValueAt("Artist B", 2, 3); c.model.setValueAt("Second = song", 2, 4); c.model.setValueAt("4:20", 2, 1); });
        WindowTest.ui(() -> { near("typed time", c.rows.get(2).start, 260, 0.001); c.table.setRowSelectionInterval(3, 3); c.remove(); WindowTest.check("removed", c.rows.size(), 3); });
        Thread.sleep(200);
        WindowTest.ui(() -> { c.go(125); c.table.setRowSelectionInterval(1, 1); });
        Thread.sleep(200); WindowTest.shot(c.getContentPane(), "cutter");
        WindowTest.ui(() -> { int x = c.close.x(108), to = c.close.x(115); mouse(c.close, 501, x); mouse(c.close, 506, x + 5); mouse(c.close, 506, to); mouse(c.close, 502, to); near("dragged", c.rows.get(1).start, 115, 0.2); });
        // a cut jumps onto the line when it comes close, and the line stays where it is
        WindowTest.ui(() -> {
            double was = c.rows.get(1).start; c.go(117.1234); int line = c.close.x(117.1234), from = c.close.x(was);
            mouse(c.close, 501, from); mouse(c.close, 506, from + 8); mouse(c.close, 506, line - 20); near("not from afar", c.rows.get(1).start, c.close.second(line - 20), 0.001);
            mouse(c.close, 506, line - 6); near("onto the line", c.rows.get(1).start, 117.1234, 0.0001); mouse(c.close, 502, line - 6); near("stays there", c.rows.get(1).start, 117.1234, 0.0001); near("the line too", c.line(), 117.1234, 0.0001);
            c.close.dispatchEvent(new java.awt.event.MouseEvent(c.close, 501, 0, 16, line + 7, 5, 1, false, 1)); mouse(c.close, 506, line + 12); near("not stuck to it", c.rows.get(1).start, c.close.second(line + 5), 0.001); mouse(c.close, 506, line + 37); mouse(c.close, 506, line + 11); near("and back on", c.rows.get(1).start, 117.1234, 0.0001); mouse(c.close, 506, line + 60); mouse(c.close, 502, line + 60); near("line unmoved", c.line(), 117.1234, 0.0001);
            near("by its number, without a jump", c.rows.get(1).start, c.close.second(line + 53), 0.001);
            int there = c.close.x(c.rows.get(1).start); mouse(c.close, 501, there); mouse(c.close, 502, there); near("a click goes to the cut", c.line(), c.rows.get(1).start, 0.0001);
        });
        scrub(c); fades(c); loops(c); playing(c);
        WindowTest.ui(() -> { c.go(699.5); c.cut(); WindowTest.check("not at the end", c.rows.size(), 3); c.accept(); });
        WindowTest.until("closed", 5, () -> open() == null);
        List<Mark> ms = app.item.marks();
        WindowTest.check("fades kept", ms.get(0).fadeIn + " " + ms.get(1).fadeIn + " " + ms.get(2).fadeOut, "0.0 2.0 3.0");
        WindowTest.check("tracks", ms.size() + " " + ms.get(2).artist + " " + ms.get(2).title + " " + app.item.use + " " + app.downloadBtn.getText(), "3 Artist B Second = song By hand Save 3 files");
        WindowTest.ui(() -> { ms.get(2).stems.recipe = app.stems.recipe(); ms.get(2).stems.on = true; });
        SwingUtilities.invokeLater(() -> app.listenBtn.doClick());
        WindowTest.until("again", 10, () -> open() != null);
        WindowTest.ui(() -> { open().go(500); open().cut(); open().accept(); });
        WindowTest.until("closed again", 5, () -> open() == null && app.item.marks().size() == 4);
        WindowTest.check("added one, kept the stems", app.item.marks().size() + " " + (app.item.marks().get(2) == ms.get(2)) + " " + app.item.marks().get(2).stems.on, "4 true true");
        WindowTest.ui(() -> { app.item.marks().get(2).stems.on = false; app.stemsChanged(); });
        SwingUtilities.invokeLater(() -> app.downloadBtn.doClick());
        WindowTest.finish("Saved 4 files."); WindowTest.close();
        try (var st = Files.walk(out.resolve("saved"))) { Item t = FileTest.read(st.filter(p -> p.toString().contains("03 - Artist B")).findFirst().orElseThrow()); near("length of the cut", t.duration, 240, 0.1); }
        if (a.length > 1) {
            WindowTest.ui(() -> { app.link.setText(a[1]); app.addLink(); });
            WindowTest.until("link", 40, () -> app.item != null && app.item.file == null && app.item.detailed);
            Item it = app.item;
            WindowTest.ui(() -> app.outDir.setText(out.resolve("saved").toString()));
            SwingUtilities.invokeLater(() -> app.listenBtn.doClick());
            WindowTest.until("downloaded", 60, () -> open() != null);
            Path heard = it.audio;
            if (Heard.dir != null) { Item same = new Item(); same.id = it.id; same.page = it.page; WindowTest.check("found again", same.heard(false) + " " + (heard.equals(same.audio)), "true true"); }
            WindowTest.check("whole song here", Files.size(heard) > 1_000_000, true);
            Thread.sleep(1500); WindowTest.shot(open().getContentPane(), "link");
            WindowTest.ui(() -> { open().go(200); open().cut(); open().go(400); open().cut(); open().accept(); });
            WindowTest.ui(() -> app.log.setText(""));
            long t = System.nanoTime();
            SwingUtilities.invokeLater(() -> app.downloadBtn.doClick());
            WindowTest.finish("Saved 3 files."); WindowTest.close();
            System.out.printf("saved from the same download in %.1fs%n", (System.nanoTime() - t) / 1e9);
            System.out.println(WindowTest.tree(out));
        }
        app.prefs.removeNode();
        System.out.println(WindowTest.bad + FileTest.bad == 0 ? "Cutter test passed." : "FAILED");
        System.exit(0);
    }
}
