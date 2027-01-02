package mixcarver;

import mixcarver.Model.*;
import java.nio.file.*;
import java.util.*;

/** The note under the track options for times that may be wrong. Arguments: a sound file, a folder for pictures, dark or light. */
public final class DoubtTest {
    static int wrong;
    static void check(String what, boolean ok) { System.out.println((ok ? "ok    " : "WRONG ") + what); if (!ok) wrong++; }
    static List<Mark> marks() { List<Mark> l = new ArrayList<>(); for (int k = 0; k < 5; k++) l.add(new Mark(k * 200, "Aphex Twin", "Track " + (k + 1))); return l; }

    static javax.swing.JButton button(java.awt.Container c, String s) { for (java.awt.Component x : c.getComponents()) { if (x instanceof javax.swing.JButton b && s.equals(b.getText())) return b; if (x instanceof java.awt.Container k) { javax.swing.JButton b = button(k, s); if (b != null) return b; } } return null; }

    public static void main(String[] a) throws Exception {
        LinksTest.ui(() -> { Theme.start(); Theme.set(a[2].equals("dark")); LinksTest.app = new App(); LinksTest.app.start(List.of()); }); App app = LinksTest.app;
        LinksTest.ui(() -> app.add(List.of(Path.of(a[0])))); LinksTest.until(() -> app.files.items.size() == 1 && app.files.items.get(0).detailed); Item it = app.files.items.get(0);
        LinksTest.ui(() -> { it.duration = 2984; it.lists.clear(); it.lists.put(Tracklist.MIXCLOUD, marks()); it.lists.put("Description", marks()); it.use = Tracklist.MIXCLOUD; it.cutChoice = null; app.items.setRowSelectionInterval(0, 0); app.choose(); });
        for (int small = 0; small < 2; small++) {
            int s = small; LinksTest.ui(() -> { app.frame.setSize(s == 1 ? app.frame.getMinimumSize() : new java.awt.Dimension(1200, 800)); app.frame.validate(); }); Thread.sleep(300);
            LinksTest.shot(app.frame.getContentPane(), a[1] + "/" + a[2] + (small == 1 ? "-small" : "") + ".png");
            check("the whole reason fits, " + (small == 1 ? "small" : "normal") + " window: " + app.cutNote.getPreferredSize().width + " of " + app.cutNote.getWidth(), app.cutNote.isShowing() && app.cutNote.getPreferredSize().width <= app.cutNote.getWidth());
        }
        check("cut at once, with a row for each track", app.cutBox.isSelected() && app.cutBox.isEnabled() && app.songModel.rows.size() == 5);
        LinksTest.ui(() -> app.cutBox.doClick()); Thread.sleep(200);
        check("unticked: one file, and no note", !app.cutBox.isSelected() && !app.cutNote.isVisible() && app.songModel.rows.size() == 1 && app.songHint.getText().contains("saves as one file"));
        LinksTest.ui(() -> app.cutBox.doClick()); Thread.sleep(200);
        check("ticked: the note again", app.cutNote.isVisible());
        LinksTest.ui(() -> { it.tracklist = new ArrayList<>(List.of("A - Lost", "B - Lost too")); app.choose(); }); check("songs without a time are mentioned: " + app.songHint.getText(), app.songHint.getText().startsWith("2 songs have no time"));
        LinksTest.ui(() -> { it.cutChoice = null; it.use = "Description"; app.choose(); }); Thread.sleep(200);
        check("other times are cut, without a mark", app.cutBox.isSelected() && !app.cutNote.isVisible() && app.cutBox.getToolTipText().startsWith("Saves each track"));
        LinksTest.ui(() -> { it.cutChoice = null; it.lists.clear(); it.use = null; it.tracklist = new ArrayList<>(List.of("A - One", "B - Two", "C - Three", "D - Four")); app.choose(); }); Thread.sleep(200);
        check("no times: evenly spaced, with a note: " + app.cutNote.getText(), app.cutBox.isSelected() && app.songModel.rows.size() == 4 && app.cutNote.isVisible() && app.cutNote.getText().contains("guesses") && app.cutNote.getPreferredSize().width <= app.cutNote.getWidth());
        LinksTest.shot(app.frame.getContentPane(), a[1] + "/" + a[2] + "-even.png");
        for (String press : new String[]{"Cancel", "Save in one piece"}) {
            LinksTest.ui(() -> { it.checked = true; app.updateButtons(); }); javax.swing.SwingUtilities.invokeLater(() -> app.addToQueue()); Thread.sleep(500);
            javax.swing.JDialog d = null; for (java.awt.Window w : java.awt.Window.getWindows()) if (w instanceof javax.swing.JDialog x && x.isShowing() && "Cut at guesses?".equals(x.getTitle())) d = x;
            check("it asks before saving", d != null); if (d == null) break;
            if (press.equals("Cancel")) LinksTest.shot(d.getContentPane(), a[1] + "/" + a[2] + "-ask.png");
            javax.swing.JDialog dd = d; LinksTest.ui(() -> button(dd, press).doClick()); Thread.sleep(300);
            check(press, press.equals("Cancel") ? app.cutting(it) && it.checked : !app.cutting(it) && app.songModel.rows.size() == 1);
        }
        LinksTest.ui(() -> { it.cutChoice = null; app.setMarks(it, it.marks(), it.use); }); check("moved cuts are no longer guesses", it.use.equals("By hand") && it.lists.size() == 1 && !app.cutNote.isVisible());
        app.prefs.removeNode(); System.out.println(wrong == 0 ? "ALL FINE" : wrong + " WRONG"); System.exit(wrong);
    }
}
