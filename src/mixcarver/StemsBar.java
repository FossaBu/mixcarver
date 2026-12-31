package mixcarver;

import mixcarver.Stems.*;

import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.function.*;
import java.util.prefs.Preferences;

/** The one place for stem options. It shows, and changes, the songs that are selected in the table above it. */
final class StemsBar extends JPanel {
    /** What this needs from the window it lives in. */
    interface Host {
        JFrame frame();
        void log(String s);
        void status(String text, double f);
        BooleanSupplier cancel();
        boolean busy();
        void stemsChanged();
        void installStems();
    }

    private final Host host;
    private final Preferences prefs;
    private final JCheckBox on = Ui.check("Split into stems", false);
    final JCheckBox addBox = Ui.check("Add to list when done", false);
    private final JLabel about = Ui.muted(" ");
    private final JButton engine = Ui.quiet("…", Glyph.CHIP, e -> hardware());
    private final JComboBox<Kind> kind;
    private final JComboBox<Quality> quality;
    private final JComboBox<Stems.Format> format;
    private final JComboBox<Stems.Folders> folders;
    private final JPanel parts = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
    private List<Pick> picks = List.of();
    private boolean filling;
    private volatile Card card;
    private volatile boolean looked; // for a card
    private boolean warned;
    private volatile Speed speed;    // measured on this computer, or null
    private final JLabel time = Ui.muted("");

    StemsBar(Host host, Preferences prefs) {
        super(new GridBagLayout());
        this.host = host; this.prefs = prefs;
        kind = combo(Kind.values(), prefs.get("stemKind", "VOCALS")); // "stems" of earlier versions was whatever was shown last, not a choice
        quality = combo(Quality.values(), prefs.get("stemQuality", ""));
        format = combo(Stems.Format.values(), prefs.get("stemFormat", ""));
        folders = combo(Stems.Folders.values(), prefs.get("stemLayout", prefs.getBoolean("stemFolders", false) ? "SONG" : "ONE")); // stemFolders: the tick box of earlier versions
        Mlx.chosen = Os.MAC && prefs.getBoolean("mlx", false);
        if (System.getProperty("stems.device") == null) Stems.processorOnly = prefs.getBoolean("processorOnly", false);
        quality.setToolTipText("Splits each song several times and averages the results: High 3 times, Maximum 10. Slower, and a subtle improvement");
        engine.setToolTipText("What splits the songs. Click to check your hardware again or change it");
        on.setFont(Ui.font(Font.BOLD, 13));
        on.addActionListener(e -> { if (filling) return; set(picks, on.isSelected()); host.stemsChanged(); if (on.isSelected()) later(false); });
        kind.addActionListener(e -> { if (filling) return; prefs.put("stemKind", ((Kind) kind.getSelectedItem()).name()); fill(((Kind) kind.getSelectedItem()).parts); changed(); later(false); });
        quality.addActionListener(e -> { if (filling) return; changed(); later(true); }); format.addActionListener(e -> changed());
        Library.on = () -> prefs.getBoolean("measure", false);
        folders.setMaximumSize(new Dimension(130, 28));
        Stems.folders = (Stems.Folders) folders.getSelectedItem();
        folders.setToolTipText("<html>How stems are arranged in the Stems folder.<br><b>One folder:</b> all together, so an album stays in one place.<br><b>Folder per song:</b> each song gets its own."
                + "<br><b>Folder per stem:</b> all vocals in one, all instrumentals in another, such as \"Album - Artist (Vocals)\".</html>");
        folders.addActionListener(e -> { Stems.folders = (Stems.Folders) folders.getSelectedItem(); save(); });
        parts.setOpaque(false);
        fill(((Kind) kind.getSelectedItem()).parts);

        setBackground(new Theme.Shade(0xF7F8FA, 0x191A21));
        setBorder(new CompoundBorder(new LineBorder(Ui.LINE), new EmptyBorder(8, 10, 8, 10)));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL; c.insets = new Insets(2, 0, 2, 0);
        about.setMinimumSize(new Dimension(10, 16));
        JPanel top = new JPanel(new BorderLayout(8, 0));
        top.setOpaque(false);
        addBox.setFont(Ui.font(Font.PLAIN, 12)); addBox.setSelected(prefs.getBoolean("listStems", false)); addBox.addActionListener(e -> prefs.putBoolean("listStems", addBox.isSelected()));
        addBox.setToolTipText("<html>Adds the finished stems to <b>Files on this " + Os.PC + "</b>, so you can go on with them, such as cutting drums into loops.<br>They aren't ticked, since they are saved already.</html>");
        top.add(Ui.row(on, info(), Box.createHorizontalStrut(10), addBox), BorderLayout.WEST); top.add(about, BorderLayout.CENTER); top.add(engine, BorderLayout.EAST);
        add(top, c);
        add(Ui.row(kind, quality, Ui.muted("as"), format, Box.createHorizontalStrut(10), time, Box.createHorizontalGlue()), c);
        JPanel keep = new JPanel(new BorderLayout());
        keep.setOpaque(false);
        keep.add(Ui.muted("Keep"), BorderLayout.WEST); keep.add(parts, BorderLayout.CENTER); keep.add(folders, BorderLayout.EAST);
        add(keep, c);
        show(List.of(), 0);
        new Thread(this::look, "hardware").start();
    }

    private static final String ABOUT_STEMS = "<html><body style='width:330px;padding:6px'><b>What are stems?</b><br>The separate parts of a song, such as vocals, drums and bass, each saved as its own file. "
            + "They're handy for karaoke, remixing, or practising along without one instrument.<br><br>"
            + "<b>How does it work?</b><br>A finished song is one recording, so the parts can't simply be taken out. Demucs, a free AI model trained on a lot of music, listens to the song and works out which sounds belong to which part.<br><br>"
            + "It runs on your computer and uploads nothing. Results are usually very good, but you may hear faint traces of other instruments.</body></html>";

    private static JComponent info() {
        JLabel i = new JLabel(new Ui.InfoIcon());
        i.setToolTipText(ABOUT_STEMS);
        i.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        i.addMouseListener(new java.awt.event.MouseAdapter() { // no waiting on this one
            int before;
            @Override public void mouseEntered(java.awt.event.MouseEvent e) { before = ToolTipManager.sharedInstance().getInitialDelay(); ToolTipManager.sharedInstance().setInitialDelay(80); }
            @Override public void mouseExited(java.awt.event.MouseEvent e) { ToolTipManager.sharedInstance().setInitialDelay(before); }
        });
        return i;
    }

    private static <E extends Enum<E>> JComboBox<E> combo(E[] v, String saved) {
        JComboBox<E> b = new JComboBox<>(v);
        for (E e : v) if (e.name().equals(saved)) b.setSelectedItem(e);
        b.setFont(Ui.font(Font.PLAIN, 12));
        b.setMaximumSize(new Dimension(230, 28));
        return b;
    }

    // ------------------------------------------------------------------ options

    /** The options as they are shown now. Songs that get switched on start with these. */
    Recipe recipe() {
        Kind k = (Kind) kind.getSelectedItem();
        List<String> keep = Arrays.stream(parts.getComponents()).map(x -> (JCheckBox) x).filter(AbstractButton::isSelected).map(AbstractButton::getText).toList();
        return new Recipe(k, keep.isEmpty() ? k.parts : keep, (Quality) quality.getSelectedItem(), (Stems.Format) format.getSelectedItem());
    }

    void set(List<Pick> ps, boolean v) {
        Recipe r = recipe();
        for (Pick p : ps) { if (v && !p.on) p.recipe = r; p.on = v; }
    }

    private void fill(List<String> keep) {
        parts.removeAll();
        for (String s : ((Kind) kind.getSelectedItem()).parts) {
            JCheckBox b = Ui.check(s, keep.contains(s));
            b.setFont(Ui.font(Font.PLAIN, 12));
            b.addActionListener(e -> { if (recipe().parts().size() == ((Kind) kind.getSelectedItem()).parts.size()) fill(((Kind) kind.getSelectedItem()).parts); changed(); }); // unticking the last one means all
            parts.add(b);
        }
        parts.revalidate(); parts.repaint();
        usable();
    }

    /** True if the processor will do the work, now or once the add-on is installed. */
    private boolean slow() { return Stems.processorOnly || (Stems.installed() ? !Stems.gpu(card) : Stems.build(card).equals("cpu")); }

    /** Asks once the list has closed. A box ignores changes made while it is still telling others about the last one. */
    private void later(boolean picked) { SwingUtilities.invokeLater(() -> warn(picked)); }

    /** Says so when the chosen options would keep a processor busy for hours. Once is enough, unless the user picks such a quality again. */
    void warn(boolean picked) {
        if (!looked && !Stems.processorOnly || warned && !picked) return;
        Recipe r = recipe();
        double times = Stems.effort(r.kind(), r.quality());
        if (times < Stems.LONG || !slow()) return;
        warned = true;
        String m = "<html><body style='width:360px'><b>This can take a very long time</b><br><br>Stems run on the processor on this computer. With these options a 4-minute song takes about "
                + (speed != null ? Stems.about(speed.song(r.kind(), r.quality())) + ". At normal quality it is about " + Stems.about(speed.song(Kind.FOUR, Quality.NORMAL)) + "."
                : Stems.about(times * Stems.LAPTOP) + " on a recent laptop, and longer on an older one. At normal quality it is little more than a minute.") + "<br><br>The improvement is subtle. Normal quality is a good choice for most songs.</body></html>";
        String[] o = {"Use normal quality", "Keep " + r.quality().label.toLowerCase(Locale.ROOT)};
        if (JOptionPane.showOptionDialog(host.frame(), m, "Stems", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, o, o[0]) == 0) quality.setSelectedItem(Quality.NORMAL);
    }

    private void changed() {
        if (filling) return;
        Recipe r = recipe();
        for (Pick p : picks) if (p.on) p.recipe = r;
        save();
        times();
        host.stemsChanged();
    }

    void save() {
        prefs.put("stemLayout", ((Stems.Folders) folders.getSelectedItem()).name());
        prefs.put("stemQuality", ((Quality) quality.getSelectedItem()).name());
        prefs.put("stemFormat", ((Stems.Format) format.getSelectedItem()).name());
    }

    /** Called when the selection or the ticks change. total is how many rows the table has. */
    void show(List<Pick> ps, int total) {
        picks = ps;
        List<Pick> yes = ps.stream().filter(p -> p.on).toList();
        long kinds = yes.stream().map(p -> p.recipe).distinct().count();
        filling = true;
        try {
            on.setEnabled(!ps.isEmpty());
            on.setSelected(!ps.isEmpty() && yes.size() == ps.size());
            if (!yes.isEmpty()) {
                Recipe r = yes.get(0).recipe;
                kind.setSelectedItem(r.kind()); quality.setSelectedItem(r.quality()); format.setSelectedItem(r.format());
                fill(r.parts());
            } else usable();
            times();
            about.setText(total == 0 ? " " : ps.isEmpty() ? "Select the songs you want to split" : (total == 1 ? "" : ps.size() + " selected") + (!yes.isEmpty() && yes.size() < ps.size() ? ", " + yes.size() + " of them on" : "")
                    + (kinds > 1 ? ". They have different options; a change here applies to all of them" : ""));
            about.setToolTipText(about.getText().isBlank() ? null : about.getText());
        } finally { filling = false; }
    }

    private void usable() {
        boolean any = picks.stream().anyMatch(p -> p.on);
        for (JComponent c : List.of(kind, quality, format)) c.setEnabled(any);
        for (Component c : parts.getComponents()) c.setEnabled(any);
    }

    // ------------------------------------------------------------------ hardware

    private String runsOn() {
        if (!Stems.installed()) return "Not installed";
        return Mlx.use(card) ? card.name() + " · MLX" : Stems.gpu(card) ? card.name() : "Processor";
    }

    /** Looks for a card; slow the first time, so not on the window's own thread. */
    private void look() {
        card = Stems.card();
        looked = true;
        SwingUtilities.invokeLater(this::refresh);
    }

    void refresh() {
        speed = Stems.speed(card);
        times();
        engine.setText(Stems.installed() ? "Runs on: " + runsOn().replace("NVIDIA GeForce ", "NVIDIA ") : "Set up stems…");
    }

    /** Next to the options: how long a song takes with them. */
    private void times() {
        Speed s = speed;
        time.setMinimumSize(new Dimension(10, 16));
        time.setText(s == null ? "" : "About " + Stems.about(s.song((Kind) kind.getSelectedItem(), (Quality) quality.getSelectedItem())) + " a song");
        time.setToolTipText(s == null ? null : "A rough guide for a 4-minute song, measured on this computer. Several songs in one go are a little faster each");
    }

    /** True if another version of the add-on would suit this computer better. */
    private boolean outdated(String trouble) {
        String now = Stems.version(), fit = Stems.build(card);
        return !now.isEmpty() && !fit.equals("cpu") && (now.equals("cpu") || trouble != null && !now.equals(fit));
    }

    private void hardware() {
        if (!Stems.installed()) { if (!host.busy() && offer("Install", "Not now") == 0) host.installStems(); return; }
        JDialog d = new JDialog(host.frame(), "What splits the songs", true);
        JLabel text = new JLabel();
        text.setFont(Ui.font(Font.PLAIN, 13));
        JRadioButton auto = new JRadioButton("Automatic: the graphics " + (Os.MAC ? "chip" : "card") + " if it can, or else the processor"), cpu = new JRadioButton("Always the processor"),
                mlx = new JRadioButton("Faster engine for Apple chips, demucs-mlx (experimental)");
        mlx.setVisible(Os.MAC && Stems.gpu(card) || Os.MAC && Stems.processorOnly && card != null);
        mlx.setToolTipText("The same models, made for Apple chips by a small separate project. If it fails on a song, the standard engine takes over");
        ButtonGroup g = new ButtonGroup();
        g.add(auto); g.add(mlx); g.add(cpu);
        (Stems.processorOnly ? cpu : Mlx.chosen && Mlx.installed() ? mlx : auto).setSelected(true);
        String[] checked = {null, ""}; // problem, message of the last check
        JButton rescan = Ui.small("Check hardware again", Glyph.REFRESH, e -> { }), install = Ui.small("Install the version for this card…", Glyph.DOWN, e -> { }), close = Ui.quiet("Close", null, e -> d.dispose());
        Runnable show = () -> {
            Card c = card;
            String v = Stems.version();
            text.setText("<html><body style='width:400px'><b>Now using: " + esc(runsOn()) + "</b>" + (Os.MAC ? "<br><br>Chip: " + (c == null ? "not recognised" : esc(c.name()) + ", " + Math.round(c.memory() / 1024.0) + " GB memory") : "<br><br>Graphics card: "
                    + (c == null ? "no NVIDIA card found" : esc(c.name()) + ", " + Math.round(c.memory() / 1024.0) + " GB, driver " + String.format(Locale.ROOT, "%.2f", c.driver()))
                    + "<br>Installed version: " + (v.equals("cpu") ? "processor only" : "for NVIDIA cards (" + v + ")"))
                    + (v.isEmpty() ? "" : speed == null ? "<br><br>Press Check hardware again to see how long songs take on this computer." : guide(speed))
                    + (checked[1].isEmpty() ? "" : "<br><br>" + esc(checked[1]))
                    + (outdated(checked[0]) ? "<br><br>Another version suits this card better. It is a 2 to 3 GB download." : "") + "</body></html>");
            install.setVisible(outdated(checked[0]));
            install.setEnabled(!host.busy());
            d.pack();
        };
        Runnable pick = () -> {
            Stems.processorOnly = cpu.isSelected(); prefs.putBoolean("processorOnly", cpu.isSelected());
            Mlx.chosen = mlx.isSelected(); prefs.putBoolean("mlx", mlx.isSelected());
            refresh(); show.run();
        };
        for (JRadioButton b : List.of(auto, mlx, cpu)) {
            b.setFont(Ui.font(Font.PLAIN, 13)); b.setOpaque(false);
            b.addActionListener(e -> { if (b == mlx && !Mlx.installed()) getMlx(d, pick, () -> { (Stems.processorOnly ? cpu : auto).setSelected(true); }, List.of(auto, mlx, cpu, rescan), checked, show); else pick.run(); });
        }
        rescan.addActionListener(e -> {
            rescan.setEnabled(false); rescan.setText("Checking…");
            new Thread(() -> {
                card = Stems.card();
                String bad = null, m;
                if (card == null) m = "No " + (Os.MAC ? "Apple chip" : "NVIDIA card") + " was found, so the processor is used.";
                else if (Stems.version().equals("cpu")) m = "A card was found, but the installed version only uses the processor.";
                else {
                    try { bad = Stems.test(() -> false); } catch (InterruptedException x) { return; }
                    m = bad == null ? "Checked: the graphics " + (Os.MAC ? "chip" : "card") + " works." : "The graphics " + (Os.MAC ? "chip" : "card") + " can't be used: " + bad;
                }
                if (bad == null && !host.busy()) try {
                    SwingUtilities.invokeLater(() -> rescan.setText("Measuring speed…"));
                    Stems.measure(card, () -> !d.isDisplayable());
                } catch (java.io.IOException x) { host.log("The speed of stems couldn't be measured: " + x.getMessage()); if (Mlx.use(card)) m = "The faster engine couldn't run: " + x.getMessage(); } catch (InterruptedException x) { return; }
                String problem = bad, said = m;
                SwingUtilities.invokeLater(() -> { checked[0] = problem; checked[1] = said; rescan.setEnabled(true); rescan.setText("Check hardware again"); refresh(); show.run(); });
            }, "hardware").start();
        });
        install.addActionListener(e -> { d.dispose(); host.installStems(); });
        JCheckBox measure = Ui.check("Measure songs for the planned player app", prefs.getBoolean("measure", false));
        measure.setToolTipText("<html>Notes how the stems sound while a song is split: rhythm, notes, tone and loudness.<br>A player that is planned for later can use this to find songs that share something you like.<br>"
                + "Adds 2 to 3 seconds and about 150 KB a song. It is only kept on this computer, in " + esc(Library.DIR.toString()) + ".</html>");
        measure.addActionListener(e -> prefs.putBoolean("measure", measure.isSelected()));
        JPanel p = new JPanel();
        p.setBackground(Ui.CARD);
        p.setBorder(new EmptyBorder(16, 18, 14, 18));
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        for (JComponent c : List.of(text, auto, mlx, cpu, measure, Ui.row(rescan, install, Box.createHorizontalGlue(), close))) { if (c == mlx && !mlx.isVisible()) continue; c.setAlignmentX(0); p.add(c); p.add(Box.createVerticalStrut(8)); }
        d.setContentPane(p);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        show.run();
        d.setResizable(false);
        d.setLocationRelativeTo(host.frame());
        d.setVisible(true);
    }

    /** Fetches the second engine while its window stays open. Closing that window stops it. */
    private void getMlx(JDialog d, Runnable done, Runnable back, List<? extends JComponent> parts, String[] checked, Runnable show) {
        if (host.busy()) { back.run(); checked[1] = "Wait until the work has finished."; show.run(); return; }
        String m = "<html><body style='width:360px'>demucs-mlx runs the same Demucs models with Apple's own MLX. Its makers measured it about 2.7 times faster than the standard engine on an M4 Max.<br><br>"
                + "It is a small, separate project (MIT licence), so see it as an experiment. If it fails on a song, the standard engine takes over, and you can switch back here at any time.<br><br><b>Download: about 300 MB</b></body></html>";
        if (JOptionPane.showOptionDialog(d, m, "Faster engine", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, new String[]{"Download", "Not now"}, "Download") != 0) { back.run(); return; }
        parts.forEach(c -> c.setEnabled(false));
        new Thread(() -> {
            String bad = null;
            try { Mlx.install(s -> SwingUtilities.invokeLater(() -> { checked[1] = s; show.run(); }), () -> !d.isDisplayable()); }
            catch (java.io.IOException e) { bad = e.getMessage(); }
            catch (InterruptedException e) { return; }
            String trouble = bad;
            SwingUtilities.invokeLater(() -> {
                parts.forEach(c -> c.setEnabled(true));
                checked[1] = trouble == null ? "The faster engine is ready." : "The faster engine couldn't be set up: " + trouble;
                if (trouble != null) { host.log(checked[1]); back.run(); show.run(); } else done.run();
            });
        }, "mlx").start();
    }

    /** What to expect from the main choices. */
    private static String guide(Speed s) {
        StringBuilder b = new StringBuilder("<br><br><b>Rough times for a 4-minute song</b><table cellpadding='1'>");
        Object[][] rows = {{"4 stems, normal quality", Kind.FOUR, Quality.NORMAL}, {"4 stems, high quality", Kind.FOUR, Quality.HIGH}, {"4 stems, best model", Kind.BEST, Quality.NORMAL}, {"4 stems, maximum quality", Kind.FOUR, Quality.MAX}};
        for (Object[] r : rows) b.append("<tr><td>").append(r[0]).append("&nbsp;&nbsp;&nbsp;</td><td>").append(Stems.about(s.song((Kind) r[1], (Quality) r[2]))).append("</td></tr>");
        return b.append("</table>").toString();
    }

    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;"); }

    /** What splitting needs, before anything is downloaded. Returns the number of the button pressed, or -1. */
    int offer(String... buttons) {
        Card c = card = Stems.card();
        boolean slow = Stems.build(c).equals("cpu"), small = slow || Os.MAC;
        String m = "<html><body style='width:380px;font-family:" + Os.FONT + "'><b style='font-size:13pt'>Before you download</b><br><br>"
                + "Splitting songs into stems uses Demucs, a separate free add-on.<br><br>"
                + "<b>Download: " + (small ? "about 300 MB" : "2 to 3 GB") + "<br>Disk space: " + (small ? "about 1 GB" : "about 5 GB") + "<br>Memory: 8 GB or more recommended</b><br><br>"
                + (Os.MAC ? "" : "<b>Graphics card:</b> optional. An NVIDIA card with 2 GB or more (GTX 900 series or newer) makes it much faster. AMD and Intel cards are not used.<br><br>")
                + "<b>This computer:</b> " + esc(Stems.hardware(c)) + "<br><br>" + (Os.MAC ? "The speed is measured after the download.<br><br>" : ""
                + "<b>Time:</b> " + (slow ? "a 4-minute song took 1 minute on a recent laptop at normal quality, and 18 minutes at maximum. Older computers need longer" : "a 4-minute song took 9 seconds on an RTX 3090 at normal quality. Smaller cards need longer") + ". This computer's own speed is measured after the download.<br><br>")
                + "Saved in " + Tools.HOME.resolve("stems") + "</body></html>";
        return JOptionPane.showOptionDialog(host.frame(), m, "Stems", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, buttons, buttons[0]);
    }

    /** Before a run that includes stems. 0 = go ahead (installing first if needed), 1 = leave the stems out, anything else = stop. */
    int ready() { return Stems.installed() ? 0 : offer("Install and continue", "Continue without stems", "Cancel"); }

    // ------------------------------------------------------------------ running

    /** Runs on a working thread. Returns how many songs were split, or -1 if it went wrong. */
    int run(List<Job> jobs, boolean skip) throws InterruptedException {
        if (jobs.isEmpty()) return 0;
        try {
            if (!Stems.installed()) { host.log("Installing the stems add-on"); Stems.install(host::status, host.cancel()); }
            host.log("Splitting " + jobs.size() + (jobs.size() == 1 ? " song" : " songs") + " into stems on: " + (Stems.gpu(card) ? runsOn() : "the processor"));
            return Stems.split(jobs, skip, this::ask, host::log, host::status, host.cancel());
        } catch (java.io.IOException ex) {
            host.log("  STEMS FAILED: " + ex.getMessage());
            return -1;
        }
    }

    /** For the queue, which may run at night: nothing is asked. Stems that were made with other settings are kept, in a folder of their own. */
    void quietly(List<Job> jobs, boolean skip) throws java.io.IOException, InterruptedException {
        if (!Stems.installed()) { host.log("Installing the stems add-on"); Stems.install(host::status, host.cancel()); }
        Stems.split(jobs, skip, l -> Stems.Choice.SEPARATE, host::log, host::status, host.cancel());
    }

    /** Called on the working thread; shows the question and waits for the answer. */
    private Stems.Choice ask(List<Job> jobs) {
        StringBuilder b = new StringBuilder(jobs.size() == 1 ? "This song already has stems made with different settings:\n\n"
                : jobs.size() + " songs already have stems made with different settings:\n\n");
        for (Job j : jobs.subList(0, Math.min(6, jobs.size()))) {
            String n = j.song().getFileName().toString();
            b.append("   ").append(n.length() > 60 ? n.substring(0, 59) + "…" : n).append("   (").append(Stems.describe(Stems.clash(j))).append(" → ").append(Stems.describe(j.recipe().made())).append(")\n");
        }
        if (jobs.size() > 6) b.append("   and ").append(jobs.size() - 6).append(" more\n");
        b.append("\nReplace: the new files overwrite the old ones.\nKeep both: old and new each go in a folder named after their quality.");
        Object[] options = {"Keep both", "Replace", jobs.size() == 1 ? "Skip this song" : "Skip these songs"};
        int[] r = {JOptionPane.CLOSED_OPTION};
        try {
            SwingUtilities.invokeAndWait(() -> r[0] = JOptionPane.showOptionDialog(host.frame(), b.toString(), "Stems already exist",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]));
        } catch (Exception e) { host.log("Couldn't ask about the existing stems, so they were kept."); }
        return r[0] == 0 ? Stems.Choice.SEPARATE : r[0] == 1 ? Stems.Choice.REPLACE : Stems.Choice.SKIP;
    }
}
