package mixcarver;

import mixcarver.Model.*;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.stream.*;
import javax.swing.*;

/**
 * Goes through the tutorial as a person does: with the mouse, on whatever it points at, and now and then on something else, which must do nothing.
 * Arguments: an empty folder, dark or light, small or wide, and which part to begin with (CUT, SPLIT, LOOPS, QUEUE), or END to leave it at many points.
 */
public final class TourTest {
    static int wrong, pic;
    static Path dir;
    static App app;
    static void check(String what, boolean ok) { System.out.println((ok ? "ok    " : "WRONG ") + what); if (!ok) wrong++; }
    static void ui(Runnable r) throws Exception { LinksTest.ui(r); }
    static <T> T get(java.util.function.Supplier<T> s) throws Exception { Object[] o = {null}; ui(() -> o[0] = s.get()); @SuppressWarnings("unchecked") T t = (T) o[0]; return t; }
    static boolean wait(int tenths, java.util.function.BooleanSupplier b) throws Exception { for (int i = 0; i < tenths; i++) { if (get(b::getAsBoolean)) return true; Thread.sleep(100); } return false; }

    /** Real mouse events, through the same queue as those of a person. */
    static void click(Component c, Rectangle r, int times) throws Exception {
        ui(() -> {
            Window w = SwingUtilities.getWindowAncestor(c);
            Rectangle v = r != null ? r : new Rectangle(0, 0, c.getWidth(), c.getHeight());
            Point p = SwingUtilities.convertPoint(c, v.x + (c instanceof JCheckBox ? 10 : v.width / 2), v.y + v.height / 2, w);
            EventQueue q = Toolkit.getDefaultToolkit().getSystemEventQueue();
            for (int n = 1; n <= times; n++) for (int id : new int[]{MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED})
                q.postEvent(new MouseEvent(w, id, System.currentTimeMillis(), id == MouseEvent.MOUSE_PRESSED ? InputEvent.BUTTON1_DOWN_MASK : 0, p.x, p.y, n, false, MouseEvent.BUTTON1));
        });
        Thread.sleep(60);
    }

    static void look(Lesson l, String name) throws Exception {
        Thread.sleep(260);
        ui(() -> {
            if (l.bubble.getParent() == null) { check(name + ": something is shown", false); return; }
            Lesson.Hint h = l.hint(); Container over = l.bubble.getParent();
            check(name + ": the words are inside the window", new Rectangle(over.getSize()).contains(l.bubble.getBounds()) && l.bubble.away.isShowing());
            boolean next = l.nextRing.getParent() != null && l.nextRing.pulsing(), ring = l.ring.getParent() != null && l.ring.pulsing();
            check(name + ": one thing pulses", next != ring || l.app.busy());
            check(name + ": it moves on by what is highlighted, not by a Next button", l.over() || !l.bubble.on.isVisible());
            if (ring) {
                Rectangle r = h.spot() != null ? h.spot() : new Rectangle(0, 0, h.at().getWidth(), h.at().getHeight());
                check(name + ": it can be pressed", h.at().isEnabled() && !l.bubble.getBounds().intersects(SwingUtilities.convertRectangle(h.at(), r, over)) && l.ring.getBounds().intersects(SwingUtilities.convertRectangle(h.at(), r, over)));
            }
            Component c = SwingUtilities.getRootPane(l.bubble);
            try { var i = new java.awt.image.BufferedImage(c.getWidth(), c.getHeight(), 1); c.paint(i.getGraphics()); javax.imageio.ImageIO.write(i, "png", dir.resolve(String.format("%02d-%s.png", pic++, name.replaceAll("[^\\w ]", ""))).toFile()); } catch (Exception e) { throw new RuntimeException(e); }
        });
    }

    /** What could go wrong if it could be pressed now. */
    static String state(Lesson l) {
        App a = l.app;
        return l.now + " " + a.files.items.stream().map(i -> i.checked + "" + i.marks().size() + i.stems.on).toList() + a.item + a.packBox.isSelected() + a.formatBox.getSelectedItem() + a.splitBox.isSelected() + a.busy() + a.sources.size()
                + (a.cutter == null ? "" : a.cutter.rows.size() + " " + a.cutter.inBox.isSelected() + a.cutter.loopBox.isSelected() + a.cutter.rows.stream().map(r -> r.start + r.title).toList()) + (a.queue == null ? "" : a.queue.open());
    }

    static void elsewhere(Lesson l) throws Exception {
        List<Component> l2 = get(() -> { Cutter c = l.app.cutter; App a = l.app; Lesson.Hint h = l.hint(); List<Component> x = new ArrayList<>(c != null && c.isShowing() ? List.of(c.cutBtn, c.okBtn, c.noBtn, c.close, c.everyBox, c.loopBox, c.snap, c.artistBtn)
                : a.queueBox != null && a.queueBox.isShowing() ? List.of(a.queueBox.go, a.queueBox.remove) : List.of(a.downloadBtn, a.waitBtn, a.listenBtn, a.splitBox, a.packBox, a.stems.on, a.sourceList, a.siftBox, a.queueBtn, a.engineBtn));
            x.removeIf(k -> k == h.at() || h.also().contains(k) || !k.isShowing() || SwingUtilities.getWindowAncestor(k) == SwingUtilities.getWindowAncestor(l.bubble) && SwingUtilities.convertRectangle(k, new Rectangle(k.getSize()), l.bubble.getParent()).intersects(l.bubble.getBounds())); return x; });
        String was = get(() -> state(l));
        for (Component c : l2) click(c, null, 1);
        Thread.sleep(150); String now = get(() -> state(l));
        if (!was.equals(now)) { check("other buttons do nothing at " + get(l::title) + "\n   " + was + "\n   " + now, false); }
        else locked += l2.size();
    }
    static boolean twice;
    static void part(Component c, int id) throws Exception {
        ui(() -> { Window w = SwingUtilities.getWindowAncestor(c); Point p = SwingUtilities.convertPoint(c, 10, c.getHeight() / 2, w);
            Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent(new MouseEvent(w, id, System.currentTimeMillis(), id == MouseEvent.MOUSE_PRESSED ? InputEvent.BUTTON1_DOWN_MASK : 0, p.x, p.y, 2, false, MouseEvent.BUTTON1)); });
    }
    static int locked, last;
    static boolean slips, quick = Boolean.getBoolean("quick");

    /** Does what it says once. */
    static void act(Lesson l) throws Exception {
        Lesson.Hint h = get(l::hint);
        if (l.now != last) return; // look at it first
        if (h.at() == null || get(() -> !l.ring.pulsing() || !h.at().isEnabled())) { Thread.sleep(150); return; }
        Component at = h.at(); App a = l.app; Cutter c = a.cutter;
        if (h.text().contains("<b>Pause</b>")) Thread.sleep(get(l::title).startsWith("Hear") ? 5500 : 1000);
        if (c != null && at == c.time && !slips) { // what a tester did: the old digits stayed, and a wrong time was entered
            slips = true;
            click(at, null, 1); check("a click marks the whole time", get(() -> c.time.getText().equals(c.time.getSelectedText())));
            for (String s : List.of("0:00.20", "soon")) {
                ui(() -> { c.time.setText(s); c.time.postActionEvent(); }); Thread.sleep(300);
                check("it says so after " + s + ": " + get(() -> l.hint().text()), get(() -> l.hint().at() == c.time && (l.hint().text().contains("went to") || l.hint().text().contains("couldn't")) && l.ring.pulsing()));
            }
            look(l, "after a wrong time");
            ui(() -> { c.time.setText("0.20"); c.time.postActionEvent(); }); Thread.sleep(300);
            ui(() -> System.out.println("      " + c.time.getFont()));
            check("a point instead of a colon works", get(() -> c.line() == 20));
            return;
        }
        boolean title = c != null && at == c.table && h.text().contains("ouble-click") || c != null && at == c.table && h.text().startsWith("Type");
        if (Boolean.getBoolean("trace")) System.out.println("   press " + at.getClass().getSimpleName() + " " + h.spot() + " busy " + a.busy() + " may " + get(() -> state(l)));
        boolean save = at == a.downloadBtn || a.queueBox != null && at == a.queueBox.go;
        if (quick && at == a.downloadBtn && get(l::title).equals("Save and split")) ui(() -> a.stems.addBox.setSelected(false)); // the stems have to get into the list all the same
        if (save) ui(l.clock::stop); // as if it were done before the tutorial looks again
        if (at == a.stems.addBox && !twice) { // what people do out of habit
            twice = true; click(at, null, 1); part(at, MouseEvent.MOUSE_PRESSED); Thread.sleep(300); part(at, MouseEvent.MOUSE_RELEASED); part(at, MouseEvent.MOUSE_CLICKED); Thread.sleep(300);
            check("a double-click leaves no step behind that isn't done", get(() -> a.stems.addBox.isSelected() || l.hint().at() == a.stems.addBox));
            return;
        }
        if (!(at instanceof JComboBox<?>)) click(at, h.spot(), title ? 2 : 1);
        if (save && quick) { Thread.sleep(300); check("done between two looks: " + get(l::title), wait(300, () -> !a.busy())); }
        if (save) { ui(l.clock::start); Thread.sleep(600); }
        ui(() -> {
            if (at instanceof JTextField f) { f.setText(c != null && at == c.time ? h.text().replaceAll(".*type <b>([\\d:.]+)</b>.*", "$1") : "Test pack"); if (at == a.link) f.setText("aphex twin"); if (c != null && at == c.time || at == a.link || at == a.packName) f.postActionEvent(); }
            else if (title && c.table.isEditing()) { ((JTextField) c.table.getEditorComponent()).setText(c.table.getSelectedRow() == 0 ? "Opening" : c.table.getSelectedRow() == 1 ? "Dusty break" : "Loose break"); c.table.getCellEditor().stopCellEditing(); }
            else if (at instanceof JComboBox<?> b) b.setSelectedItem(c != null ? 4 : at == a.stems.kind ? Stems.Kind.FOUR : h.text().contains("WAV") ? Exporter.Format.WAV : Exporter.Format.MP3_320);
        });
        Thread.sleep(120);
    }

    static Lesson start(Lesson.Part p) throws Exception { ui(() -> app.tour.start(p)); check("it starts with " + p.label, wait(300, () -> app.tour.lesson != null && app.tour.lesson.app.frame.isShowing() && app.tour.lesson.bubble.isShowing() && !app.tour.lesson.bubble.title.getText().equals("Tutorial"))); return app.tour.lesson; }

    static String mine() throws Exception { return get(() -> app.files.items.stream().map(i -> i.file + " " + i.checked + i.marks().size()).toList() + app.outDir.getText() + app.formatBox.getSelectedItem() + app.packBox.isSelected() + Stems.folders + Credit.list + Cutter.own + app.prefs.get("pack", "-") + app.prefs.get("stemKind", "-") + app.queue.open()); }

    static JButton find(Container c, String s) { for (Component x : c.getComponents()) { if (x instanceof JButton b && s.equals(b.getText())) return b; if (x instanceof Container k) { JButton b = find(k, s); if (b != null) return b; } } return null; }
    /** Presses a button of the question about ending it. */
    static void answer(String s) throws Exception {
        check("it asks first", wait(50, () -> question() != null));
        ui(() -> { LinksTest.shotNow(question().getRootPane(), dir + "/question.png"); find(question(), s).doClick(); }); Thread.sleep(300);
    }
    static JDialog question() { for (Window w : Window.getWindows()) if (w instanceof JDialog d && d.isShowing() && "Tutorial".equals(d.getTitle())) return d; return null; }

    public static void main(String[] a) throws Exception {
        dir = Files.createDirectories(Path.of(a[0]).toAbsolutePath());
        Path own = Files.createDirectories(dir.resolve("own")).resolve("my song.flac");
        Tools.run(List.of(Tools.need("ffmpeg").toString(), "-v", "error", "-y", "-f", "lavfi", "-i", "sine=440:d=5", own.toString()), l -> { }, () -> false);
        java.util.prefs.Preferences.userRoot().node(System.getProperty("mixcarver.settings")).clear();
        ui(() -> { Theme.start(); Theme.set(a[1].equals("dark")); app = new App(); app.prefs.put("outDir", dir.resolve("saved").toString()); app.prefs.put("linkDir", dir.resolve("saved").toString()); app.start(List.of(own.toString())); });
        ui(() -> { app.frame.setSize(a[2].equals("small") ? app.frame.getMinimumSize() : new Dimension(1440, 900)); app.frame.validate(); });
        wait(50, () -> app.item != null && app.item.detailed);
        check("offered at the first start", get(() -> app.tour.bar.isVisible())); ui(() -> LinksTest.shotNow(app.frame.getRootPane(), dir + "/offer.png"));
        SwingUtilities.invokeLater(() -> app.tour.choose()); wait(50, () -> app.tour.menu != null && app.tour.menu.isShowing());
        ui(() -> { LinksTest.shotNow(app.tour.menu.getRootPane(), dir + "/menu.png"); app.tour.menu.dispose(); });
        String before = mine();
        if (a[3].equals("END")) ends(before); else {
            Lesson l = start(Lesson.Part.valueOf(a[3]));
            check("the other window waits", get(() -> !app.frame.isShowing()));
            int same = 0, idle = 0; last = -1; // idle: for how many looks it could have gone on, so without the time it was working
            while (get(() -> !l.over()) && same < 900) {
                int now = l.now;
                if (now != last) { last = now; same = idle = 0; String t = get(l::title); System.out.println("      " + t); wait(80, () -> l.hint().at() != null); look(l, t); if (!get(() -> l.app.busy())) elsewhere(l); }
                else same++;
                if (same == 5 && get(() -> l.app.busy())) look(l, get(l::title) + " working");
                act(l);
                idle = get(() -> l.app.busy()) ? 0 : idle + 1;
                if (idle > (now == 0 ? 190 : 60)) { check("it goes on from " + get(l::title) + ": " + get(() -> l.hint().text()), false); ui(() -> System.out.println("      pool " + l.app.pool + "\n      files " + l.app.files.items.stream().map(i -> i.file + " read " + i.detailed + " " + i.error).toList() + "\n      log " + l.app.log.getText())); break; }
            }
            check("it gets to the end", get(l::over)); Thread.sleep(300); look(l, "end");
            check(locked + " presses elsewhere did nothing", locked > 20);
            result(l.out, Lesson.Part.valueOf(a[3]));
            click(l.bubble.away, null, 1); check("it closes without asking", wait(50, () -> app.tour.lesson == null && app.frame.isShowing()));
            left(l, before);
        }
        ui(app.frame::dispose); app.prefs.removeNode(); System.out.println(wrong == 0 ? "ALL FINE" : wrong + " WRONG"); System.exit(wrong);
    }

    static void result(Path out, Lesson.Part from) throws Exception {
        List<String> l; try (Stream<Path> s = Files.walk(out)) { l = s.filter(Files::isRegularFile).map(p -> out.relativize(p).toString().replace('\\', '/')).sorted().toList(); }
        System.out.println("      " + l);
        check("two loops and their sources in the pack", l.stream().filter(x -> x.matches(".*pack/(Dusty|Loose) break 86 BPM 4 bars\\.wav")).count() == 2 && l.stream().anyMatch(x -> x.endsWith("pack/Sources.txt")) && l.stream().filter(x -> x.contains("pack/")).count() == 3);
        check("the mix as three MP3s", l.stream().filter(x -> x.matches("Practice mix/.*\\.mp3")).count() == 3 && l.stream().anyMatch(x -> x.contains("Opening")));
        if (from == Lesson.Part.CUT) check("and as it was saved first", l.stream().filter(x -> x.matches("Practice mix/.*\\.flac")).count() == 3);
        check("two stems", l.stream().filter(x -> x.startsWith("Stems/") && x.endsWith(".flac")).count() == 2);
        for (String x : l) if (x.endsWith("bars.wav")) LoopTest.loop(x, out.resolve(x), 4);
        wrong += LoopTest.wrong;
    }

    static void left(Lesson l, String before) throws Exception {
        check("the list, settings and queue are as they were", mine().equals(before)); if (!mine().equals(before)) System.out.println(before + "\n" + mine());
        check("nothing is left behind", wait(50, () -> !Files.exists(l.queue) && !l.app.frame.isDisplayable()));
        check("the mouse works again", get(() -> app.splitBox.isSelected())); click(app.splitBox, null, 1); check("  indeed", get(() -> !app.splitBox.isSelected())); click(app.splitBox, null, 1);
    }

    /** Ends it in the middle of things. */
    static void ends(String before) throws Exception {
        for (Object[] x : new Object[][]{{Lesson.Part.CUT, 0}, {Lesson.Part.CUT, 6}, {Lesson.Part.SPLIT, -1}, {Lesson.Part.LOOPS, 5}, {Lesson.Part.QUEUE, 8}}) {
            Lesson l = start((Lesson.Part) x[0]);
            int first = l.now, k = (Integer) x[1];
            for (int i = 0; i < 400 && (k < 0 ? !get(() -> l.app.busy()) : l.now < first + k); i++) { last = l.now; act(l); }
            String t = get(l::title); System.out.println("      ending at " + t + (k < 0 ? ", while it works" : ""));
            if (k == 6 || k == 5) ui(() -> { for (int id : new int[]{KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED}) Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent(new KeyEvent(l.app.cutter.table, id, System.currentTimeMillis(), 0, KeyEvent.VK_ESCAPE, KeyEvent.CHAR_UNDEFINED)); });
            else click(l.bubble.away, null, 1);
            answer("Go on"); check("it goes on", get(() -> app.tour.lesson == l && l.title().equals(t) || k < 0));
            Window w = get(() -> l.app.cutter != null ? l.app.cutter : l.app.frame);
            SwingUtilities.invokeLater(() -> w.dispatchEvent(new WindowEvent(w, WindowEvent.WINDOW_CLOSING))); answer("End tutorial");
            check("back in the own window", wait(50, () -> app.tour.lesson == null && app.frame.isShowing() && l.app.cutter == null));
            left(l, before);
        }
    }
}
