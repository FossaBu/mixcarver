package mixcarver;

import java.awt.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.*;

/** The window with the plugins: add one, switch it off, or remove it. */
final class PluginBox extends JDialog {
    private static final int W = 520;
    private final App app;
    final JPanel list = new JPanel();
    final JLabel note = Ui.muted(" ");

    PluginBox(App app) {
        super(app.frame, "Plugins", true);
        this.app = app;
        JPanel root = new JPanel(new BorderLayout(0, 12)), end = new JPanel(new BorderLayout(0, 8));
        root.setBackground(Ui.CARD); root.setBorder(new EmptyBorder(16, 18, 14, 18)); end.setOpaque(false);
        root.add(text("A plugin teaches Mixcarver to read one more site, such as a radio station with past shows. It is a single " + Plugin.ENDING + " file. You can also drop it on the main window.", W), BorderLayout.NORTH);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS)); list.setBackground(Ui.CARD);
        JPanel hold = new JPanel(new BorderLayout()); hold.setBackground(Ui.CARD); hold.add(list, BorderLayout.NORTH);
        JScrollPane s = Ui.scroll(hold);
        s.setPreferredSize(new Dimension(W + 30, 300));
        root.add(s, BorderLayout.CENTER);
        note.setMinimumSize(new Dimension(10, 16));
        end.add(note, BorderLayout.NORTH);
        end.add(Ui.row(Ui.small("Add plugin…", Glyph.PLUS, e -> pick()), Ui.quiet("How to make one", Glyph.OPEN, e -> app.web("https://github.com/FossaBu/mixcarver/blob/main/PLUGINS.md")), Box.createHorizontalGlue(), Ui.quiet("Close", Glyph.CROSS, e -> dispose())), BorderLayout.SOUTH);
        root.add(end, BorderLayout.SOUTH);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setContentPane(root);
        fill();
        pack();
        setMinimumSize(new Dimension(420, 300));
        setLocationRelativeTo(app.frame);
    }

    static JLabel text(String s, int w) { JLabel l = new JLabel("<html><body style='width:" + w * 3 / 4 + "px'>" + esc(s) + "</body></html>"); l.setFont(Ui.font(Font.PLAIN, 13)); return l; }
    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace("\n", "<br>"); }

    void fill() {
        list.removeAll();
        for (Plugin p : Plugins.all()) {
            JCheckBox on = Ui.check("On", Plugins.on(p));
            on.setToolTipText("Switched off it stays here, but its links can't be opened");
            on.addActionListener(e -> {
                if (on.isSelected() && !p.beyond(Plugins.agreed(p.id)).isEmpty()) { if (ask(this, p)) act(() -> Plugins.add(p)); }
                else act(() -> Plugins.on(p, on.isSelected()));
                done("");
            });
            JLabel name = Ui.label(p.name), more = Ui.muted((p.version.isEmpty() ? "" : "Version " + p.version) + (p.by.isEmpty() ? "" : (p.version.isEmpty() ? "By " : " by ") + p.by));
            List<Plugin> rivals = Plugins.on(p) ? Plugins.rivals(p) : List.of();
            row(name, more, (p.about.isEmpty() ? "" : p.about + "\n") + "Reaches " + String.join(", ", p.sites) + "."
                    + (rivals.isEmpty() ? "" : "\nOpens some of the same links as " + String.join(", ", rivals.stream().map(x -> x.name).toList()) + ". Switch one of them off to choose which one is used."),
                    on, Ui.quiet("Remove", Glyph.BIN, e -> {
                        if (JOptionPane.showConfirmDialog(this, "Remove the plugin for " + p.name + "? Files you saved with it stay.", "Remove plugin", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
                        act(() -> Plugins.remove(p.id));
                        done(p.name + " was removed.");
                    }));
        }
        Plugins.broken().forEach((file, why) -> row(Ui.label(file), Ui.muted("Can't be used"), why, null, Ui.quiet("Remove", Glyph.BIN, e -> { act(() -> Plugins.removeBroken(file)); done(""); })));
        if (list.getComponentCount() == 0) { JLabel l = Ui.muted("No plugins yet."); l.setBorder(new EmptyBorder(14, 12, 14, 12)); list.add(l); }
        list.revalidate(); list.repaint();
    }

    private void row(JLabel name, JLabel more, String about, JComponent on, JComponent remove) {
        JPanel r = new JPanel(new BorderLayout(10, 4));
        r.setBackground(Ui.CARD);
        r.setBorder(new CompoundBorder(new MatteBorder(0, 0, 1, 0, Ui.LINE), new EmptyBorder(8, 12, 10, 8)));
        r.add(on == null ? Ui.row(name, Box.createHorizontalStrut(4), more, Box.createHorizontalGlue(), remove) : Ui.row(name, Box.createHorizontalStrut(4), more, Box.createHorizontalGlue(), on, remove), BorderLayout.NORTH);
        r.add(text(about, W - 40), BorderLayout.CENTER);
        r.setAlignmentX(0);
        list.add(r);
    }

    private interface Act { void run() throws IOException; }
    private void act(Act a) { try { a.run(); note.setText(" "); } catch (IOException e) { note.setText("That didn't work: " + e.getMessage()); } }
    private void done(String s) { if (!s.isEmpty() && note.getText().isBlank()) note.setText(s); app.pluginsChanged(); fill(); }

    private void pick() {
        List<Path> p = Picker.files(app.frame, "Add a plugin", Theme.prefs().get("pluginDir", Paths.get(System.getProperty("user.home"), "Downloads").toString()), true, "Mixcarver plugins", List.of(Plugin.ENDING.substring(1)));
        if (p.isEmpty()) return;
        Theme.prefs().put("pluginDir", p.get(0).getParent().toString());
        String said = add(this, p);
        note.setText(said.isEmpty() ? " " : said);
        app.pluginsChanged(); fill();
    }

    /** Adds these files, after asking about each. Returns what to say about it. */
    static String add(Component on, List<Path> files) {
        List<String> said = new ArrayList<>();
        for (Path f : files) try {
            Plugin p = Plugin.read(f), old = Plugins.get(p.id);
            if (!Plugins.usable()) throw new IOException("Plugins can't be kept here.");
            if (old != null && old.code.equals(p.code) && Plugins.on(old)) { said.add(p.name + " is already added."); continue; }
            if (!ask(on, p)) continue;
            Plugins.add(p);
            said.add(p.name + (old == null ? " was added." : " was updated."));
        } catch (IOException e) {
            JOptionPane.showMessageDialog(on, text(f.getFileName() + "\n\n" + (e instanceof NoSuchFileException ? "The file isn't there any more." : e.getMessage()), 360), "This plugin can't be added", JOptionPane.WARNING_MESSAGE);
        }
        return String.join(" ", said);
    }

    /** What the user agrees to. */
    private static boolean ask(Component on, Plugin p) {
        Plugin old = Plugins.get(p.id);
        boolean update = old != null && old != p;
        List<String> more = p.beyond(Plugins.agreed(p.id));
        Object[] choices = {update ? "Update" : "Add", "Cancel"};
        return JOptionPane.showOptionDialog(on, text(question(p, old, update, more), 400), (update ? "Update " : "Add ") + p.name + "?", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[0]) == 0;
    }

    static String question(Plugin p, Plugin old, boolean update, List<String> more) {
        String s = p.name + (p.version.isEmpty() ? "" : " " + p.version) + (p.by.isEmpty() ? "" : " by " + p.by);
        if (update) s += "\nReplaces " + (old.name.equals(p.name) ? "" : old.name + " ") + (old.version.isEmpty() ? "the one you have" : "version " + old.version) + ".";
        if (!p.about.isEmpty()) s += "\n\n" + p.about;
        boolean fresh = update && !more.isEmpty();
        s += "\n\n" + (fresh ? "It now also wants to reach:" : "It can only reach:");
        for (String x : fresh ? more : p.sites) s += "\n•  " + x;
        List<Plugin> rivals = Plugins.rivals(p);
        if (!rivals.isEmpty()) s += "\n\nIt opens some of the same links as " + String.join(", ", rivals.stream().map(x -> x.name).toList()) + ", which you already have.";
        return s + "\n\nIt can't see your files or run programs. Add it only if you trust where you got it.";
    }
}
