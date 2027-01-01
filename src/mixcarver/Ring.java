package mixcarver;

import java.awt.*;
import java.awt.geom.*;
import javax.swing.*;

/** A line around a control. When the control is to be pressed, a second line runs outward from it and fades, again and again. The mouse goes straight through. */
final class Ring extends JComponent {
    static final int GAP = 5, ROUND = 1300; // milliseconds from one pulse to the next
    static final Color MARK = new Theme.Shade(0x0369A1, 0x7DD3FC);
    private final int reach; // how far the pulse goes
    private final javax.swing.Timer beat = new javax.swing.Timer(40, e -> repaint());
    private Rectangle line = new Rectangle(); // where the line is, in here
    private long began;
    Ring(int reach) { this.reach = reach; setOpaque(false); }
    boolean pulsing() { return beat.isRunning(); }
    @Override public boolean contains(int x, int y) { return false; }
    void leave() { beat.stop(); Container p = getParent(); if (p != null) { p.remove(this); p.repaint(); } }
    void put(JLayeredPane over, Rectangle at, boolean pulse) {
        if (at == null) { leave(); return; }
        Rectangle all = new Rectangle(0, 0, over.getWidth(), over.getHeight()), l = new Rectangle(at); l.grow(GAP, GAP); l = l.intersection(all);
        Rectangle r = new Rectangle(l); r.grow(reach, reach); r = r.intersection(all);
        if (getParent() != over) { leave(); over.add(this, Integer.valueOf(JLayeredPane.PALETTE_LAYER + (reach < 8 ? 2 : 0))); }
        l.translate(-r.x, -r.y);
        if (!getBounds().equals(r) || !line.equals(l)) { line = l; setBounds(r); began = System.nanoTime(); repaint(); }
        if (pulse && !beat.isRunning()) { began = System.nanoTime(); beat.start(); } else if (!pulse && beat.isRunning()) { beat.stop(); repaint(); }
    }
    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.smooth(g0.create());
        int x = line.x + 1, y = line.y + 1, w = line.width - 3, h = line.height - 3;
        g.setStroke(new BasicStroke(3)); g.setColor(MARK);
        if (beat.isRunning()) {
            float t = (System.nanoTime() - began) / 1_000_000 % ROUND / (float) ROUND, out = 1 - (1 - t) * (1 - t); // fast at first, then slower
            int n = Math.round(out * reach);
            Composite plain = g.getComposite();
            g.setComposite(AlphaComposite.SrcOver.derive(0.28f * (1 - t))); Area glow = new Area(new RoundRectangle2D.Float(x - n, y - n, w + 2 * n, h + 2 * n, 12 + n, 12 + n));
            glow.subtract(new Area(new RoundRectangle2D.Float(x, y, w, h, 12, 12))); g.fill(glow); // what is inside stays readable
            g.setComposite(AlphaComposite.SrcOver.derive(0.9f * (1 - t))); g.drawRoundRect(x - n, y - n, w + 2 * n, h + 2 * n, 12 + n, 12 + n);
            g.setComposite(plain);
        }
        g.drawRoundRect(x, y, w, h, 12, 12);
        g.dispose();
    }
}
