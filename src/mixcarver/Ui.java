package mixcarver;

import javax.swing.*;
import javax.swing.border.*;
import javax.swing.table.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.util.*;
import java.util.List;
import java.util.function.IntFunction;
import java.util.prefs.Preferences;

/** Colours, fonts and small building blocks for the window. */
abstract class Ui {
    static final Color INK = new Color(0x1B, 0x1B, 0x2F), CORAL = new Color(0xFB, 0x71, 0x85), YELLOW = new Color(0xFA, 0xCC, 0x15), MINT = new Color(0x5E, 0xEA, 0xD4), SKY = new Color(0x7D, 0xD3, 0xFC);
    static final Color ACCENT = INK, ACCENT_DARK = new Color(0x3B, 0x3B, 0x5C), NAVY = new Color(0x0A, 0x0A, 0x1E);
    static final Color BG = new Color(0xF4, 0xF4, 0xF6), CARD = Color.WHITE, MUTED = new Color(0x6B, 0x6B, 0x7B);
    static final Color LINE = new Color(0xDD, 0xDD, 0xE3), SELECT = new Color(0xDD, 0xF7, 0xF2), HOVER = new Color(0xF3, 0xF6, 0xF8), STRIPE = new Color(0xFA, 0xFA, 0xFB);

    final Preferences prefs = Preferences.userRoot().node(System.getProperty("mixcarver.settings", "mixcarver")) /* tests use their own */;

    static JComponent card(String num, String title, JComponent top, JComponent body, JComponent foot) {
        JPanel c = new JPanel(new BorderLayout(0, 10));
        c.setBackground(CARD);
        c.setBorder(new CompoundBorder(new LineBorder(LINE, 1, true), new EmptyBorder(12, 12, 10, 12)));
        JLabel badge = new JLabel(num, SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = smooth(g.create());
                g2.setColor(ACCENT); g2.fillOval(0, 0, getWidth() - 1, getHeight() - 1); g2.dispose();
                super.paintComponent(g);
            }
        };
        badge.setForeground(Color.WHITE); badge.setFont(font(Font.BOLD, 12));
        Dimension d = new Dimension(22, 22);
        badge.setPreferredSize(d); badge.setMinimumSize(d); badge.setMaximumSize(d);
        JLabel t = label(title);
        t.setFont(font(Font.BOLD, 16));
        JPanel head = new JPanel(new BorderLayout(0, 10));
        head.setOpaque(false);
        head.add(row(badge, Box.createHorizontalStrut(8), t), BorderLayout.NORTH);
        head.add(top, BorderLayout.CENTER);
        c.add(head, BorderLayout.NORTH); c.add(body, BorderLayout.CENTER); c.add(foot, BorderLayout.SOUTH);
        return c;
    }

    static JScrollPane scroll(JComponent c) {
        JScrollPane sp = new JScrollPane(c);
        sp.setBorder(new LineBorder(LINE));
        sp.getViewport().setBackground(Color.WHITE);
        return sp;
    }

    static void style(JTable t) {
        t.setFont(font(Font.PLAIN, 13)); t.setRowHeight(27); t.setShowGrid(false); t.setIntercellSpacing(new Dimension(0, 0));
        t.setFillsViewportHeight(true); t.setSelectionBackground(SELECT); t.setSelectionForeground(NAVY);
        t.setDefaultRenderer(String.class, new Stripe());
        TableCellRenderer box = t.getDefaultRenderer(Boolean.class);
        t.setDefaultRenderer(Boolean.class, (tb, v, sel, foc, r, c) -> {
            Component x = box.getTableCellRendererComponent(tb, v, sel, false, r, c);
            x.setBackground(Grid.back(tb, sel, r));
            return x;
        });
        JTableHeader h = t.getTableHeader();
        h.setReorderingAllowed(false);
        DefaultTableCellRenderer hr = new DefaultTableCellRenderer();
        hr.setBackground(new Color(0xF7, 0xF7, 0xF9)); hr.setForeground(MUTED);
        h.setDefaultRenderer((tb, v, sel, foc, r, c) -> {
            JLabel l = (JLabel) hr.getTableCellRendererComponent(tb, v, false, false, r, c);
            l.setFont(font(Font.BOLD, 12));
            l.setBorder(new CompoundBorder(new MatteBorder(0, 0, 1, 0, LINE), new EmptyBorder(4, 8, 4, 8)));
            return l;
        });
        DefaultCellEditor ed = new DefaultCellEditor(new JTextField());
        ed.setClickCountToStart(2);
        t.setDefaultEditor(String.class, ed);
    }

    static final class Stripe extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
            super.getTableCellRendererComponent(t, v, sel, false, r, c);
            setBorder(new EmptyBorder(0, 8, 0, 8));
            setBackground(Grid.back(t, sel, r));
            setForeground(NAVY);
            setToolTipText(v != null && String.valueOf(v).length() > 24 ? String.valueOf(v) : null);
            return this;
        }
    }

    static final class MainButton extends JButton {
        MainButton(String t) {
            super(t);
            setFont(font(Font.BOLD, 14)); setForeground(Color.WHITE);
            setContentAreaFilled(false); setFocusPainted(false); setBorderPainted(false); setOpaque(false);
            setBorder(new EmptyBorder(10, 22, 10, 22));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g.create());
            g2.setColor(!isEnabled() ? new Color(0xB4, 0xB4, 0xC2) : getModel().isPressed() || getModel().isRollover() ? ACCENT_DARK : ACCENT);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    <E extends Enum<E>> JComboBox<E> combo(E[] v, String key, int w) {
        JComboBox<E> b = new JComboBox<>(v);
        String saved = prefs.get(key, v[0].name());
        for (E e : v) if (e.name().equals(saved)) b.setSelectedItem(e);
        b.setFont(font(Font.PLAIN, 12));
        b.setMaximumSize(new Dimension(w, 28));
        return b;
    }

    static void width(JTable t, int c, int w, int max) {
        TableColumn k = t.getColumnModel().getColumn(c);
        k.setMinWidth(w); k.setPreferredWidth(w); k.setMaxWidth(max);
    }

    static JMenuItem menu(String s, Runnable r) { JMenuItem m = new JMenuItem(s); m.addActionListener(e -> r.run()); return m; }
    static JTextField field() {
        JTextField f = new JTextField();
        f.setFont(font(Font.PLAIN, 13));
        f.setBorder(new CompoundBorder(new LineBorder(LINE), new EmptyBorder(5, 8, 5, 8)));
        return f;
    }
    static JButton small(String s, ActionListener a) { JButton b = new JButton(s); b.setFont(font(Font.PLAIN, 12)); b.setFocusPainted(false); b.addActionListener(a); return b; }
    static JCheckBox check(String s, boolean v) { JCheckBox c = new JCheckBox(s, v); c.setOpaque(false); c.setFont(font(Font.PLAIN, 13)); c.setForeground(NAVY); return c; }
    static JLabel label(String s) { JLabel l = plain(s); l.setFont(font(Font.BOLD, 13)); l.setForeground(NAVY); return l; }
    static JLabel muted(String s) { JLabel l = plain(s); l.setFont(font(Font.PLAIN, 12)); l.setForeground(MUTED); return l; }
    static JLabel plain(String s) { return new JLabel(s); }
    static String html(String s) { return "<html>" + s.replace("&", "&amp;").replace("<", "&lt;") + "</html>"; }
    /** Taken this way, letters that Segoe UI lacks (Japanese and so on) come from another font. */
    static Font font(int style, int size) { return javax.swing.text.StyleContext.getDefaultStyleContext().getFont("Segoe UI", style, size); }
    static Graphics2D smooth(Graphics g) { Graphics2D g2 = (Graphics2D) g; g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); return g2; }

    static JPanel row(Component... cs) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS));
        for (int i = 0; i < cs.length; i++) {
            if (i > 0 && !(cs[i] instanceof Box.Filler) && !(cs[i - 1] instanceof Box.Filler)) p.add(Box.createHorizontalStrut(6));
            p.add(cs[i]);
        }
        return p;
    }

    static final class InfoIcon implements Icon {
        public int getIconWidth() { return 18; }
        public int getIconHeight() { return 18; }
        public void paintIcon(Component c, Graphics g0, int x, int y) {
            Graphics2D g = smooth(g0.create());
            g.setColor(INK); g.fillOval(x, y, 17, 17);
            g.setColor(Color.WHITE); g.setFont(font(Font.BOLD, 12));
            g.drawString("i", x + (17 - g.getFontMetrics().stringWidth("i")) / 2f, y + 13f);
            g.dispose();
        }
    }

    /** The four stem colours in a row. */
    static final class Stripes extends JComponent {
        Stripes() { setPreferredSize(new Dimension(10, 4)); }
        @Override protected void paintComponent(Graphics g) {
            Color[] c = {CORAL, YELLOW, MINT, SKY};
            for (int i = 0, w = getWidth(); i < 4; i++) { g.setColor(c[i]); g.fillRect(w * i / 4, 0, w * (i + 1) / 4 - w * i / 4, getHeight()); }
        }
    }

    /** A picture that is drawn again for the real size on the screen, so it stays sharp when Windows enlarges everything. */
    static final class Sharp extends AbstractMultiResolutionImage {
        private final int size;
        private final IntFunction<BufferedImage> make; // gets the longest side in pixels
        private final Map<Integer, BufferedImage> made = new HashMap<>();
        private final BufferedImage base;
        Sharp(int size, IntFunction<BufferedImage> make) { this.size = size; this.make = make; base = make.apply(size); made.put(size, base); }
        @Override protected Image getBaseImage() { return base; }
        @Override public synchronized Image getResolutionVariant(double w, double h) {
            int want = (int) Math.round(base.getWidth() >= base.getHeight() ? w : h);
            return made.computeIfAbsent(Math.max(1, Math.min(want, size * 5)), make::apply);
        }
        @Override public synchronized List<Image> getResolutionVariants() { return List.copyOf(made.values()); }
    }

    /** App icon: one sound wave fanning out into four stems. */
    static BufferedImage icon(int s) {
        BufferedImage b = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = smooth(b.createGraphics());
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.scale(s / 64.0, s / 64.0);
        g.setColor(INK); g.fill(new RoundRectangle2D.Double(0, 0, 64, 64, 16, 16));
        g.setStroke(new BasicStroke(5.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Color[] c = {CORAL, YELLOW, MINT, SKY};
        for (int i = 0; i < 4; i++) { double y = 13 + i * 12.7; g.setColor(c[i]); g.draw(new CubicCurve2D.Double(22, 32, 34, 32, 32, y, 53, y)); }
        g.setColor(Color.WHITE);
        g.fill(new RoundRectangle2D.Double(8, 23, 5, 18, 5, 5));
        g.fill(new RoundRectangle2D.Double(16, 15, 5, 34, 5, 5));
        g.dispose();
        return b;
    }
}
