package mixcarver;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Adds links to the real window, prints what the user sees for each and saves pictures: LinksTest <png prefix> <links...>. Run with -Dmixcarver.settings=mixcarver-test */
public final class LinksTest {
    static App app;
    static void ui(Runnable r) throws Exception { SwingUtilities.invokeAndWait(r); }
    static void until(BooleanSupplier b) throws Exception { for (int i = 0; i < 400 && !b.getAsBoolean(); i++) Thread.sleep(100); Thread.sleep(500); }
    static void shot(Component c, String f) throws Exception { ui(() -> { try {
        BufferedImage b = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB); c.paint(b.getGraphics()); ImageIO.write(b, "png", new File(f));
    } catch (Exception e) { throw new RuntimeException(e); } }); }

    static void shotNow(Component c, String f) { try { BufferedImage b = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB); c.paint(b.getGraphics()); ImageIO.write(b, "png", new File(f)); } catch (Exception e) { throw new RuntimeException(e); } }

    static JButton button(Container c, String text) {
        for (Component x : c.getComponents()) {
            if (x instanceof JButton b && text.equals(b.getText())) return b;
            if (x instanceof Container k) { JButton b = button(k, text); if (b != null) return b; }
        }
        return null;
    }

    public static void main(String[] a) throws Exception {
        if (System.getProperty("mixcarver.settings") == null) throw new IllegalStateException("use test settings");
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        ui(() -> { app = new App(); app.start(java.util.List.of()); });
        for (int i = 1; i < a.length; i++) {
            String l = a[i];
            ui(() -> { app.link.setText(l); app.addLink(); });
            Model.Source s = app.current;
            until(() -> !s.loading);
            if (s.items != null && !s.site().youtube()) until(() -> s.items.stream().allMatch(x -> x.detailed)); // names arrive a little later
            System.out.println(l + "\n   list says: " + s.title + " | songs: " + (s.items == null ? 0 : s.items.size()) + " | saved as playlist: " + s.playlist + " | " + app.itemStatus.getText()
                    + (s.error == null ? "" : "\n   why: " + s.error.why + "\n   fix: " + s.error.fix) + (s.note == null ? "" : "\n   note: " + s.note.why));
            if (s.items != null) { ui(() -> button(app.frame, "All").doClick()); System.out.println("   after Tick all: " + s.items.stream().filter(x -> x.checked).count() + " ticked"); }
            shot(app.frame, a[0] + i + ".png");
        }
        app.prefs.removeNode();
        System.exit(0);
    }
}
