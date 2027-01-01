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
    static final Color ACCENT = new Theme.Shade(0x1B1B2F, 0x5EEAD4), ACCENT_DARK = new Theme.Shade(0x3B3B5C, 0x3CCDB6), NAVY = new Theme.Shade(0x0A0A1E, 0xE8E9F0);
    static final Color BG = new Theme.Shade(0xF4F4F6, 0x14151B), CARD = new Theme.Shade(0xFFFFFF, 0x1E1F27), MUTED = new Theme.Shade(0x6B6B7B, 0x9FA2B4);
    /** Text on ACCENT, and on MINT. */
    static final Color ON_ACCENT = new Theme.Shade(0xFFFFFF, 0x0A0A1E), ON_MINT = new Color(0x0A0A1E);
    static final Color LINE = new Theme.Shade(0xDDDDE3, 0x343640), SELECT = new Theme.Shade(0xDDF7F2, 0x1D4742), HOVER = new Theme.Shade(0xF3F6F8, 0x282A34), STRIPE = new Theme.Shade(0xFAFAFB, 0x22242D);

    final Preferences prefs;
    Ui(Preferences p) { prefs = p; }

    static JComponent card(String num, String title, JComponent top, JComponent body, JComponent foot) { return card(num, title, null, top, body, foot); }
    static JComponent card(String num, String title, String hint, JComponent top, JComponent body, JComponent foot) {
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
        badge.setForeground(ON_ACCENT); badge.setFont(font(Font.BOLD, 12));
        Dimension d = new Dimension(22, 22);
        badge.setPreferredSize(d); badge.setMinimumSize(d); badge.setMaximumSize(d);
        JLabel t = label(title);
        t.setFont(font(Font.BOLD, 16));
        JPanel head = new JPanel(new BorderLayout(0, 10));
        head.setOpaque(false);
        head.add(hint == null ? row(badge, Box.createHorizontalStrut(8), t) : row(badge, Box.createHorizontalStrut(8), t, Box.createHorizontalStrut(10), muted(hint)), BorderLayout.NORTH);
        head.add(top, BorderLayout.CENTER);
        c.add(head, BorderLayout.NORTH); c.add(body, BorderLayout.CENTER); c.add(foot, BorderLayout.SOUTH);
        return c;
    }

    static JScrollPane scroll(JComponent c) {
        JScrollPane sp = new JScrollPane(c);
        sp.setBorder(new LineBorder(LINE));
        sp.getViewport().setBackground(CARD);
        return sp;
    }

    static void style(JTable t) {
        t.setFont(font(Font.PLAIN, 13)); t.setRowHeight(27); t.setShowGrid(false); t.setIntercellSpacing(new Dimension(0, 0));
        t.setFillsViewportHeight(true); t.setSelectionBackground(SELECT); t.setSelectionForeground(NAVY);
        t.setDefaultRenderer(String.class, new Stripe());
        TableCellRenderer box = t.getDefaultRenderer(Boolean.class);
        t.setDefaultRenderer(Boolean.class, (tb, v, sel, foc, r, c) -> {
            if (box instanceof JComponent j) Theme.fresh(j);
            Component x = box.getTableCellRendererComponent(tb, v, sel, false, r, c);
            x.setBackground(Grid.back(tb, sel, r));
            return x;
        });
        JTableHeader h = t.getTableHeader();
        h.setReorderingAllowed(false);
        DefaultTableCellRenderer hr = new DefaultTableCellRenderer();
        hr.setBackground(new Theme.Shade(0xF7F7F9, 0x252731)); hr.setForeground(MUTED);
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
            if (time(v)) setFont(clock(Font.PLAIN, 14));
            setToolTipText(v != null && String.valueOf(v).length() > 24 ? String.valueOf(v) : null);
            return this;
        }
    }

    /** The same play sign as on the songs, in the colour of the text next to it. */
    static final Icon PLAY = new Icon() {
        public int getIconWidth() { return 10; }
        public int getIconHeight() { return 12; }
        public void paintIcon(Component c, Graphics g0, int x, int y) {
            Graphics2D g = smooth(g0.create());
            g.setColor(c.isEnabled() ? c.getForeground() : UIManager.getColor("Button.disabledText") != null ? UIManager.getColor("Button.disabledText") : MUTED);
            g.fillPolygon(new int[]{x, x + 10, x}, new int[]{y, y + 6, y + 12}, 3);
            g.dispose();
        }
    };

    /** A small coloured label that can be clicked. */
    static final class Tag extends JButton {
        Tag(ActionListener a) {
            setFont(font(Font.BOLD, 12)); setForeground(TAG);
            setContentAreaFilled(false); setFocusPainted(false); setBorderPainted(false); setOpaque(false);
            setBorder(new EmptyBorder(4, 11, 4, 11));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(a);
        }
        @Override public void updateUI() { super.updateUI(); setBorder(new EmptyBorder(4, 11, 4, 11)); setMargin(null); }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g.create());
            g2.setColor(getModel().isRollover() ? HOVER : SELECT); g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
            g2.setColor(TAG); g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
            g2.dispose();
            super.paintComponent(g);
        }
    }
    static final Color CHAT = new Theme.Shade(0x7C3AED, 0xC4B5FD); // comments, so they don't look like cuts
    static final Color TAG = new Theme.Shade(0x0B6B5D, 0x5EEAD4);
    static final Color QUIET = new Theme.Shade(0x3A3A52, 0xB8BBCB); // the words on a quiet button

    static final class MainButton extends JButton {
        private final EmptyBorder space;
        MainButton(String t) { this(t, 14, 10, 22); }
        MainButton(String t, int size, int high, int wide) {
            super(t);
            space = new EmptyBorder(high, wide, high, wide);
            setFont(font(Font.BOLD, size)); setForeground(ON_ACCENT);
            setContentAreaFilled(false); setFocusPainted(false); setBorderPainted(false); setOpaque(false);
            setBorder(space);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        @Override public void updateUI() { super.updateUI(); setBorder(space); setMargin(null); }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g.create());
            g2.setColor(!isEnabled() ? new Theme.Shade(0xB4B4C2, 0x2B4B4A) : getModel().isPressed() || getModel().isRollover() ? ACCENT_DARK : ACCENT);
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

    private static boolean menus;
    /** Gives every text field and text area the usual right-click menu, also those in tables and message boxes. */
    static void editMenus() {
        if (menus) return;
        menus = true;
        Toolkit.getDefaultToolkit().addAWTEventListener(e -> {
            if (e instanceof MouseEvent m && m.isPopupTrigger() && m.getComponent() instanceof javax.swing.text.JTextComponent t && t.isEnabled()) {
                t.requestFocusInWindow();
                editMenu(t).show(t, m.getX(), m.getY());
            }
        }, AWTEvent.MOUSE_EVENT_MASK);
    }

    static JPopupMenu editMenu(javax.swing.text.JTextComponent t) {
        boolean some = t.getSelectionStart() != t.getSelectionEnd(), text;
        try { text = Toolkit.getDefaultToolkit().getSystemClipboard().isDataFlavorAvailable(java.awt.datatransfer.DataFlavor.stringFlavor); }
        catch (IllegalStateException e) { text = true; } // another program is using the clipboard right now
        JPopupMenu m = new Theme.Menu();
        if (t.isEditable()) m.add(menu("Cut", t::cut)).setEnabled(some);
        m.add(menu("Copy", t::copy)).setEnabled(some);
        if (t.isEditable()) m.add(menu("Paste", t::paste)).setEnabled(text);
        m.addSeparator();
        m.add(menu("Select all", t::selectAll)).setEnabled(t.getDocument().getLength() > 0);
        return m;
    }

    static JMenuItem menu(String s, Runnable r) { JMenuItem m = new JMenuItem(s); m.addActionListener(e -> r.run()); return m; }
    /** A field that says what it is for while it is empty, in the longest wording that fits. */
    static JTextField field(String... hints) {
        JTextField f = new JTextField() {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (!getText().isEmpty()) return;
                Graphics2D g2 = (Graphics2D) g.create();
                Object text = Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints");
                if (text instanceof java.util.Map<?, ?> m) g2.addRenderingHints(m); else g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setFont(getFont()); g2.setColor(MUTED);
                FontMetrics m = g2.getFontMetrics();
                Insets in = getInsets();
                String s = hints[hints.length - 1];
                for (String h : hints) if (m.stringWidth(h) <= getWidth() - in.left - in.right) { s = h; break; }
                g2.drawString(s, in.left + 2, (getHeight() - m.getHeight()) / 2 + m.getAscent());
                g2.dispose();
            }
        };
        f.getAccessibleContext().setAccessibleName(hints[0]);
        return dress(f);
    }
    static JTextField field() { return dress(new JTextField()); }
    private static JTextField dress(JTextField f) {
        f.setFont(font(Font.PLAIN, 13));
        f.setBorder(new CompoundBorder(new LineBorder(LINE), new EmptyBorder(5, 8, 5, 8)));
        return f;
    }
    /** The buttons come in three levels: MainButton for what a window is for, small for what is used often, and quiet for the rest. */
    static JButton small(String s, Glyph g, ActionListener a) { JButton b = new JButton(s); b.setFont(font(Font.PLAIN, 12)); b.setFocusPainted(false); b.addActionListener(a); if (g != null) { b.setIcon(g.icon(14, null)); b.setIconTextGap(6); } return b; }
    static JButton quiet(String s, Glyph g, ActionListener a) { return new QuietButton(s, g, a); }

    /** Only a drawing and words, with no box until the mouse is on it. */
    static class QuietButton extends JButton {
        private static final EmptyBorder SPACE = new EmptyBorder(5, 6, 5, 6), SIGN = new EmptyBorder(0, 8, 2, 8);
        private final boolean sign; // only a + or a −
        QuietButton(String s, Glyph g, ActionListener a) {
            super(s);
            setFont(font(Font.PLAIN, s.equals("+") || s.equals("−") ? 17 : 12)); setForeground(QUIET); setFocusPainted(false); setContentAreaFilled(false); setOpaque(false); setRolloverEnabled(true); sign = s.equals("+") || s.equals("−"); setBorder(sign ? SIGN : SPACE);
            if (g != null) draw(g);
            addActionListener(a);
        }
        void draw(Glyph g) { setIcon(g.icon(14, TAG)); setIconTextGap(6); }
        @Override public void updateUI() { super.updateUI(); setBorder(sign ? SIGN : SPACE); setMargin(null); }
        @Override protected void paintComponent(Graphics g) {
            if (isEnabled() && (getModel().isRollover() || getModel().isPressed())) {
                Graphics2D g2 = smooth(g.create());
                g2.setColor(getModel().isPressed() ? LINE : HOVER);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }
    static JCheckBox check(String s, boolean v) { JCheckBox c = new JCheckBox(s, v); c.setOpaque(false); c.setFont(font(Font.PLAIN, 13)); c.setForeground(NAVY); return c; }
    static final Color DOUBT = new Theme.Shade(0xFEF6D8, 0x332D17), DOUBT_LINE = new Theme.Shade(0xD9A400, 0xFACC15);
    private static void doubtful(Component c, Graphics g0) {
        Graphics2D g = smooth(g0.create());
        g.setColor(DOUBT); g.fillRoundRect(0, 0, c.getWidth() - 1, c.getHeight() - 1, 10, 10);
        g.setColor(DOUBT_LINE); g.drawRoundRect(0, 0, c.getWidth() - 1, c.getHeight() - 1, 10, 10);
        g.dispose();
    }

    /** A tick box that can be marked as one to think about first. */
    static final class DoubtBox extends JCheckBox {
        private boolean doubt;
        DoubtBox(String s) { super(s); setOpaque(false); setFont(font(Font.PLAIN, 13)); setForeground(NAVY); setBorder(new EmptyBorder(4, 5, 4, 7)); }
        void doubt(boolean on) { if (doubt != on) { doubt = on; repaint(); } }
        boolean doubted() { return doubt; }
        @Override protected void paintComponent(Graphics g) { if (doubt) doubtful(this, g); super.paintComponent(g); }
    }

    /** The reason, in the same colours. */
    static final class DoubtNote extends JLabel {
        DoubtNote() { setFont(font(Font.PLAIN, 12)); setForeground(NAVY); setBorder(new EmptyBorder(5, 10, 6, 10)); setMinimumSize(new Dimension(10, 27)); setVisible(false); }
        @Override protected void paintComponent(Graphics g) { doubtful(this, g); super.paintComponent(g); }
    }

    static JLabel label(String s) { JLabel l = plain(s); l.setFont(font(Font.BOLD, 13)); l.setForeground(NAVY); return l; }
    /** A line under a list. Pointing at it shows all of it, for when the space is short. */
    static JLabel status(String s) {
        JLabel l = muted(s);
        l.setMinimumSize(new Dimension(10, 16));
        l.addPropertyChangeListener("text", e -> l.setToolTipText(l.getText().isBlank() ? null : l.getText()));
        return l;
    }

    static JLabel muted(String s) { JLabel l = plain(s); l.setFont(font(Font.PLAIN, 12)); l.setForeground(MUTED); return l; }
    static JLabel plain(String s) { return new JLabel(s); }
    static String html(String s) { return "<html>" + s.replace("&", "&amp;").replace("<", "&lt;") + "</html>"; }
    /** Taken this way, letters that Segoe UI lacks (Japanese and so on) come from another font. */
    /** A blue i that explains something, without waiting. */
    static JComponent info(String text) {
        JLabel i = new JLabel(new InfoIcon());
        i.setToolTipText(text);
        i.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        i.addMouseListener(new java.awt.event.MouseAdapter() {
            int before;
            @Override public void mouseEntered(java.awt.event.MouseEvent e) { before = ToolTipManager.sharedInstance().getInitialDelay(); ToolTipManager.sharedInstance().setInitialDelay(80); }
            @Override public void mouseExited(java.awt.event.MouseEvent e) { ToolTipManager.sharedInstance().setInitialDelay(before); }
        });
        return i;
    }

    /** For times, so that 0:20 can't be taken for 0.20. */
    static Font clock(int style, int size) { return javax.swing.text.StyleContext.getDefaultStyleContext().getFont(Os.CLOCK, style, size); }
    static boolean time(Object v) { return v instanceof String s && s.matches("\\d+(:\\d\\d)+(\\.\\d+)?"); }
    static Font font(int style, int size) { return javax.swing.text.StyleContext.getDefaultStyleContext().getFont(Os.FONT, style, size).deriveFont((float) size); } // derived, because a change of theme replaces the original kind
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
            g.setColor(ACCENT); g.fillOval(x, y, 17, 17);
            g.setColor(ON_ACCENT); g.setFont(font(Font.BOLD, 12));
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
