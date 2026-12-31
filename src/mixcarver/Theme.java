package mixcarver;

import javax.swing.*;
import javax.swing.border.*;
import javax.swing.plaf.*;
import javax.swing.plaf.basic.*;
import javax.swing.plaf.metal.*;
import java.awt.*;
import java.awt.geom.*;
import java.util.prefs.Preferences;

/** The light and the dark look. Light is the normal Windows one, which can't be made dark, so dark is drawn here. A Mac gets the drawn look for both. */
public final class Theme {
    private Theme() { }

    private static volatile boolean dark;
    static boolean dark() { return dark; }

    /** A colour with a light and a dark version. Everything that uses it follows a change by itself. */
    static final class Shade extends Color {
        private final int night;
        Shade(int light, int night) { super(light); this.night = 0xFF000000 | night; }
        @Override public int getRGB() { return dark ? night : super.getRGB(); }
    }

    static Preferences prefs() { return Preferences.userRoot().node(System.getProperty("mixcarver.settings", "mixcarver")); }

    static boolean chosen() { return prefs().getBoolean("dark", false); }

    /** Before the first window is made. */
    static void start() {
        dark = chosen();
        look();
    }

    private static void look() {
        try { UIManager.setLookAndFeel(dark || Os.MAC ? new Night() : (LookAndFeel) Class.forName(UIManager.getSystemLookAndFeelClassName()).getDeclaredConstructor().newInstance()); }
        catch (Exception e) {
            try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception ignored) { }
        }
    }

    static void set(boolean on) {
        if (dark == on) return;
        dark = on;
        prefs().putBoolean("dark", on);
        look();
        for (Window w : Window.getWindows()) { SwingUtilities.updateComponentTreeUI(w); w.repaint(); }
    }

    static JButton button() {
        Icon sun = Glyph.SUN.icon(14, Ui.TAG), moon = Glyph.MOON.icon(14, Ui.TAG);
        return new Ui.QuietButton("", Glyph.SUN, e -> set(!dark)) {
            @Override public String getText() { return dark ? "Light theme" : "Dark theme"; }
            @Override public Icon getIcon() { return dark ? sun : moon; }
        };
    }

    /** Things that are not part of a window, such as menus and table cells, take on the look when they are used. */
    static <C extends JComponent> C fresh(C c) {
        if (c.getClientProperty("theme") != (Object) UIManager.getLookAndFeel()) {
            SwingUtilities.updateComponentTreeUI(c);
            c.putClientProperty("theme", UIManager.getLookAndFeel());
        }
        return c;
    }

    static final class Menu extends JPopupMenu {
        @Override public void show(Component c, int x, int y) { fresh(this); super.show(c, x, y); }
    }

    // ------------------------------------------------------------------ the dark look

    /** Light and dark again, in the kind that a look needs. The light ones are only seen on a Mac. */
    private static final class Tone extends ColorUIResource {
        private final int night;
        Tone(int light, int night) { super(light); this.night = 0xFF000000 | night; }
        @Override public int getRGB() { return dark ? night : super.getRGB(); }
    }
    private static final ColorUIResource BACK = new Tone(0xFFFFFF, 0x1E1F27), FIELD = new Tone(0xFFFFFF, 0x17181F), EDGE = new Tone(0xC9CAD6, 0x3A3C48), BUTTON = new Tone(0xF3F3F7, 0x2B2D38),
            HOT = new Tone(0xE6E7EF, 0x383B49), DOWN = new Tone(0xD9DBE5, 0x23252E), TEXT = new Tone(0x1B1B2F, 0xE8E9F0), DIM = new Tone(0x9698A8, 0x74778A), BLUE = new Tone(0x2F62E6, 0x3F72F2), PICK = new Tone(0xD5E0FF, 0x2A3F73), THUMB = new Tone(0xC3C5D1, 0x4A4D5C);

    public static final class Night extends MetalLookAndFeel {
        Night() {
            setCurrentTheme(new DefaultMetalTheme() {
                private final FontUIResource font = new FontUIResource(Ui.font(Font.PLAIN, 12));
                @Override public String getName() { return "Night"; }
                @Override protected ColorUIResource getPrimary1() { return BLUE; }
                @Override protected ColorUIResource getPrimary2() { return PICK; }
                @Override protected ColorUIResource getPrimary3() { return PICK; }
                @Override protected ColorUIResource getSecondary1() { return EDGE; }
                @Override protected ColorUIResource getSecondary2() { return EDGE; }
                @Override protected ColorUIResource getSecondary3() { return BACK; }
                @Override protected ColorUIResource getWhite() { return FIELD; }
                @Override protected ColorUIResource getBlack() { return TEXT; }
                @Override public FontUIResource getControlTextFont() { return font; }
                @Override public FontUIResource getSystemTextFont() { return font; }
                @Override public FontUIResource getUserTextFont() { return font; }
                @Override public FontUIResource getMenuTextFont() { return font; }
                @Override public FontUIResource getWindowTitleFont() { return font; }
                @Override public FontUIResource getSubTextFont() { return font; }
            });
        }
        @Override public String getName() { return "Night"; }
        @Override public String getID() { return "Night"; }

        @Override public UIDefaults getDefaults() {
            UIDefaults d = super.getDefaults();
            Border line = new BorderUIResource(new LineBorder(EDGE));
            Object[] all = {"ButtonUI", ButtonUI.class.getName(), "ComboBoxUI", ComboUI.class.getName(), "ScrollBarUI", ScrollUI.class.getName(), "SpinnerUI", SpinUI.class.getName(),
                "ProgressBarUI", BasicProgressBarUI.class.getName(), "ToolTipUI", BasicToolTipUI.class.getName(),
                "Button.border", new BorderUIResource(new EmptyBorder(5, 14, 5, 14)), "Button.background", BUTTON, "Button.foreground", TEXT, "Button.disabledText", DIM, "Button.rollover", true,
                "CheckBox.icon", new Mark(false), "RadioButton.icon", new Mark(true), "CheckBox.disabledText", DIM, "RadioButton.disabledText", DIM, "Label.disabledForeground", DIM,
                "CheckBox.foreground", TEXT, "RadioButton.foreground", TEXT, "Label.foreground", TEXT, "CheckBox.focus", new ColorUIResource(BACK), "RadioButton.focus", new ColorUIResource(BACK),
                "ComboBox.background", BUTTON, "ComboBox.foreground", TEXT, "ComboBox.disabledBackground", BACK, "ComboBox.disabledForeground", DIM, "ComboBox.border", line, "ComboBox.squareButton", false,
                "ComboBox.selectionBackground", PICK, "ComboBox.selectionForeground", TEXT,
                "TextField.background", FIELD, "TextField.foreground", TEXT, "TextField.inactiveForeground", DIM, "TextField.inactiveBackground", BACK, "TextField.disabledBackground", BACK, "TextField.border", line, "TextField.caretForeground", TEXT,
                "FormattedTextField.background", FIELD, "FormattedTextField.foreground", TEXT, "FormattedTextField.caretForeground", TEXT, "FormattedTextField.border", new BorderUIResource(new EmptyBorder(1, 5, 1, 5)),
                "TextArea.background", FIELD, "TextArea.foreground", TEXT, "TextArea.caretForeground", TEXT, "Spinner.border", line,
                "ScrollBar.background", BACK, "ScrollBar.track", BACK, "ScrollBar.thumb", EDGE, "ScrollBar.width", 12,
                "ProgressBar.background", FIELD, "ProgressBar.foreground", BLUE, "ProgressBar.border", line,
                "ToolTip.background", BUTTON, "ToolTip.foreground", TEXT, "ToolTip.border", new BorderUIResource(new CompoundBorder(new LineBorder(EDGE), new EmptyBorder(3, 6, 3, 6))),
                "PopupMenu.background", BUTTON, "PopupMenu.border", line, "MenuItem.background", BUTTON, "MenuItem.foreground", TEXT, "MenuItem.disabledForeground", DIM,
                "MenuItem.selectionBackground", PICK, "MenuItem.selectionForeground", TEXT, "MenuItem.border", new BorderUIResource(new EmptyBorder(4, 4, 4, 12)), "MenuItem.borderPainted", true,
                "Separator.foreground", EDGE, "Separator.background", BUTTON, "Table.background", BACK, "Table.focusCellHighlightBorder", new BorderUIResource(new EmptyBorder(0, 0, 0, 0)),
                "OptionPane.background", BACK, "OptionPane.messageForeground", TEXT, "Panel.background", BACK, "ScrollPane.border", line, "SplitPane.background", BACK, "SplitPaneUI", BasicSplitPaneUI.class.getName(), "SplitPane.border", new BorderUIResource(new EmptyBorder(0, 0, 0, 0)), "SplitPaneDivider.border", new BorderUIResource(new EmptyBorder(0, 0, 0, 0))};
            d.putDefaults(all);
            Os.keys(d);
            return d;
        }
    }

    private static Graphics2D smooth(Graphics g) { return Ui.smooth(g.create()); }

    public static final class ButtonUI extends BasicButtonUI {
        public static ComponentUI createUI(JComponent c) { return new ButtonUI(); }
        @Override protected void installDefaults(AbstractButton b) { super.installDefaults(b); b.setRolloverEnabled(true); if (b.getBorder() instanceof UIResource) b.setOpaque(false); }
        @Override public void paint(Graphics g0, JComponent c) {
            AbstractButton b = (AbstractButton) c;
            if (b.isContentAreaFilled()) {
                Graphics2D g = smooth(g0);
                ButtonModel m = b.getModel();
                g.setColor(!m.isEnabled() ? BACK : m.isPressed() && m.isArmed() ? DOWN : m.isRollover() ? HOT : BUTTON);
                g.fillRoundRect(0, 0, c.getWidth() - 1, c.getHeight() - 1, 6, 6);
                g.setColor(b.isFocusOwner() && b.isFocusPainted() ? BLUE : EDGE);
                g.drawRoundRect(0, 0, c.getWidth() - 1, c.getHeight() - 1, 6, 6);
                g.dispose();
            }
            super.paint(g0, c);
        }
        @Override protected void paintButtonPressed(Graphics g, AbstractButton b) { }
        @Override protected void paintFocus(Graphics g, AbstractButton b, Rectangle v, Rectangle t, Rectangle i) { }
        @Override protected void paintText(Graphics g, AbstractButton b, Rectangle r, String s) {
            g.setColor(b.getModel().isEnabled() ? b.getForeground() : DIM);
            BasicGraphicsUtils.drawStringUnderlineCharAt(b, (Graphics2D) g, s, b.getDisplayedMnemonicIndex(), r.x, r.y + g.getFontMetrics().getAscent());
        }
    }

    /** A button that shows a small arrow. */
    private static final class Arrow extends JButton {
        private final boolean up;
        Arrow(boolean up, int h) { this.up = up; setPreferredSize(new Dimension(18, h)); setFocusable(false); setBorder(new EmptyBorder(0, 0, 0, 0)); }
        @Override public void paint(Graphics g0) {
            Graphics2D g = smooth(g0);
            g.setColor(isEnabled() && getModel().isRollover() ? HOT : BUTTON); g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(isEnabled() ? TEXT : DIM); g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double x = getWidth() / 2.0, y = getHeight() / 2.0, d = up ? -1.8 : 1.8;
            Path2D p = new Path2D.Double();
            p.moveTo(x - 3.6, y - d); p.lineTo(x, y + d); p.lineTo(x + 3.6, y - d);
            g.draw(p);
            g.dispose();
        }
    }

    public static final class ComboUI extends BasicComboBoxUI {
        public static ComponentUI createUI(JComponent c) { return new ComboUI(); }
        @Override protected JButton createArrowButton() { return new Arrow(false, 20); }
        @Override public void paintCurrentValueBackground(Graphics g, Rectangle r, boolean focus) { g.setColor(comboBox.isEnabled() ? BUTTON : BACK); g.fillRect(r.x, r.y, r.width, r.height); }
        @Override public void paintCurrentValue(Graphics g, Rectangle r, boolean focus) { super.paintCurrentValue(g, new Rectangle(r.x + 4, r.y, r.width - 4, r.height), false); }
        @Override protected void configureEditor() { super.configureEditor(); if (editor instanceof JTextField f) f.setBorder(new BorderUIResource(new EmptyBorder(0, 5, 0, 5))); }
        @Override protected Dimension getDefaultSize() { Dimension d = super.getDefaultSize(); return new Dimension(d.width + 6, Math.max(d.height, 20)); }
        @Override public Dimension getMinimumSize(JComponent c) { Dimension d = super.getMinimumSize(c); return new Dimension(d.width + 6, Math.max(d.height, 24)); }
    }

    public static final class SpinUI extends BasicSpinnerUI {
        public static ComponentUI createUI(JComponent c) { return new SpinUI(); }
        private Component arrow(boolean up) {
            Arrow a = new Arrow(up, 11);
            a.setName(up ? "Spinner.nextButton" : "Spinner.previousButton");
            if (up) installNextButtonListeners(a); else installPreviousButtonListeners(a);
            return a;
        }
        @Override protected Component createNextButton() { return arrow(true); }
        @Override protected Component createPreviousButton() { return arrow(false); }
    }

    public static final class ScrollUI extends BasicScrollBarUI {
        public static ComponentUI createUI(JComponent c) { return new ScrollUI(); }
        private static JButton none() { JButton b = new JButton(); b.setPreferredSize(new Dimension()); b.setMinimumSize(new Dimension()); b.setMaximumSize(new Dimension()); return b; }
        @Override protected JButton createDecreaseButton(int o) { return none(); }
        @Override protected JButton createIncreaseButton(int o) { return none(); }
        @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) { g.setColor(BACK); g.fillRect(r.x, r.y, r.width, r.height); }
        @Override protected void paintThumb(Graphics g0, JComponent c, Rectangle r) {
            Graphics2D g = smooth(g0);
            g.setColor(isDragging || isThumbRollover() ? DIM : THUMB);
            g.fillRoundRect(r.x + 3, r.y + 3, r.width - 6, r.height - 6, 6, 6);
            g.dispose();
        }
    }

    /** Check box and radio button. */
    private record Mark(boolean round) implements Icon, UIResource {
        public int getIconWidth() { return 15; }
        public int getIconHeight() { return 15; }
        public void paintIcon(Component c, Graphics g0, int x, int y) {
            ButtonModel m = ((AbstractButton) c).getModel();
            Graphics2D g = smooth(g0);
            boolean on = m.isSelected(), use = m.isEnabled();
            int arc = round ? 14 : 5;
            g.setColor(on ? use ? BLUE : EDGE : use ? FIELD : BACK); g.fillRoundRect(x, y, 14, 14, arc, arc);
            g.setColor(on && use ? BLUE : use ? DIM : EDGE); g.drawRoundRect(x, y, 14, 14, arc, arc);
            if (on) {
                g.setColor(use ? Color.WHITE : DIM);
                if (round) g.fillOval(x + 4, y + 4, 7, 7);
                else { g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); Path2D p = new Path2D.Double(); p.moveTo(x + 3.8, y + 7.6); p.lineTo(x + 6.2, y + 10); p.lineTo(x + 10.6, y + 4.8); g.draw(p); }
            }
            g.dispose();
        }
    }
}
