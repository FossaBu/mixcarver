package mixcarver;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;

/** Shows the pairing window with a real phone, takes pictures of it and presses its buttons. Run with -Dmixcarver.home set to an empty folder and -Dmixcarver.settings=mixcarver-test. */
public class PhoneWindow {
    static AbstractButton find(Container c, String t) { for (Component x : c.getComponents()) { if (x instanceof AbstractButton b && t.equals(b.getText())) return b; if (x instanceof Container k) { AbstractButton b = find(k, t); if (b != null) return b; } } return null; }
    static void shot(JDialog d, String f) throws Exception { SwingUtilities.invokeAndWait(() -> { try { Container c = d.getContentPane(); BufferedImage i = new BufferedImage(c.getWidth(), c.getHeight(), 1); c.paint(i.getGraphics()); ImageIO.write(i, "png", new File(f)); } catch (Exception e) { e.printStackTrace(); } }); System.out.println("picture " + f); }
    static boolean press(JDialog d, String t) throws Exception { boolean[] r = {false}; SwingUtilities.invokeAndWait(() -> { AbstractButton b = find(d.getContentPane(), t); if (b != null) { r[0] = true; b.doClick(); } }); return r[0]; }
    public static void main(String[] a) throws Exception {
        String out = a[0] + "/";
        Theme.prefs().putBoolean("dark", !(a.length > 1 && a[1].equals("light"))); // its own settings, see below
        Phones p = new Phones(PhonesTest.host(), false);
        JDialog[] d = {null};
        SwingUtilities.invokeAndWait(() -> { Theme.start(); d[0] = new PhoneBox(null, p, v -> System.out.println("on " + v)); d[0].setModal(false); d[0].setVisible(true); });
        shot(d[0], out + "pc1.png");
        press(d[0], "Pair a phone"); shot(d[0], out + "pc2.png");
        for (int i = 0; i < 600 && find(d[0].getContentPane(), "Yes, the same") == null; i++) Thread.sleep(100);
        shot(d[0], out + "pc3.png");
        Thread.sleep(6000);
        press(d[0], "Yes, the same"); Thread.sleep(400); shot(d[0], out + "pc4.png");
        for (int i = 0; i < 300 && p.names().isEmpty(); i++) Thread.sleep(100);
        Thread.sleep(700); shot(d[0], out + "pc5.png"); System.out.println(p.names());
        Thread.sleep(a.length > 2 ? Integer.parseInt(a[2]) * 1000L : 1000);
        System.exit(0);
    }
}
