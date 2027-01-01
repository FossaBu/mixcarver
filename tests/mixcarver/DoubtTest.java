package mixcarver;

import mixcarver.Model.*;
import java.nio.file.*;
import java.util.*;

/** The mark on "Cut into tracks" for times that may be wrong. Arguments: a sound file, a folder for pictures, dark or light. */
public final class DoubtTest {
    static int wrong;
    static void check(String what, boolean ok) { System.out.println((ok ? "ok    " : "WRONG ") + what); if (!ok) wrong++; }
    static List<Mark> marks() { List<Mark> l = new ArrayList<>(); for (int k = 0; k < 5; k++) l.add(new Mark(k * 200, "Aphex Twin", "Track " + (k + 1))); return l; }

    public static void main(String[] a) throws Exception {
        LinksTest.ui(() -> { Theme.start(); Theme.set(a[2].equals("dark")); LinksTest.app = new App(); LinksTest.app.start(List.of()); }); App app = LinksTest.app;
        LinksTest.ui(() -> app.add(List.of(Path.of(a[0])))); LinksTest.until(() -> app.files.items.size() == 1 && app.files.items.get(0).detailed); Item it = app.files.items.get(0);
        LinksTest.ui(() -> { it.duration = 2984; it.lists.clear(); it.lists.put(Tracklist.MIXCLOUD, marks()); it.lists.put("Description", marks()); it.use = Tracklist.MIXCLOUD; it.cutChoice = null; app.items.setRowSelectionInterval(0, 0); app.choose(); });
        for (int small = 0; small < 2; small++) {
            int s = small; LinksTest.ui(() -> { app.frame.setSize(s == 1 ? app.frame.getMinimumSize() : new java.awt.Dimension(1200, 800)); app.frame.validate(); }); Thread.sleep(300);
            LinksTest.shot(app.frame.getContentPane(), a[1] + "/" + a[2] + (small == 1 ? "-small" : "") + ".png");
            check("the whole reason fits, " + (small == 1 ? "small" : "normal") + " window: " + app.cutNote.getPreferredSize().width + " of " + app.cutNote.getWidth(), app.cutNote.isShowing() && app.cutNote.getPreferredSize().width <= app.cutNote.getWidth());
        }
        check("not cut, and marked", !app.cutBox.isSelected() && app.cutBox.isEnabled() && app.cutBox.doubted());
        LinksTest.ui(() -> app.cutBox.doClick()); Thread.sleep(200);
        check("ticked: no mark, and a short warning", app.cutBox.isSelected() && !app.cutBox.doubted() && !app.cutNote.isVisible() && app.songHint.getText().contains("seconds off"));
        LinksTest.ui(() -> app.cutBox.doClick()); Thread.sleep(200);
        check("unticked: marked again", app.cutBox.doubted() && app.cutNote.isVisible());
        LinksTest.ui(() -> { it.cutChoice = null; it.use = "Description"; app.choose(); }); Thread.sleep(200);
        check("other times are cut, without a mark", app.cutBox.isSelected() && !app.cutBox.doubted() && !app.cutNote.isVisible() && app.cutBox.getToolTipText().startsWith("Saves each track"));
        app.prefs.removeNode(); System.out.println(wrong == 0 ? "ALL FINE" : wrong + " WRONG"); System.exit(wrong);
    }
}
