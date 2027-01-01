package mixcarver;

import mixcarver.Model.*;
import java.awt.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.swing.*;

/** Every button explains itself, tips come and go, and saved tracks can join the list. Arguments: an empty folder, dark or light. */
public final class TipsTest {
    static App app; static Path dir;
    static void check(String what, boolean ok) { TourTest.check(what, ok); }
    static void ui(Runnable r) throws Exception { LinksTest.ui(r); }

    static void mute(Container in, List<String> out) {
        for (Component c : in.getComponents()) {
            if ((c instanceof AbstractButton || c instanceof JComboBox<?> || c instanceof JSpinner) && ((JComponent) c).getToolTipText() == null && c.getParent().getClass().getName().startsWith("javax.swing.JPanel") | c.getParent() instanceof JPanel)
                out.add(c instanceof AbstractButton b ? b.getText() : c.getClass().getSimpleName() + " " + (c instanceof JComboBox<?> k ? k.getSelectedItem() : ""));
            if (c instanceof Container k && !(c instanceof JComboBox<?>) && !(c instanceof JSpinner)) mute(k, out);
        }
    }
    static void explained(String where, Container in) throws Exception { List<String> l = new ArrayList<>(); ui(() -> mute(in, l)); check(where + ": every button explains itself " + l, l.isEmpty()); }

    static JDialog box() { for (Window w : Window.getWindows()) if (w instanceof JDialog d && d.isShowing() && "Finished".equals(d.getTitle())) return d; return null; }
    static <T> T find(Container c, Class<T> k, String s) { for (Component x : c.getComponents()) { if (k.isInstance(x) && x instanceof AbstractButton b && b.getText() != null && b.getText().startsWith(s)) return k.cast(x); if (x instanceof Container y) { T t = find(y, k, s); if (t != null) return t; } } return null; }
    /** Saves, and answers the question afterwards. */
    static void save(Runnable go, String picture, String press, boolean always) throws Exception {
        SwingUtilities.invokeLater(go);
        check("it says when it is finished", TourTest.wait(200, () -> box() != null)); Thread.sleep(200);
        ui(() -> { JDialog d = box(); LinksTest.shotNow(d.getRootPane(), dir + "/" + picture + ".png"); if (always) find(d, JCheckBox.class, "Always").setSelected(true); JButton b = find(d, JButton.class, press); check("there is a button " + press, b != null); if (b != null) b.doClick(); else d.dispose(); });
        Thread.sleep(700);
    }
    static List<String> files() throws Exception { return TourTest.get(() -> app.files.items.stream().map(i -> i.file.getFileName() + (i.checked ? " ticked" : "")).toList()); }

    public static void main(String[] a) throws Exception {
        dir = Files.createDirectories(Path.of(a[0]).toAbsolutePath());
        java.util.prefs.Preferences.userRoot().node(System.getProperty("mixcarver.settings")).clear();
        Path song = dir.resolve("mix.flac");
        Tools.run(List.of(Tools.need("ffmpeg").toString(), "-v", "error", "-y", "-f", "lavfi", "-i", "sine=440:d=12", "-ac", "2", song.toString()), l -> { }, () -> false);
        ui(() -> { Theme.start(); Theme.set(a[1].equals("dark")); app = new App(); app.prefs.put("outDir", dir.resolve("saved").toString()); app.start(List.of(song.toString())); app.frame.setSize(app.frame.getMinimumSize()); app.frame.validate(); });
        TourTest.wait(50, () -> app.item != null && app.item.detailed);

        explained("main window", app.frame.getContentPane());
        SwingUtilities.invokeLater(() -> app.listenBtn.doClick()); TourTest.wait(50, () -> app.cutter != null && app.cutter.isShowing());
        explained("Listen and cut", app.cutter.getContentPane());
        ui(() -> app.cutter.quit());
        ui(() -> app.queueBtn.doClick()); TourTest.wait(50, () -> app.queueBox != null && app.queueBox.isShowing());
        explained("queue", app.queueBox.getContentPane()); ui(() -> app.queueBox.dispose());

        // tips
        ui(() -> {
            app.tour.tips = new Tips(app);
            for (int i = 0; i < Tips.ALL.size(); i++) {
                app.tour.tips.show(); if (i == 0) LinksTest.shotNow(app.frame.getRootPane(), dir + "/tip.png");
                JLabel l = text(app.tour.bar, Tips.ALL.get(i)); check("tip " + (i + 1) + " fits", l != null && l.getWidth() >= l.getPreferredSize().width);
                app.tour.hide();
            }
            app.tour.tips.show(); check("then they end", !app.tour.bar.isVisible() && !app.tour.tips.on());
            app.tour.tips.set(true); app.tour.tips.show(); check("they can start again", app.tour.bar.isVisible());
            find(app.tour.bar, JButton.class, "Stop").doClick(); app.tour.tips.show(); check("and be stopped", !app.tour.bar.isVisible() && !app.prefs.getBoolean("tips", true) && !app.tour.tips.clock.isRunning());
            JToolTip tip = app.packBox.createToolTip(); tip.setTipText(Tips.PACK); tip.setSize(tip.getPreferredSize()); tip.doLayout(); LinksTest.shotNow(tip, dir + "/pack.png");
        });

        // saved tracks join the list
        Runnable cut = () -> { app.setMarks(app.item, List.of(new Mark(0, "A", "First"), new Mark(6, "B", "Second")), "By hand"); app.item.checked = true; app.itemModel.refresh(); app.choose(); };
        ui(cut);
        save(() -> app.download(), "ask", "Close", false); check("not without asking " + files(), files().equals(List.of("mix.flac ticked")));
        ui(() -> app.skipBox.setSelected(false));
        save(() -> app.download(), "ask2", "Add to list", false); check("added, not ticked " + files(), files().equals(List.of("mix.flac ticked", "01 - A - First.flac", "02 - B - Second.flac")) && !app.listBox.isSelected());
        ui(() -> { app.remove(List.copyOf(app.files.items.subList(1, 3))); app.items.setRowSelectionInterval(0, 0); app.item.checked = true; app.itemModel.refresh(); });
        save(() -> app.download(), "ask3", "Close", true); check("always, from now on " + files(), files().size() == 3 && app.listBox.isSelected() && app.prefs.getBoolean("listSaved", false));
        ui(() -> { app.remove(List.copyOf(app.files.items.subList(1, 3))); app.items.setRowSelectionInterval(0, 0); app.item.checked = true; app.itemModel.refresh(); app.addToQueue(); app.runQueue(); });
        save(() -> { }, "told", "Close", false); check("the queue does it too " + files(), files().size() == 3);
        ui(app.frame::dispose); app.prefs.removeNode(); System.out.println(TourTest.wrong == 0 ? "ALL FINE" : TourTest.wrong + " WRONG"); System.exit(TourTest.wrong);
    }
    static JLabel text(Container c, String s) { for (Component x : c.getComponents()) { if (x instanceof JLabel l && s.equals(l.getText())) return l; if (x instanceof Container k) { JLabel l = text(k, s); if (l != null) return l; } } return null; }
}
