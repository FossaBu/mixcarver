package mixcarver;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.util.function.Consumer;

/**
 * Three-column layout with draggable dividers and hard limits.
 *  - Columns 0 and 1 keep the widths the user chose; column 2 (the track list) absorbs window changes.
 *  - When the window gets too narrow for column 2's minimum, columns 0 and 1 give way proportionally,
 *    then spring back to the user's widths as the window grows again (the chosen widths are never lost).
 *  - Dragging a divider is clamped so no column can leave its [min, max] range.
 *  - Double-click a divider to restore the default widths.
 */
final class Columns extends JPanel {
    static final int GAP = 10;
    private final JComponent[] cols;
    private final int[] min, max, defaults;
    private final int[] want;                  // user's chosen widths for columns 0 and 1
    private final int[] actual = new int[3];   // widths from the last layout
    private final Divider d0 = new Divider(0), d1 = new Divider(1);
    private final Consumer<int[]> onChange;

    Columns(JComponent a, JComponent b, JComponent c, int[] min, int[] max, int[] defaults, int[] initial, Consumer<int[]> onChange) {
        super(null);
        setOpaque(false);
        this.cols = new JComponent[]{a, b, c};
        this.min = min; this.max = max; this.defaults = defaults.clone();
        this.want = new int[]{clamp(initial[0], 0), clamp(initial[1], 1)};
        this.onChange = onChange;
        add(a); add(d0); add(b); add(d1); add(c);
    }

    private int clamp(int v, int i) { return Math.max(min[i], Math.min(max[i], v)); }

    @Override public Dimension getMinimumSize() {
        Insets in = getInsets();
        return new Dimension(min[0] + min[1] + min[2] + 2 * GAP + in.left + in.right, 200);
    }

    @Override public Dimension getPreferredSize() {
        Insets in = getInsets();
        return new Dimension(want[0] + want[1] + 700 + 2 * GAP + in.left + in.right, 500);
    }

    @Override public void doLayout() {
        Insets in = getInsets();
        int x = in.left, y = in.top, h = getHeight() - in.top - in.bottom;
        int avail = getWidth() - in.left - in.right - 2 * GAP;
        int a = want[0], b = want[1];
        int deficit = min[2] - (avail - a - b);
        if (deficit > 0) {
            // Track list is at its minimum: take the shortfall from columns 0 and 1 in proportion to their slack.
            int sa = a - min[0], sb = b - min[1], slack = sa + sb;
            if (slack > 0) {
                int take = Math.min(deficit, slack);
                int ta = (int) Math.round(take * (double) sa / slack);
                a -= ta; b -= take - ta;
            }
        }
        int c = Math.max(0, avail - a - b);
        actual[0] = a; actual[1] = b; actual[2] = c;
        cols[0].setBounds(x, y, a, h); x += a;
        d0.setBounds(x, y, GAP, h); x += GAP;
        cols[1].setBounds(x, y, b, h); x += b;
        d1.setBounds(x, y, GAP, h); x += GAP;
        cols[2].setBounds(x, y, c, h);
    }

    int[] widths() { return want.clone(); }

    private final class Divider extends JComponent {
        final int idx;
        boolean hover, dragging;
        int startX, startW;

        Divider(int idx) {
            this.idx = idx;
            setCursor(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR));
            setToolTipText("Drag to resize. Double-click to reset.");
            MouseAdapter m = new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mousePressed(MouseEvent e) {
                    dragging = true;
                    startX = e.getXOnScreen();
                    // Adopt what is on screen as the starting point, so a drag never jumps.
                    want[0] = actual[0]; want[1] = actual[1];
                    startW = want[idx];
                }
                @Override public void mouseDragged(MouseEvent e) {
                    Insets in = Columns.this.getInsets();
                    int avail = Columns.this.getWidth() - in.left - in.right - 2 * GAP;
                    int other = want[1 - idx];
                    int roomForSetlist = avail - other - min[2];
                    int w = startW + e.getXOnScreen() - startX;
                    w = Math.min(w, roomForSetlist);
                    want[idx] = clamp(w, idx);
                    Columns.this.revalidate(); Columns.this.repaint();
                }
                @Override public void mouseReleased(MouseEvent e) {
                    dragging = false; repaint();
                    onChange.accept(want.clone());
                }
                @Override public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 2) {
                        want[0] = clamp(defaults[0], 0); want[1] = clamp(defaults[1], 1);
                        Columns.this.revalidate(); Columns.this.repaint();
                        onChange.accept(want.clone());
                    }
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int cx = getWidth() / 2, cy = getHeight() / 2;
            g2.setColor(dragging ? App.ACCENT : hover ? new Theme.Shade(0xB0B0BC, 0x5A5D6E) : new Theme.Shade(0xD0D0D8, 0x3A3C48));
            g2.fillRoundRect(cx - 2, cy - 22, 4, 44, 4, 4);
            g2.dispose();
        }
    }
}
