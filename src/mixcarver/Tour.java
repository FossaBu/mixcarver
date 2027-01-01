package mixcarver;

import mixcarver.Lesson.Part;

import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.List;

/**
 * Offers the tutorial, and starts it. The tutorial runs in a second window of the app, with a list, settings and a queue of its own,
 * so nothing in it can touch what the user has here. Until it ends, this window waits out of sight.
 */
final class Tour {
    private final App app;
    final JPanel bar = new JPanel(new BorderLayout()); // above the lists, at the very first start
    Lesson lesson;                                     // while it runs
    JDialog menu;
    Tips tips;
    private boolean starting;

    Tour(App app) { this.app = app; bar.setOpaque(false); bar.setBorder(new EmptyBorder(10, 12, 0, 12)); bar.setVisible(false); }

    /** Called when the app has started. Offers it once. */
    void open() {
        boolean test = System.getProperty("mixcarver.settings") != null && !Boolean.getBoolean("mixcarver.tour");
        if (test) return;
        tips = new Tips(app);
        if (app.prefs.getBoolean("tourAsked", false)) return;
        app.prefs.putBoolean("tourAsked", true);
        JButton go = new Ui.MainButton("Start the tutorial", 12, 6, 12), no = Ui.quiet("Not now", null, e -> hide());
        go.addActionListener(e -> choose());
        no.setToolTipText("The Tutorial button at the top starts it at any time");
        card(Ui.row(Ui.label("New to Mixcarver?"), Ui.muted("Cut a mix, split a beat, make drum loops and use the queue, with practice songs."), Box.createHorizontalGlue(), go, no));
    }

    /** Shows something above the lists. */
    void card(JComponent in) {
        JPanel card = new JPanel(new BorderLayout(10, 0));
        card.setBackground(Ui.CARD); card.setBorder(new CompoundBorder(new LineBorder(Ring.MARK, 1, true), new EmptyBorder(5, 14, 5, 8)));
        card.add(in, BorderLayout.CENTER);
        bar.removeAll(); bar.add(card); bar.setVisible(true); app.frame.validate(); bar.repaint();
    }

    void hide() { bar.setVisible(false); bar.removeAll(); app.frame.validate(); }

    private Set<Part> done() {
        Set<Part> s = EnumSet.noneOf(Part.class);
        String d = "," + app.prefs.get("tourDone", "") + ",";
        for (Part p : Part.values()) if (d.contains("," + p.name() + ",")) s.add(p);
        return s;
    }
    void done(Part p) { Set<Part> s = done(); s.add(p); app.prefs.put("tourDone", String.join(",", s.stream().map(Enum::name).toList())); }

    /** Asks where to begin. */
    void choose() {
        if (lesson != null || starting) return;
        if (app.busy()) { JOptionPane.showMessageDialog(app.frame, "Wait until the work at the bottom has finished, then start the tutorial.", "Tutorial", JOptionPane.INFORMATION_MESSAGE); return; }
        if (!Tools.missing().isEmpty()) { app.installEngine(Tools.NAMES, this::choose); return; }
        JDialog d = menu = new JDialog(app.frame, "Tutorial", true);
        JPanel p = new JPanel();
        p.setBackground(Ui.CARD); p.setBorder(new EmptyBorder(18, 20, 16, 20)); p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        JLabel head = Ui.label("Learn it by doing"), text = Ui.plain("<html><body style='width:330px'>Two practice songs, and a blue border around what to press next. It runs in a window of its own, so your list, settings and queue stay as they are. You can end it at any point.</body></html>");
        head.setFont(Ui.font(Font.BOLD, 16)); text.setForeground(Ui.NAVY); text.setFont(Ui.font(Font.PLAIN, 13));
        JButton all = new Ui.MainButton("Start from the beginning");
        all.addActionListener(e -> { d.dispose(); start(Part.CUT); });
        JButton no = Ui.quiet("Cancel", null, e -> d.dispose());
        List<JComponent> l = new ArrayList<>(List.of(head, text, all, Ui.muted("Or begin with one part:")));
        Set<Part> done = done();
        for (Part x : Part.values()) {
            JButton b = Ui.small(x.ordinal() + 1 + ".  " + x.label, null, e -> { d.dispose(); start(x); });
            b.setHorizontalAlignment(SwingConstants.LEFT);
            l.add(Ui.row(b, done.contains(x) ? check("Done") : Ui.muted(x.about), Box.createHorizontalGlue()));
        }
        JCheckBox now = Ui.check("Show a tip now and then", tips != null && tips.on());
        now.addActionListener(e -> { if (tips == null) tips = new Tips(app); tips.set(now.isSelected()); });
        l.add(Ui.row(now, Box.createHorizontalGlue(), no));
        for (JComponent c : l) { c.setAlignmentX(0); p.add(c); p.add(Box.createVerticalStrut(c == head ? 6 : c == text || c == all ? 14 : 8)); }
        d.setContentPane(p);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.getRootPane().setDefaultButton(all);
        d.pack(); d.setResizable(false); d.setLocationRelativeTo(app.frame);
        d.setVisible(true);
    }
    private static JLabel check(String s) { JLabel l = Ui.muted(s); l.setIcon(Glyph.CHECK.icon(13, Ui.TAG)); return l; }

    /** Gets everything ready in the background, and then opens the window for it. */
    void start(Part from) {
        if (lesson != null || starting || app.busy()) return;
        starting = true;
        hide();
        app.progressLabel.setText("Getting the practice songs ready…"); app.progress.setIndeterminate(true);
        Path out = folder();
        app.pool.submit(() -> {
            String bad = null;
            try { Practice.make(); Lesson.prepare(from, out); } catch (Exception e) { bad = e.getMessage() == null ? e.toString() : e.getMessage(); }
            String b = bad;
            SwingUtilities.invokeLater(() -> {
                starting = false;
                app.progress.setIndeterminate(false); app.progress.setValue(0); app.progressLabel.setText(b == null ? "Ready." : "The tutorial couldn't start: " + b);
                if (b != null) { app.log("The tutorial couldn't start: " + b); return; }
                if (app.busy()) return; // a phone was quicker
                try { lesson = new Lesson(app, from, out, this::ended); } catch (IOException | RuntimeException e) { app.log("The tutorial couldn't start: " + e); return; }
                lesson.open();
                app.frame.setVisible(false);
            });
        });
    }

    private void ended() {
        lesson = null;
        app.frame.setVisible(true); app.frame.toFront();
        Os.quit(app::close);
    }

    /** A new folder each time, next to where the user saves, so that nothing is replaced. */
    private Path folder() {
        Path in;
        try { in = Path.of(app.prefs.get("outDir", Path.of(System.getProperty("user.home"), "Music", "Mixcarver").toString())); } catch (InvalidPathException e) { in = Path.of(System.getProperty("user.home"), "Music", "Mixcarver"); }
        for (int i = 1; ; i++) { Path p = in.resolve("Mixcarver tutorial" + (i == 1 ? "" : " " + i)); if (!Files.exists(p)) return p; }
    }
}
