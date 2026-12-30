package mixcarver;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;

/** The whole window working for a paired phone. Start LinkTest#b_four on the phone meanwhile. Run with -Dmixcarver.settings=mixcarver-test and the -Dmixcarver.home that PhoneWindow paired. */
public class PhoneAppTest {
    static void shot(Window w, String f) throws Exception { SwingUtilities.invokeAndWait(() -> { try { BufferedImage i = new BufferedImage(w.getWidth(), w.getHeight(), 1); w.paint(i.getGraphics()); ImageIO.write(i, "png", new File(f)); } catch (Exception e) { e.printStackTrace(); } }); }
    static JLabel find(Container c, String t) { for (Component x : c.getComponents()) { if (x instanceof JLabel l && l.isShowing() && l.getText() != null && l.getText().startsWith(t)) return l; if (x instanceof Container k) { JLabel l = find(k, t); if (l != null) return l; } } return null; }
    public static void main(String[] a) throws Exception {
        Theme.prefs().putBoolean("phones", true);
        App.main(new String[0]);
        JFrame f = null;
        for (int i = 0; i < 100 && f == null; i++) { Thread.sleep(100); for (Frame x : Frame.getFrames()) if (x.isVisible() && x instanceof JFrame j) f = j; }
        System.out.println("ready");
        boolean working = false, done = false;
        for (int i = 0; i < 500 && !done; i++) {
            Thread.sleep(100);
            if (!working && find(f, "For ") != null && find(f, "For ").getText().contains("·")) { working = true; Thread.sleep(2500); shot(f, a[0] + "/app1.png"); }
            JLabel l = find(f, "Split "); done = l != null && l.getText().contains(" for ");
            if (done) { shot(f, a[0] + "/app2.png"); System.out.println(l.getText()); }
        }
        System.out.println(working && done ? "ALL FINE" : "WRONG " + working + " " + done);
        Theme.prefs().remove("phones"); System.exit(0);
    }
}
