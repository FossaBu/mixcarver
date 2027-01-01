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
 * Drives the real window: loads a link, ticks stems in different ways, saves, and takes pictures.
 * Usage: LinkWindowTest <empty output folder> <link to a playlist of short songs>. Downloads for real. Run with -Dmixcarver.settings=mixcarver-test
 */
public final class LinkWindowTest {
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

    static void say(String s) { System.out.printf("%.0fs %s%n", (System.nanoTime() - start) / 1e9, s); }
    static final long start = System.nanoTime();

    public static void main(String[] a) throws Exception {
        out = Files.createDirectories(Paths.get(a[0]));
        if (System.getProperty("mixcarver.settings") == null) throw new IllegalStateException("use test settings");
        Theme.prefs().putBoolean("dark", Boolean.getBoolean("dark")); // -Ddark=true runs all of this in the dark look
        Theme.start();
        ui(() -> { app = new App(); app.start(List.of(a[1])); app.outDir.setText(out.resolve("saved").toString()); });
        until("loading", 60, () -> app.itemModel.rows.size() >= 3 && !app.current.loading);
        List<Item> r = app.itemModel.rows;
        say("loaded " + r.size() + " from " + app.current.title);
        ui(() -> app.itemModel.tick(i -> i.index <= 2));
        click(app.items, 0, 2, 0);
        until("tags", 60, () -> r.get(0).detailed && app.fTitle.isEnabled());
        check("one song", app.songModel.getRowCount(), 1); check("no longer loading", app.detailBar.isVisible() + app.detailNote.getText(), "false");
        click(app.items, 2, 2, 0);
        ui(() -> { if (!r.get(2).detailed) check("loading", app.detailBar.isVisible() + " " + app.detailNote.getText() + " " + app.fTitle.getText() + " " + app.listenBtn.isEnabled(), "true Loading details… Loading… false"); else say("loaded too soon to see it"); });
        shot(app.frame, "loading"); until("third", 60, () -> r.get(2).detailed && app.fTitle.isEnabled());
        click(app.items, 0, 2, 0);
        check("songs", app.downloadBtn.getText(), "Download 2 files");
        until("thumbnails", 30, () -> r.get(0).thumb != null && r.get(2).thumb != null);

        // a tracklist turns the first one into a compilation
        click(app.songs, 0, 7, 0); check("stems on the song", r.get(0).stems.on, true);
        ui(() -> check("paste", app.useText(r.get(0), "FILE \"x.mp3\" MP3\nTRACK 01 AUDIO\nTITLE \"One More Time\"\nPERFORMER \"Daft Punk\"\nINDEX 01 00:00:00\nTRACK 02 AUDIO\nTITLE \"Glory Box\"\nPERFORMER \"Portishead\"\nINDEX 01 00:20:00\nTRACK 03 AUDIO\nTITLE \"Teardrop\"\nPERFORMER \"Massive Attack\"\nINDEX 01 00:40:00\n", "Loaded"), true));
        check("stems moved to the tracks", app.downloadBtn.getText(), "Download 4 files, split 3 songs");
        click(app.songs, 0, 7, 0); check("one or all off", app.downloadBtn.getText(), rows(app.songs).equals("[0]") ? "Download 4 files, split 2 songs" : "Download 4 files");
        ui(() -> { for (Mark m : r.get(0).marks()) m.stems.on = false; app.stemsChanged(); app.fullBox.doClick(); });
        check("and the uncut mix", app.downloadBtn.getText(), "Download 5 files");
        ui(() -> app.fullBox.doClick());

        // selecting: dragging does nothing, Shift and Ctrl do
        click(app.songs, 0, 6, 0);
        drag(app.songs, 0, 2, 6); check("drag", rows(app.songs), "[0]");
        click(app.songs, 2, 6, java.awt.event.InputEvent.SHIFT_DOWN_MASK); check("shift", rows(app.songs), "[0, 1, 2]");
        click(app.songs, 1, 6, java.awt.event.InputEvent.CTRL_DOWN_MASK); check("ctrl", rows(app.songs), "[0, 2]");
        drag(app.items, 0, 2, 2); check("drag songs", rows(app.items), "[0]");
        click(app.songs, 0, 0, 0); check("untick both selected", app.downloadBtn.getText(), "Download 2 files"); click(app.songs, 0, 0, 0); check("tick", app.downloadBtn.getText(), "Download 4 files");

        click(app.songs, 1, 7, 0);
        check("stems on", r.get(0).marks().get(1).stems.on, true); check("selected too", rows(app.songs), "[1]");
        ui(() -> { pickIn(0, Stems.Kind.SIX); pickIn(1, Stems.Quality.NORMAL); pickIn(2, Stems.Format.WAV); for (String s : List.of("Vocals", "Bass", "Other", "Piano")) part(s).doClick(); });
        slowWarning(); ui(() -> pickIn(1, Stems.Quality.NORMAL));
        check("track options", app.songModel.getValueAt(1, 7), new Grid.Chip(true, "Drums, Guitar · WAV 24-bit"));
        check("others untouched", app.songModel.getValueAt(0, 7), new Grid.Chip(false, "+ Stems"));

        // YouTube pictures, then Deezer for every song
        check("square to start with", app.mode() + " " + app.squareBox.isSelected(), Cover.Mode.OWN + " true");
        Thread.sleep(500); shot(app.frame, "window");
        ui(() -> check("everything", app.everySong().size(), r.size() + 2));
        SwingUtilities.invokeLater(() -> app.artBtn.doClick());
        until("find art box", 5, () -> dialog() != null); Thread.sleep(200); shot(dialog(), "findart");
        ui(() -> button(dialog(), "Find art").doClick());
        until("all art", 90, () -> app.artBtn.isEnabled() && app.itemStatus.getText().startsWith("Found art"));
        say(app.itemStatus.getText());
        check("three pictures", r.get(0).marks().stream().map(m -> m.cover.image(r.get(0), m, app.mode(), true)).filter(b -> b != null).distinct().count(), 3);
        Thread.sleep(800); shot(app.frame, "deezer");
        ui(() -> app.artBox.setSelectedItem(Cover.Mode.OWN));
        click(app.items, 1, 1, 0);
        until("preview", 5, () -> dialog() != null); until("large picture", 20, () -> r.get(1).art != null); Thread.sleep(500); shot(dialog(), "preview");
        ui(() -> { app.pictures.large.setVisible(false); app.artBox.setSelectedItem(Cover.Mode.RELEASE); });
        click(app.items, 1, 2, 0);
        until("tags of the second", 60, () -> r.get(1).detailed);

        click(app.items, 0, 2, 0);
        check("button", app.downloadBtn.getText(), "Download 4 files, split 1 song");
        SwingUtilities.invokeLater(() -> app.downloadBtn.doClick());
        finish("Saved 4 files and split 1 song into stems.");
        Thread.sleep(200); shot(dialog(), "finished"); close(); say("saved");
        System.out.println(tree(out));

        SwingUtilities.invokeLater(() -> app.downloadBtn.doClick());
        finish("Nothing new to do: everything was already saved."); close();
        ui(() -> r.get(0).marks().get(1).stems.recipe = new Stems.Recipe(Stems.Kind.SIX, List.of("Drums"), Stems.Quality.HIGH, Stems.Format.WAV));
        SwingUtilities.invokeLater(() -> app.downloadBtn.doClick());
        until("question", 30, () -> dialog() != null);
        ui(() -> button(dialog(), "Keep both").doClick());
        finish("Split 1 song into stems."); close(); say("kept both");
        check("keep both", tree(out.resolve("saved")).contains("High quality/02 - Portishead - Glory Box (Drums).wav"), true);
        ui(() -> { app.artBox.setSelectedItem(Cover.Mode.OWN); app.squareBox.setSelected(false); }); // a changed cover saves again
        SwingUtilities.invokeLater(() -> app.downloadBtn.doClick());
        finish("Saved 4 files."); close();

        click(app.items, 0, 2, 0); click(app.items, 2, 2, java.awt.event.InputEvent.SHIFT_DOWN_MASK);
        check("songs of three", app.songModel.getRowCount(), 5);
        ui(() -> app.allSongsBtn.doClick());
        check("select all songs", app.items.getSelectedRowCount() + " " + app.allSongsBtn.isVisible() + " " + app.songModel.getRowCount(), "10 true 12");
        ui(() -> app.frame.setSize(App.MIN_W, App.MIN_H)); Thread.sleep(700); shot(app.frame, "small");
        
        // files join the same list, with options of their own, and the link is still there afterwards
        ui(() -> app.frame.setSize(1440, 900));
        Path one = Files.walk(out.resolve("saved")).filter(f -> f.toString().endsWith("(Drums).wav")).findFirst().orElseThrow(), saved = Files.walk(out.resolve("saved")).filter(f -> f.toString().endsWith(".mp3")).findFirst().orElseThrow();
        ui(() -> app.add(List.of(one, saved)));
        until("files", 30, () -> app.current == app.files && app.files.items.size() == 2 && app.files.items.stream().allMatch(i -> i.detailed));
        check("file options", app.formatBox.getSelectedItem() + "|" + app.formatBox.getItemCount() + "|" + app.squareBox.isSelected() + "|" + app.outDir.getText().endsWith("saved"), Exporter.Format.SAME + "|4|false|false");
        check("file button", app.downloadBtn.getText(), "Save 2 files"); check("remove shown", app.removeBtn.isVisible(), true);
        Thread.sleep(500); shot(app.frame, "files");
        ui(() -> app.sourceList.setSelectedIndex(1));
        check("back to the link", app.itemModel.rows == r && app.outDir.getText().endsWith("saved") && app.formatBox.getSelectedItem() == Exporter.Format.MP3_320 && app.formatBox.getItemCount() == 3, true);
        check("link button", app.downloadBtn.getText().startsWith("Download "), true); check("remove hidden", app.removeBtn.isVisible(), false);
        ui(() -> app.saveRecent()); check("only links are remembered", app.prefs.get("recent0", "").startsWith("https://") && app.prefs.get("recent1", null) == null, true);
        ui(() -> { app.sourceList.setSelectedIndex(0); app.items.selectAll(); app.remove(app.chosen); });
        check("all files removed", app.sources.size() + " " + app.sources.contains(app.files), "1 false"); check("originals stay", Files.exists(one), true);
        Thread.sleep(300); shot(app.frame, "welcome");
        app.prefs.removeNode();
        System.out.println(bad == 0 ? "Window test passed." : bad + " FAILED");
        System.exit(0);
    }
    static JRadioButton radio(Container c, String start) { for (Component x : c.getComponents()) { if (x instanceof JRadioButton b && b.getText().startsWith(start)) return b; if (x instanceof Container k) { var b = radio(k, start); if (b != null) return b; } } return null; }
}
