package mixcarver;

import mixcarver.Model.*;
import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Drives the real window: loads files, ticks stems in different ways, saves, and takes pictures.
 * Usage: WindowTest <folder with mix.mp3, one.mp3 and two.mp3> <empty output folder>. Run with -Dmixcarver.settings=mixcarver-test
 */
public final class WindowTest {
    static App app;
    static Path out;
    static int bad;
    static void ui(Runnable r) throws Exception { SwingUtilities.invokeAndWait(r); }
    static void check(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { bad++; System.out.println("FAIL " + what + ": " + got + " not " + want); } }
    static void until(String what, int seconds, BooleanSupplier ok) throws Exception {
        for (int i = 0; i < seconds * 10; i++) { boolean[] r = {false}; ui(() -> r[0] = ok.getAsBoolean()); if (r[0]) return; Thread.sleep(100); }
        System.out.println("FAIL timed out: " + what + "\n" + app.log.getText()); System.exit(1);
    }
    static void shot(Component c, String name) throws Exception {
        ui(() -> { try {
            BufferedImage b = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB);
            c.paint(b.getGraphics()); ImageIO.write(b, "png", out.resolve(name + ".png").toFile());
        } catch (Exception e) { throw new RuntimeException(e); } });
    }
    /** Presses a button in the box that is open. */
    static JButton button(Container c, String text) {
        for (Component x : c.getComponents()) {
            if (x instanceof JButton b && text.equals(b.getText())) return b;
            if (x instanceof Container k) { JButton b = button(k, text); if (b != null) return b; }
        }
        return null;
    }
    static JDialog dialog() { for (Window w : Window.getWindows()) if (w instanceof JDialog d && d.isShowing()) return d; return null; }

    static String tree(Path p) throws Exception { try (var s = Files.walk(p)) { return String.join("\n", s.filter(Files::isRegularFile).map(f -> p.relativize(f).toString().replace('\\', '/')).filter(f -> !f.endsWith(".png")).sorted().toList()); } }

    /** A real mouse click in the middle of a cell. */
    static void click(JTable t, int r, int c, int mods) throws Exception {
        ui(() -> {
            Rectangle b = t.getCellRect(r, c, true);
            int x = b.x + Math.min(b.width / 2, 30), y = b.y + b.height / 2;
            long now = System.currentTimeMillis();
            for (int id : new int[]{java.awt.event.MouseEvent.MOUSE_PRESSED, java.awt.event.MouseEvent.MOUSE_RELEASED, java.awt.event.MouseEvent.MOUSE_CLICKED})
                t.dispatchEvent(new java.awt.event.MouseEvent(t, id, now, mods | (id == 501 ? java.awt.event.InputEvent.BUTTON1_DOWN_MASK : 0), x, y, 1, false, java.awt.event.MouseEvent.BUTTON1));
        });
    }
    static void drag(JTable t, int from, int to, int c) throws Exception {
        ui(() -> {
            Rectangle a = t.getCellRect(from, c, true), b = t.getCellRect(to, c, true);
            int down = java.awt.event.InputEvent.BUTTON1_DOWN_MASK;
            t.dispatchEvent(new java.awt.event.MouseEvent(t, 501, 1, down, a.x + 5, a.y + 20, 1, false, 1));
            for (int y = a.y + 20; y <= b.y + 20; y += 8) t.dispatchEvent(new java.awt.event.MouseEvent(t, 506, 1, down, a.x + 9, y, 1, false, 1));
            t.dispatchEvent(new java.awt.event.MouseEvent(t, 502, 1, 0, a.x + 9, b.y + 20, 1, false, 1));
        });
    }
    static String rows(JTable t) { return java.util.Arrays.toString(t.getSelectedRows()); }
    static JCheckBox part(String s) { for (Component x : ((Container) app.stems.getComponent(2)).getComponents()) if (x instanceof JPanel p) for (Component c : p.getComponents()) if (c instanceof JCheckBox b && b.getText().equals(s)) return b; return null; }
    static <T> void pickIn(int i, T v) { int n = 0; for (Component c : ((Container) app.stems.getComponent(1)).getComponents()) if (c instanceof JComboBox<?> b && n++ == i) b.setSelectedItem(v); }

    /** Waits for the finish box, checks its text and closes it. */
    static String finish(String want) throws Exception {
        until("finish box: " + want, 100, () -> !app.busy && dialog() != null);
        String[] m = {""};
        ui(() -> { Object o = ((JOptionPane) javax.swing.SwingUtilities.getAncestorOfClass(JOptionPane.class, button(dialog(), "Close"))).getMessage(); m[0] = String.valueOf(o instanceof Object[] l ? l[0] : o); });
        check("finish box", m[0], want);
        if (button(dialog(), "Open folder") == null) check("open folder", "missing", "there");
        return m[0];
    }
    /** Picks Maximum from the open list, as on a computer without a card, and changes its mind in the warning. What counts is what the song will really be split with. */
    static void slowWarning() throws Exception {
        boolean was = Stems.processorOnly;
        Stems.processorOnly = true;
        JComboBox<?>[] q = {null};
        ui(() -> { q[0] = box(app.stems, Stems.Quality.MAX); q[0].showPopup(); });
        SwingUtilities.invokeLater(() -> { q[0].setSelectedItem(Stems.Quality.MAX); q[0].hidePopup(); });
        until("slow warning", 5, () -> dialog() != null);
        ui(() -> { check("list closed behind the warning", q[0].isPopupVisible(), false); button(dialog(), "Use normal quality").doClick(); });
        until("warning gone", 5, () -> dialog() == null); Thread.sleep(200);
        ui(() -> { check("quality shown", q[0].getSelectedItem(), Stems.Quality.NORMAL); int s = app.songs.getSelectedRow(); check("quality used", String.valueOf(app.songModel.getValueAt(s, 7)).contains("Max"), false); });
        Stems.processorOnly = was;
    }
    static JComboBox<?> box(Container c, Object has) {
        for (Component x : c.getComponents()) {
            if (x instanceof JComboBox<?> b) { for (int i = 0; i < b.getItemCount(); i++) if (b.getItemAt(i) == has) return b; }
            else if (x instanceof Container k) { JComboBox<?> b = box(k, has); if (b != null) return b; }
        }
        return null;
    }
    static void close() throws Exception { ui(() -> button(dialog(), "Close").doClick()); until("closing", 5, () -> dialog() == null); }

    public static void main(String[] a) throws Exception {
        Path in = Paths.get(a[0]); out = Files.createDirectories(Paths.get(a[1]));
        if (System.getProperty("mixcarver.settings") == null) throw new IllegalStateException("use test settings");
        Theme.prefs().putBoolean("dark", Boolean.getBoolean("dark")); // -Ddark=true runs all of this in the dark look
        Theme.start();
        ui(() -> { app = new App(); app.start(java.util.stream.Stream.of(in.resolve("mix.mp3"), in.resolve("one.mp3"), in.resolve("two.mp3")).map(Path::toString).toList()); });
        until("reading", 30, () -> app.current == app.files && app.outDir.getText().length() > 0 && app.itemModel.rows.size() == 3 && app.itemModel.rows.stream().allMatch(i -> i.detailed));
        ui(() -> app.outDir.setText(out.resolve("saved").toString())); // only now: files have a folder of their own, shown once they are there
        List<Item> r = app.itemModel.rows;
        click(app.items, 0, 2, 0);
        ui(() -> check("paste", app.useText(r.get(0), "0:00 Daft Punk - One More Time\n0:20 Portishead - Glory Box\n0:40 Massive Attack - Teardrop", "Pasted"), true));
        check("one file per track", app.downloadBtn.getText(), "Save 5 files");
        ui(() -> app.fullBox.doClick()); check("and the uncut mix", app.downloadBtn.getText(), "Save 6 files"); ui(() -> app.fullBox.doClick());

        // selecting: dragging does nothing, Shift and Ctrl do
        drag(app.songs, 0, 2, 6); check("drag", rows(app.songs), "[0]");
        click(app.songs, 2, 6, java.awt.event.InputEvent.SHIFT_DOWN_MASK); check("shift", rows(app.songs), "[0, 1, 2]");
        click(app.songs, 1, 6, java.awt.event.InputEvent.CTRL_DOWN_MASK); check("ctrl", rows(app.songs), "[0, 2]");
        drag(app.items, 0, 2, 2); check("drag files", rows(app.items), "[0]");

        ui(() -> { Rectangle b = app.songs.getCellRect(0, 0, true); app.songs.dispatchEvent(new java.awt.event.MouseEvent(app.songs, 501, 1, java.awt.event.InputEvent.BUTTON3_DOWN_MASK, b.x + 9, b.y + 9, 1, true, 3)); MenuSelectionManager.defaultManager().clearSelectedPath(); });
        check("right click leaves the tick", r.get(0).marks().get(0).on, true);
        click(app.songs, 0, 0, 0); check("untick both selected", app.downloadBtn.getText(), "Save 3 files"); click(app.songs, 0, 0, 0); check("tick", app.downloadBtn.getText(), "Save 5 files");

        // a click on the stems button switches it on and off
        click(app.songs, 1, 7, 0);
        check("stems on", r.get(0).marks().get(1).stems.on, true); check("selected too", rows(app.songs), "[1]");
        click(app.songs, 1, 7, 0); check("stems off", r.get(0).marks().get(1).stems.on, false);
        click(app.songs, 1, 7, 0);
        ui(() -> { pickIn(0, Stems.Kind.SIX); pickIn(1, Stems.Quality.HIGH); pickIn(2, Stems.Format.WAV); for (String s : List.of("Vocals", "Bass", "Other", "Piano")) part(s).doClick(); });
        slowWarning(); ui(() -> pickIn(1, Stems.Quality.HIGH));
        check("track options", app.songModel.getValueAt(1, 7), new Grid.Chip(true, "Drums, Guitar · High · WAV 24-bit"));
        check("others untouched", app.songModel.getValueAt(0, 7), new Grid.Chip(false, "+ Stems"));

        // art for everything at once: first what is missing, then the files with a cover too
        ui(() -> check("songs to look up", app.everySong().size(), 5));
        SwingUtilities.invokeLater(() -> app.artBtn.doClick());
        until("find art box", 5, () -> dialog() != null); Thread.sleep(200); shot(dialog(), "findart");
        ui(() -> button(dialog(), "Find art").doClick());
        until("all art", 40, () -> app.itemStatus.getText().equals("Found art for 4 of 4 songs"));
        check("files kept their cover", r.get(1).cover.image(r.get(1), null, app.mode(), true) == r.get(1).art, true);
        ui(() -> { r.get(1).artist = "Portishead"; r.get(1).title = "Roads"; app.findArt(app.everySong(), Cover.Mode.RELEASE, true); });
        until("replacing", 40, () -> app.artBtn.isEnabled());
        check("cover replaced", r.get(1).cover.image(r.get(1), null, app.mode(), true) != r.get(1).art, true);
        System.out.println(app.itemStatus.getText());
        ui(() -> { for (Item i : r) i.cover.pick = Cover.Pick.AUTO; r.get(1).artist = "X"; r.get(1).title = "One"; });
        until("Deezer", 40, () -> r.get(0).marks().stream().noneMatch(m -> m.cover.missing(r.get(0), m, Cover.Mode.RELEASE)));
        check("three pictures", r.get(0).marks().stream().map(m -> m.cover.image(r.get(0), m, Cover.Mode.RELEASE, true)).filter(b -> b != null).distinct().count(), 3);
        Thread.sleep(800); shot(app.frame, "window");
        click(app.songs, 2, 1, 0);
        until("preview", 5, () -> dialog() != null); Thread.sleep(400); shot(dialog(), "preview");
        ui(() -> app.pictures.large.setVisible(false));

        // both single files at once: all their songs on the right, the bar changes both
        click(app.items, 1, 2, 0); click(app.items, 2, 2, java.awt.event.InputEvent.SHIFT_DOWN_MASK);
        check("songs of two files", app.songModel.getRowCount(), 2);
        ui(() -> app.allBtn.doClick());
        click(app.songs, 0, 7, 0);
        check("both on", r.get(1).stems.on && r.get(2).stems.on, true);
        ui(() -> { pickIn(0, Stems.Kind.FOUR); pickIn(1, Stems.Quality.NORMAL); pickIn(2, Stems.Format.FLAC); });
        check("both changed", r.get(1).stems.recipe.brief() + r.get(2).stems.recipe.brief(), "4 stems · FLAC4 stems · FLAC");
        check("mix kept its own", r.get(0).marks().get(1).stems.recipe.brief(), "Drums, Guitar · High · WAV 24-bit");
        click(app.items, 2, 0, 0); // only stems for the last one
        check("ticks", r.get(1).checked + " " + r.get(2).checked, app.items.getSelectedRowCount() > 1 ? "false false" : "true false");
        ui(() -> { r.get(1).checked = true; r.get(2).checked = false; app.stemsChanged(); });
        check("button", app.downloadBtn.getText(), "Save 4 files, split 3 songs");
        shot(app.frame, "two");
        SwingUtilities.invokeLater(() -> app.downloadBtn.doClick());
        finish("Saved 4 files and split 3 songs into stems.");
        Thread.sleep(200); shot(dialog(), "finished"); close();
        System.out.println(tree(out) + "\n--- next to the originals\n" + tree(in));
        try (var st = Files.walk(out.resolve("saved"))) {
            var sizes = new java.util.TreeSet<Integer>();
            for (Path p : st.filter(x -> x.toString().matches(".*0[123] - [DPM].*mp3")).toList()) { Item t = new Item(p); Media.read(t, () -> false); sizes.add(t.art == null ? 0 : t.art.length); }
            check("a different cover in every track", sizes.size() + " " + sizes.contains(0), "3 false");
        }

        SwingUtilities.invokeLater(() -> app.downloadBtn.doClick());
        finish("Nothing new to do: everything was already saved."); close();
        ui(() -> r.get(1).stems.recipe = new Stems.Recipe(Stems.Kind.FOUR, List.of("Vocals"), Stems.Quality.HIGH, Stems.Format.FLAC));
        SwingUtilities.invokeLater(() -> app.downloadBtn.doClick());
        until("question", 30, () -> dialog() != null);
        ui(() -> button(dialog(), "Keep both").doClick());
        finish("Split 1 song into stems."); close();
        check("keep both", tree(out.resolve("saved/Stems")).contains("High quality/02 - X - One (Vocals).flac"), true);

        // hardware window
        SwingUtilities.invokeLater(() -> ((JButton) ((Container) app.stems.getComponent(0)).getComponent(2)).doClick());
        until("hardware", 10, () -> dialog() != null);
        ui(() -> button(dialog(), "Check hardware again").doClick());
        until("rescan", 60, () -> button(dialog(), "Check hardware again") != null);
        Thread.sleep(300); shot(dialog(), "hardware");
        SwingUtilities.invokeLater(() -> radio(dialog(), "Always the processor").doClick());
        until("processor", 5, () -> Stems.processorOnly); Thread.sleep(200); shot(app.frame, "processor");
        ui(() -> { radio(dialog(), "Automatic").doClick(); button(dialog(), "Close").doClick(); });
        ui(() -> app.allSongsBtn.doClick());
        check("select all files", app.items.getSelectedRowCount() + " " + app.allSongsBtn.isVisible() + " " + app.detailHead.getText(), app.itemModel.rows.size() + " true " + app.itemModel.rows.size() + " songs selected");
        ui(() -> app.frame.setSize(App.MIN_W, App.MIN_H)); click(app.items, 0, 2, 0); Thread.sleep(500); shot(app.frame, "small");
        System.out.println(bad == 0 ? "Window test passed." : bad + " FAILED");
        System.exit(0);
    }
    static JRadioButton radio(Container c, String start) { for (Component x : c.getComponents()) { if (x instanceof JRadioButton b && b.getText().startsWith(start)) return b; if (x instanceof Container k) { var b = radio(k, start); if (b != null) return b; } } return null; }
}
