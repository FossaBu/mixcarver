package mixcarver;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.*;
import java.awt.*;
import java.awt.event.*;
import java.util.*;
import java.util.List;

/**
 * A table where some columns act like buttons (ticks, pictures, stems).
 * Clicking one of those acts at once and leaves the selection alone. Dragging never selects rows, unless Shift or Ctrl is held.
 */
class Grid extends JTable {
    /** column is -1 for a right click anywhere in the row. */
    interface Click { void at(int row, int column, MouseEvent e); }

    private final Set<Integer> buttons;
    private final Click click;
    int hoverRow = -1, hoverCol = -1;

    Grid(TableModel m, Set<Integer> buttons, Click click) {
        super(m);
        this.buttons = buttons; this.click = click;
        Ui.style(this);
        setRowHeight(44);
        setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
    }

    @Override protected void processMouseEvent(MouseEvent e) {
        if (e.getID() == MouseEvent.MOUSE_EXITED) hover(-1, -1);
        int r = rowAtPoint(e.getPoint()), c = columnAtPoint(e.getPoint());
        if (Os.right(e)) {
            if (e.getID() == MouseEvent.MOUSE_PRESSED && r >= 0 && isEnabled()) {
                if (isEditing()) getCellEditor().stopCellEditing();
                if (!isRowSelected(r)) setRowSelectionInterval(r, r);
                click.at(r, -1, e);
            }
            return;
        }
        if (r >= 0 && buttons.contains(c) && !Os.multi(e)) {
            if (e.getID() == MouseEvent.MOUSE_PRESSED) {
                requestFocusInWindow();
                if (isEditing()) getCellEditor().stopCellEditing();
                if (isEnabled()) click.at(r, c, e);
            }
            return;
        }
        super.processMouseEvent(e);
    }

    @Override protected void processMouseMotionEvent(MouseEvent e) {
        if (e.getID() == MouseEvent.MOUSE_DRAGGED && !Os.multi(e)) return;
        super.processMouseMotionEvent(e);
        hover(rowAtPoint(e.getPoint()), columnAtPoint(e.getPoint()));
    }

    private void hover(int r, int c) {
        if (r == hoverRow && c == hoverCol) return;
        int old = hoverRow;
        hoverRow = r; hoverCol = c;
        setCursor(Cursor.getPredefinedCursor(r >= 0 && buttons.contains(c) ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
        for (int x : new int[]{old, r}) if (x >= 0 && x < getRowCount()) repaint(getCellRect(x, 0, true).union(getCellRect(x, getColumnCount() - 1, true)));
    }

    /** The rows a click on this row is about: all the selected ones if it is one of several, or else just itself. */
    int[] about(int row) { return isRowSelected(row) && getSelectedRowCount() > 1 ? getSelectedRows() : new int[]{row}; }

    static Color back(JTable t, boolean sel, int r) { return sel ? Ui.SELECT : t instanceof Grid g && g.hoverRow == r ? Ui.HOVER : Ui.CARD; }

    // ------------------------------------------------------------------ cells

    /** Two lines: a title with something smaller under it. */
    record Two(String top, String under) { }

    static TableCellRenderer two() {
        JLabel a = new JLabel(), b = new JLabel();
        a.setFont(Ui.font(Font.BOLD, 13)); a.setForeground(Ui.NAVY);
        b.setFont(Ui.font(Font.PLAIN, 12)); b.setForeground(Ui.MUTED);
        JPanel p = new JPanel(new GridLayout(2, 1));
        p.setBorder(new EmptyBorder(4, 6, 4, 6));
        p.add(a); p.add(b);
        return (t, v, sel, foc, r, c) -> {
            Two x = (Two) v;
            a.setText(x.top); b.setText(x.under);
            p.setBackground(back(t, sel, r));
            p.setToolTipText("<html>" + x.top.replace("&", "&amp;").replace("<", "&lt;") + "<br>" + x.under.replace("&", "&amp;").replace("<", "&lt;") + "</html>");
            return p;
        };
    }

    static TableCellRenderer picture() {
        DefaultTableCellRenderer d = new DefaultTableCellRenderer();
        d.setHorizontalAlignment(SwingConstants.CENTER);
        return (t, v, sel, foc, r, c) -> {
            d.getTableCellRendererComponent(t, "", sel, false, r, c);
            d.setBorder(null); d.setBackground(back(t, sel, r));
            d.setIcon((Icon) v);
            d.setToolTipText("Click to see it larger or change it");
            return d;
        };
    }

    /** Where a track starts, or a mark on a mix whose songs are known but that isn't cut. */
    static TableCellRenderer start() {
        Ui.Stripe d = new Ui.Stripe();
        return (t, v, sel, foc, r, c) -> {
            Component x = d.getTableCellRendererComponent(t, v, sel, false, r, c);
            boolean tag = v instanceof String s && s.equals(LISTED);
            d.setForeground(tag ? Ui.TAG : Ui.NAVY);
            if (!Ui.time(v)) d.setFont(Ui.font(tag ? Font.BOLD : Font.PLAIN, tag ? 12 : 13));
            d.setToolTipText(tag ? "The songs in this mix are known. Select it by itself to see them" : null);
            return x;
        };
    }
    static final String LISTED = "Tracklist";

    /** The button to hear how a song starts. */
    enum Play { NONE, READY, LOADING, PLAYING }

    static TableCellRenderer play() {
        class Sign extends JComponent {
            Play now; boolean hot;
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.smooth(g0);
                g.setColor(getBackground()); g.fillRect(0, 0, getWidth(), getHeight());
                if (now == Play.NONE) return;
                int x = getWidth() / 2, y = getHeight() / 2;
                if (now == Play.LOADING) { // a ring that turns once a second
                    g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    Color c = Ui.MUTED;
                    g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 70)); g.drawOval(x - 8, y - 8, 16, 16);
                    g.setColor(Ui.ACCENT); g.drawArc(x - 8, y - 8, 16, 16, 90 - (int) (System.nanoTime() / 1_000_000 % 1000 * 360 / 1000), -100);
                    return;
                }
                if (hot || now != Play.READY) { g.setColor(now == Play.READY ? Ui.SELECT : Ui.MINT); g.fillOval(x - 12, y - 12, 24, 24); }
                g.setColor(now != Play.READY ? Ui.ON_MINT : hot ? Ui.NAVY : Ui.MUTED);
                if (now == Play.READY) g.fillPolygon(new int[]{x - 4, x - 4, x + 6}, new int[]{y - 6, y + 6, y}, 3);
                else g.fillRect(x - 4, y - 4, 9, 9);
            }
        }
        Sign s = new Sign();
        return (t, v, sel, foc, r, c) -> {
            s.now = (Play) v;
            s.hot = t instanceof Grid g && g.hoverRow == r && g.hoverCol == c;
            s.setBackground(back(t, sel, r));
            s.setToolTipText(s.now == Play.NONE ? null : s.now == Play.READY ? "Hear the first " + Taste.SECONDS + " seconds" : s.now == Play.LOADING ? "Getting the first " + Taste.SECONDS + " seconds. Click to cancel" : "Click to stop");
            return s;
        };
    }

    record Chip(boolean on, String text) { }

    /** Looks like the button it is: an outline to add stems, a filled one when they are on. */
    static TableCellRenderer chip() {
        class Pill extends JComponent {
            Chip chip; boolean hot;
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.smooth(g0);
                g.setColor(getBackground()); g.fillRect(0, 0, getWidth(), getHeight());
                g.setFont(Ui.font(chip.on ? Font.BOLD : Font.PLAIN, 12));
                FontMetrics f = g.getFontMetrics();
                int max = getWidth() - 12, w = Math.min(max, f.stringWidth(chip.text) + 24), h = 26, y = (getHeight() - h) / 2;
                g.setColor(chip.on ? hot ? new Color(0x45, 0xD8, 0xC0) : Ui.MINT : hot ? Ui.SELECT : Ui.CARD);
                g.fillRoundRect(6, y, w, h, h, h);
                if (!chip.on) { g.setColor(hot ? Ui.NAVY : new Theme.Shade(0xB9B9C6, 0x55586A)); g.drawRoundRect(6, y, w - 1, h - 1, h, h); }
                g.setColor(chip.on ? Ui.ON_MINT : hot ? Ui.NAVY : Ui.MUTED);
                String s = chip.text;
                while (s.length() > 1 && f.stringWidth(s) > w - 22) s = s.substring(0, s.length() - (s.endsWith("…") ? 2 : 1)) + "…";
                g.drawString(s, 6 + 12, y + (h - f.getHeight()) / 2 + f.getAscent());
            }
        }
        Pill p = new Pill();
        return (t, v, sel, foc, r, c) -> {
            p.chip = (Chip) v;
            p.hot = t instanceof Grid g && g.hoverRow == r && g.hoverCol == c;
            p.setBackground(back(t, sel, r));
            p.setToolTipText(p.chip.on ? p.chip.text + ". Click to turn off. Change the options below" : "Click to split this into stems");
            return p;
        };
    }
}
