package mixcarver;

import mixcarver.Model.*;

import javax.swing.*;
import javax.swing.border.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.List;

/** Cutting by ear: plays a mix, shows its sound as a picture, and lets the user mark where each track starts. */
final class Cutter extends JDialog {
    static final int PER_SECOND = 100;     // loudness values kept for each second
    static final double CLOSE = 0.5;       // two cuts are never nearer than this
    static final double[] ZOOM = {2, 5, 10, 20, 30, 60, 120, 300, 600}; // seconds in the close-up
    static final double[] SPEEDS = {0.5, 0.75, 1, 1.25, 1.5, 2, 3, 4};

    /** A cut while it is being edited. The track it came from keeps its cover and stem choices. */
    static final class Row {
        final Mark from; double start, fadeIn, fadeOut; String artist, title;
        int listed = -1; // which song of the tracklist it is
        Row(Mark from, double start, String artist, String title) { if (from != null) { fadeIn = from.fadeIn; fadeOut = from.fadeOut; } this.from = from; this.start = start; this.artist = artist; this.title = title; }
    }

    final List<Row> rows = new ArrayList<>();
    final Rows model = new Rows();
    final JTable table = new JTable(model);
    final List<String> names;              // the tracklist, to name the cuts after
    final JList<String> songs;
    final Player player;
    private static final Icon PLAY = Glyph.PLAY.icon(14, null), PAUSE = Glyph.PAUSE.icon(14, null);
    final JButton playBtn = Ui.small("Play", Glyph.PLAY, e -> toggle()), cutBtn = new Ui.MainButton("Cut here");
    final JLabel time = Ui.label("0:00"), note = Ui.muted(" ");
    final Strip whole = new Strip(false), close = new Strip(true);
    final JComboBox<String> speedBox = new JComboBox<>(Arrays.stream(SPEEDS).mapToObj(s -> Timestamps.plain(s) + "×").toArray(String[]::new));
    private static boolean chatShown = true; // kept until the app is closed
    final JCheckBox chatBox = Ui.check("Comments", chatShown);
    private List<Comments.Note> chat = List.of();
    final JLabel zoomed = Ui.muted("");
    private final JButton in = Ui.quiet("+", null, e -> zoom(-1)), out = Ui.quiet("−", null, e -> zoom(1));
    private int zoom = 3; // 20 seconds for every song, whatever the last one was looked at with
    final Item item;
    private final Path file;
    private final String ffmpeg;
    private final javax.swing.Timer tick;
    private volatile byte[] loud = new byte[0];
    private volatile int known;            // how much of the picture is ready
    private volatile Process reader;
    private Thread reading;
    private volatile Path soundDir;
    private volatile Path sound;           // a plain copy of the sound, for dragging the line. Gone when the window closes
    private volatile boolean silent;       // there was no room for that copy
    private Scrub scrub;                   // while the line is being dragged
    private boolean resume;                // whether it was playing before that
    private boolean dragging;              // the line was moved, not just tapped
    private Row only;                      // the one track that is playing, or null when it plays on through the cuts
    final JButton fadeBtn = Ui.quiet("Play fade out", Glyph.PLAY, e -> hearFade());
    private volatile boolean shut;
    private double length;
    private boolean edited;
    private Row dragged;
    private List<Mark> result;
    final JCheckBox inBox = Ui.check("Fade in", false), outBox = Ui.check("Fade out", false);
    final JSpinner inTime = seconds("fadeIn"), outTime = seconds("fadeOut");
    final JCheckBox everyBox = Ui.check("Same for every track", false);
    private boolean filling;
    private volatile double[][] fades = {}; // start, end, fade in, fade out of the tracks that have any

    Cutter(Frame owner, Item it, Path file, List<Mark> marks) {
        super(owner, "Listen and cut", true);
        item = it; this.file = file; length = it.duration;
        ffmpeg = String.valueOf(Tools.find("ffmpeg"));
        for (Mark m : marks) rows.add(new Row(m, m.start, m.artist, m.title));
        if (rows.isEmpty()) rows.add(new Row(null, 0, it.by(), "Track 1"));
        names = it.tracklist;
        if (marks.isEmpty()) Tracklist.next(rows, rows.get(0), names, it.by()); else Tracklist.match(rows, names);
        songs = new JList<>(names.toArray(String[]::new));
        player = new Player(ffmpeg, file, () -> SwingUtilities.invokeLater(() -> { if (!player().playing()) only = null; refresh(); }), m -> SwingUtilities.invokeLater(() -> note.setText(m)));

        JLabel name = Ui.label(it.file == null ? it.rawTitle : it.file.getFileName().toString());
        name.setMinimumSize(new Dimension(10, 20));
        cutBtn.setIcon(Glyph.CUT.icon(16, null)); cutBtn.setIconTextGap(8);
        cutBtn.addActionListener(e -> cut());
        cutBtn.setToolTipText("A new track starts where the line is now. You can also press M");
        JButton back = Ui.small("− 5 s", null, e -> move(-5)), on = Ui.small("+ 5 s", null, e -> move(5)), del = Ui.quiet("Remove", Glyph.BIN, e -> remove()),
                less = Ui.quiet("− 0.1 s", null, e -> nudge(-0.1)), more = Ui.quiet("+ 0.1 s", null, e -> nudge(0.1)), hear = Ui.quiet("Play track", Glyph.PLAY, e -> hear()),
                ok = Ui.small("Use these cuts", Glyph.CHECK, e -> accept()), no = Ui.quiet("Cancel", null, e -> cancel());
        del.setToolTipText("Remove the selected cuts (their sound joins the track before)");
        hear.setToolTipText("Play the selected track from its start, and stop at the next cut"); fadeBtn.setToolTipText("Play the selected track from 2 seconds before it fades out, and stop where it ends"); playBtn.setToolTipText("Play on from the line, through all the cuts"); less.setToolTipText("Move the selected cut a little earlier"); more.setToolTipText("Move the selected cut a little later");
        for (JButton b : List.of(playBtn, cutBtn, back, on, del, less, more, hear, fadeBtn, in, out)) b.setFocusable(false); // so Space always means play
        playBtn.setPreferredSize(new Dimension(90, 28)); playBtn.setMinimumSize(new Dimension(90, 28));
        time.setPreferredSize(new Dimension(150, 20));
        speedBox.setSelectedIndex(2);
        speedBox.setFont(Ui.font(Font.PLAIN, 12)); speedBox.setMaximumSize(new Dimension(76, 28)); speedBox.setPreferredSize(new Dimension(76, 26));
        speedBox.setFocusable(false);
        speedBox.setToolTipText("How fast it plays. The pitch stays the same, and the saved tracks aren't changed");
        speedBox.addActionListener(e -> { player.speed(SPEEDS[speedBox.getSelectedIndex()]); refresh(); });
        in.setToolTipText("Show less in the lower picture, to place the line more exactly. The mouse wheel does this too"); out.setToolTipText("Show more in the lower picture. The mouse wheel does this too");

        Ui.style(table);
        table.setRowHeight(28);
        table.putClientProperty("terminateEditOnFocusLost", true);
        for (JCheckBox b : List.of(inBox, outBox)) { b.setFocusable(false); b.addActionListener(e -> fade(b == inBox, b == outBox, false)); }
        for (JSpinner s : List.of(inTime, outTime)) s.addChangeListener(e -> fade(s == inTime, s == outTime, false));
        inBox.setToolTipText("The selected tracks start silent and get louder. Your original file isn't changed"); outBox.setToolTipText("The selected tracks get quieter until they end silent");
        everyBox.setToolTipText("While this is ticked, all tracks share the same fades, also the ones you cut later"); everyBox.setFocusable(false);
        everyBox.setSelected(rows.size() > 1 && rows.get(0).fadeIn + rows.get(0).fadeOut > 0 && rows.stream().allMatch(r -> r.fadeIn == rows.get(0).fadeIn && r.fadeOut == rows.get(0).fadeOut));
        everyBox.addActionListener(e -> { if (everyBox.isSelected()) { fade(true, true, true); note.setText("All tracks share these fades now. Untick it to change them one by one."); } });
        player.gain = this::gain;
        Ui.width(table, 5, 120, 150);
        Ui.width(table, 0, 34, 40); Ui.width(table, 1, 84, 96); Ui.width(table, 2, 70, 84);
        table.getSelectionModel().addListSelectionListener(e -> { showFades(); repaint(); });
        table.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { int r = table.rowAtPoint(e.getPoint()); if (r >= 0 && e.getClickCount() == 1 && !table.isEditing()) go(rows.get(r).start); }
        });

        JPanel strips = new JPanel(new BorderLayout(0, 6)), north = new JPanel(new BorderLayout(0, 10)), south = new JPanel(new BorderLayout(0, 10)), root = new JPanel(new BorderLayout(0, 10));
        for (JPanel p : List.of(strips, north, south)) p.setOpaque(false);
        whole.setPreferredSize(new Dimension(860, 54)); close.setPreferredSize(new Dimension(860, 130));
        whole.setToolTipText("The whole mix. Click to go there, or drag to hear where you are"); close.setToolTipText("<html>Drag to hear where you are. The mouse wheel zooms.<br>Drag a cut, or the number on top of it, to move the cut.</html>");
        strips.add(whole, BorderLayout.NORTH); strips.add(close, BorderLayout.CENTER);
        ToolTipManager.sharedInstance().registerComponent(whole);
        chatBox.setVisible(false); chatBox.setFocusable(false); chatBox.setForeground(Ui.CHAT);
        chatBox.setToolTipText("What people wrote about a moment in this mix. Hover over a dot to read it. They are only a help: they never become cuts");
        chatBox.addActionListener(e -> { chatShown = chatBox.isSelected(); whole.repaint(); });
        JPanel top = new JPanel(new BorderLayout(8, 0));
        top.setOpaque(false);
        top.add(name, BorderLayout.CENTER); top.add(chatBox, BorderLayout.EAST);
        north.add(top, BorderLayout.NORTH);
        if (Comments.can(it)) {
            Thread t = new Thread(() -> {
                try { List<Comments.Note> l = Comments.read(it, () -> shut); SwingUtilities.invokeLater(() -> chat(l)); }
                catch (IOException | InterruptedException | RuntimeException ignored) { /* they are a bonus */ }
            }, "comments");
            t.setDaemon(true); t.start();
        } north.add(strips, BorderLayout.CENTER);
        north.add(Ui.row(playBtn, back, on, Box.createHorizontalStrut(8), Ui.muted("Speed"), speedBox, Box.createHorizontalStrut(8), time, Box.createHorizontalGlue(), Ui.muted("Zoom"), out, zoomed, in, Box.createHorizontalStrut(12), cutBtn), BorderLayout.SOUTH);
        note.setText("Space plays and pauses, M cuts, the arrow keys move 5 seconds, or 1 with Shift.");
        note.setMinimumSize(new Dimension(10, 16));
        JPanel tools = new JPanel(new GridLayout(2, 1, 0, 6));
        tools.setOpaque(false);
        tools.add(Ui.row(del, less, more, hear, fadeBtn, Box.createHorizontalGlue()));
        tools.add(Ui.row(inBox, inTime, Ui.muted("s"), Box.createHorizontalStrut(14), outBox, outTime, Ui.muted("s"), Box.createHorizontalStrut(14), everyBox, Box.createHorizontalGlue()));
        south.add(tools, BorderLayout.NORTH);
        JPanel end = new JPanel(new BorderLayout(8, 0));
        end.setOpaque(false);
        end.add(note, BorderLayout.CENTER); end.add(Ui.row(no, ok), BorderLayout.EAST);
        south.add(end, BorderLayout.SOUTH);
        root.setBackground(Ui.CARD);
        root.setBorder(new EmptyBorder(14, 16, 14, 16));
        JScrollPane list = Ui.scroll(table);
        list.setMinimumSize(new Dimension(100, 90)); list.setPreferredSize(new Dimension(860, 200)); north.setMinimumSize(new Dimension(100, 230));
        JPanel lists = new JPanel(new BorderLayout(10, 0));
        lists.setOpaque(false);
        lists.setMinimumSize(list.getMinimumSize()); lists.setPreferredSize(list.getPreferredSize());
        lists.add(list, BorderLayout.CENTER);
        if (!names.isEmpty()) lists.add(tracklist(), BorderLayout.EAST);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, true, north, lists); // drag the gap to make the lower picture taller
        split.setUI(new javax.swing.plaf.basic.BasicSplitPaneUI() {
            @Override public javax.swing.plaf.basic.BasicSplitPaneDivider createDefaultDivider() {
                return new javax.swing.plaf.basic.BasicSplitPaneDivider(this) {
                    @Override public void setBorder(Border b) { }
                    @Override public void paint(Graphics g0) {
                        Graphics2D g = Ui.smooth(g0.create());
                        g.setColor(Ui.CARD); g.fillRect(0, 0, getWidth(), getHeight());
                        g.setColor(new Theme.Shade(0xC9C9D4, 0x4A4D5C)); g.fillRoundRect(getWidth() / 2 - 22, getHeight() / 2 - 2, 44, 4, 4, 4); // like the ones between the columns
                        g.dispose();
                    }
                };
            }
        });
        split.setBorder(null); split.setOpaque(false); split.setDividerSize(14); split.setFocusable(false);
        root.add(split, BorderLayout.CENTER); root.add(south, BorderLayout.SOUTH);
        setContentPane(root);
        key("SPACE", this::toggle); key("M", this::cut); key("LEFT", () -> move(-5)); key("RIGHT", () -> move(5));
        key("shift LEFT", () -> move(-1)); key("shift RIGHT", () -> move(1)); key("PLUS", () -> zoom(-1)); key("ADD", () -> zoom(-1)); key("EQUALS", () -> zoom(-1)); key("MINUS", () -> zoom(1)); key("SUBTRACT", () -> zoom(1)); key("DELETE", this::remove); key("ESCAPE", this::cancel);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() { @Override public void windowClosing(WindowEvent e) { cancel(); } });
        pack();
        zoom(0);
        setSize(920, 700); setMinimumSize(new Dimension(760, 580));
        setLocationRelativeTo(owner);
        tick = new javax.swing.Timer(40, e -> refresh());
        reading = new Thread(this::read, "loudness");
        reading.setDaemon(true);
        reading.start();
    }

    /** The songs of the mix next to the cuts. The ones that have a cut are ticked off. */
    private JComponent tracklist() {
        songs.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        songs.setBackground(Ui.CARD); songs.setFixedCellHeight(26); songs.setFixedCellWidth(100); songs.setFocusable(false);
        songs.setToolTipText("");
        songs.setCellRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean foc) {
                boolean used = rows.stream().anyMatch(r -> r.listed == i), now = table.getSelectedRow() >= 0 && table.getSelectedRow() < rows.size() && rows.get(table.getSelectedRow()).listed == i;
                super.getListCellRendererComponent(l, (used ? "✓  " : i + 1 + ".  ") + v, i, false, false);
                setFont(Ui.font(now ? Font.BOLD : Font.PLAIN, 12)); setForeground(used && !now ? Ui.MUTED : Ui.NAVY); setBackground(Ui.CARD);
                setBorder(new EmptyBorder(0, 8, 0, 8));
                setToolTipText(v + ". Double-click to name the selected track after it");
                return this;
            }
        });
        songs.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { int i = songs.locationToIndex(e.getPoint()); if (e.getClickCount() == 2 && i >= 0 && songs.getCellBounds(i, i).contains(e.getPoint())) give(i); }
        });
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setOpaque(false);
        p.setPreferredSize(new Dimension(290, 100));
        JLabel head = Ui.label("Tracklist");
        head.setToolTipText("From the page of this mix. Each new cut is named after the next song. Double-click a song to give its name to the selected track");
        p.add(head, BorderLayout.NORTH); p.add(Ui.scroll(songs), BorderLayout.CENTER);
        return p;
    }

    /** Names the selected track after a song on the tracklist. */
    void give(int song) {
        stopEdit();
        int r = table.getSelectedRow();
        if (r < 0) { note.setText("Select a track first, then double-click its song."); return; }
        Row x = rows.get(r);
        Tracklist.give(rows, x, song, names, item.by());
        changed(x);
        note.setText("Track " + (r + 1) + " is now called " + x.title + ".");
    }

    /** Puts the comments on the top picture. */
    void chat(List<Comments.Note> l) {
        if (shut || l.isEmpty()) return;
        chat = l;
        chatBox.setText(l.size() + (l.size() == 1 ? " comment" : " comments")); chatBox.setVisible(true);
        whole.repaint();
    }

    /** Shows the window until it is closed. Returns the cuts, or null if they weren't wanted. */
    List<Mark> ask() {
        tick.start();
        refresh();
        table.setRowSelectionInterval(0, 0);
        setVisible(true);
        return result;
    }

    private void shut() {
        shut = true;
        tick.stop(); player.stop();
        if (scrub != null) scrub.end();
        Process p = reader; if (p != null) p.destroyForcibly();
        Thread bin = new Thread(() -> { // once nothing uses the copy any more
            try { reading.join(5000); if (scrub != null) scrub.join(2000); } catch (InterruptedException e) { return; }
            if (soundDir != null) Exporter.deleteTree(soundDir);
        }, "tidy");
        bin.start();
        dispose();
    }

    /** Keys work anywhere in the window, except while a name is being typed. */
    private void key(String k, Runnable r) {
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(k), k);
        table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(k), k);
        Action a = new AbstractAction() { public void actionPerformed(ActionEvent e) {
            if (table.isEditing()) { if (k.equals("ESCAPE")) table.getCellEditor().cancelCellEditing(); return; }
            if (!(getFocusOwner() instanceof JTextComponent)) r.run();
        } };
        getRootPane().getActionMap().put(k, a); table.getActionMap().put(k, a);
    }

    // ------------------------------------------------------------------ playing

    void toggle() { stopEdit(); only = null; player.until = Double.POSITIVE_INFINITY; if (player.playing()) player.pause(); else { if (length > 0 && player.at() >= length - 0.2) player.seek(0); player.play(); } refresh(); }
    private Player player() { return player; }

    void go(double t) { seek(Math.max(0, length > 0 ? Math.min(t, length) : t)); close.seen = -1; refresh(); }
    /** Moves the line. When one track is playing, it is the one there from now on. */
    private void seek(double t) { if (only != null) only = at(t); limit(); player.seek(t); }
    private Row at(double t) { Row x = rows.get(0); for (Row r : rows) if (r.start <= t + 0.005) x = r; return x; }
    /** The cut to stop at may have been moved or removed meanwhile. */
    private void limit() {
        if (only != null && !rows.contains(only)) only = at(player.at());
        int i = only == null ? -1 : rows.indexOf(only);
        player.until = i < 0 || i + 1 >= rows.size() ? Double.POSITIVE_INFINITY : rows.get(i + 1).start;
    }
    private void move(double s) { go(player.at() + s); }
    /** Plays the selected track and stops at the next cut. */
    void hear() { int r = table.getSelectedRow(); if (r >= 0) play(rows.get(r), rows.get(r).start); }
    private void play(Row r, double from) { stopEdit(); player.pause(); only = r; go(from); only = r; limit(); player.play(); refresh(); }

    /** Plays the fade out of the selected track, and the two seconds before it. */
    void hearFade() {
        int r = table.getSelectedRow();
        if (r < 0 || rows.get(r).fadeOut <= 0) return;
        Row x = rows.get(r);
        play(x, Math.max(x.start, end(r) - Exporter.fades(x.fadeIn, x.fadeOut, end(r) - x.start)[1] - 2));
    }

    /** The cuts so far, or null if nothing was changed. */
    List<Row> draft() { return edited ? rows : null; }

    boolean scrubbing() { return scrub != null; }

    /** Where the play line is. */
    double line() { return scrub != null ? scrub.target : player.at(); }

    /** Takes hold of the line. From here it plays as it is dragged, instead of by itself. */
    void grab(double t) {
        if (scrub != null) return;
        resume = player.playing(); dragging = false;
        player.pause();
        player.seek(t);
        try { scrub = sound == null ? null : new Scrub(sound, t); } catch (IOException e) { scrub = null; }
        if (scrub != null) scrub.start();
        else if (silent) note.setText("There isn't enough free disk space to hear the sound while dragging.");
        refresh();
    }

    void drag(double t) {
        dragging = true;
        t = Math.max(0, Math.min(length, t));
        if (scrub == null) { player.seek(t); refresh(); return; }
        scrub.target = t;
        if (t * PER_SECOND > known) note.setText("This part is still being read, so it can't be heard while dragging yet.");
        refresh();
    }

    void drop() {
        double t = line();
        if (scrub != null) { scrub.end(); scrub = null; }
        if (dragging) only = null; // like in other editors, dragging the line pauses, and a tap plays on from there
        seek(t);
        if (resume && !dragging) player.play();
        resume = false;
        refresh();
    }

    void zoom(int by) { zoom(by, -1); }
    /** x is the point that stays where it is, or -1 for the line. */
    void zoom(int by, int x) {
        zoom = Math.max(0, Math.min(ZOOM.length - 1, zoom + by));
        while (by != 0 && zoom > 0 && length > 0 && ZOOM[zoom - 1] >= length) zoom--; // no steps that would change nothing
        double at = x < 0 ? line() : close.second(x), part = x < 0 ? 0.5 : x / (double) Math.max(1, close.getWidth());
        if (by != 0) { close.left = at - close.span() * part; close.keepIn(); }
        zoomed.setText(ZOOM[zoom] < 60 ? Timestamps.plain(ZOOM[zoom]) + " s" : Timestamps.plain(ZOOM[zoom] / 60) + " min");
        in.setEnabled(zoom > 0); out.setEnabled(zoom < ZOOM.length - 1 && ZOOM[zoom] < length);
        repaint();
    }

    private void refresh() {
        List<double[]> f = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (r.fadeIn <= 0 && r.fadeOut <= 0) continue;
            double[] x = Exporter.fades(r.fadeIn, r.fadeOut, end(i) - r.start);
            f.add(new double[]{r.start, end(i), x[0], x[1]});
        }
        fades = f.toArray(double[][]::new);
        limit();
        close.follow();
        time.setText(Timestamps.show(Math.floor(line() * 10) / 10) + " / " + Exporter.hms(length));
        playBtn.setText(player.playing() ? "Pause" : "Play"); playBtn.setIcon(player.playing() ? PAUSE : PLAY);
        whole.repaint(); close.repaint();
    }

    // ------------------------------------------------------------------ fades

    private static JSpinner seconds(String key) {
        JSpinner s = new JSpinner(new SpinnerNumberModel(Math.max(0.5, Math.min(60, Theme.prefs().getDouble(key, 3))), 0.5, 60.0, 0.5));
        s.setEditor(new JSpinner.NumberEditor(s, "0.#"));
        ((JSpinner.DefaultEditor) s.getEditor()).getTextField().setFont(Ui.font(Font.PLAIN, 12));
        s.setPreferredSize(new Dimension(64, 26)); s.setMaximumSize(new Dimension(64, 28));
        s.setToolTipText("How many seconds it takes");
        s.addChangeListener(e -> Theme.prefs().putDouble(key, (Double) s.getValue()));
        return s;
    }

    private double end(int row) { return row + 1 < rows.size() ? rows.get(row + 1).start : length; }

    /** How loud this moment will be once saved. */
    double gain(double t) {
        for (double[] f : fades) if (t >= f[0] && t < f[1])
            return Math.max(0, Math.min(1, Math.min(f[2] > 0 ? (t - f[0]) / f[2] : 1, f[3] > 0 ? (f[1] - t) / f[3] : 1)));
        return 1;
    }

    /** Shows the fades of the selected track. */
    private void showFades() {
        int r = table.getSelectedRow();
        boolean any = r >= 0 && r < rows.size();
        for (JComponent c : List.of(inBox, outBox, inTime, outTime, everyBox)) c.setEnabled(any);
        fadeBtn.setEnabled(any && rows.get(r).fadeOut > 0);
        if (!any) return;
        Row x = rows.get(r);
        filling = true;
        inBox.setSelected(x.fadeIn > 0); outBox.setSelected(x.fadeOut > 0);
        // The time of a track without a fade stays what was last used, ready for the next one
        if (x.fadeIn > 0) inTime.setValue(x.fadeIn);
        if (x.fadeOut > 0) outTime.setValue(x.fadeOut);
        filling = false;
    }

    /** Gives the selected tracks, or all of them, the fades that are set. All of them too while they share their fades. Only the ones that were changed, since the tracks may differ in the other. */
    void fade(boolean ins, boolean outs, boolean every) {
        if (filling) return;
        double in = inBox.isSelected() ? (Double) inTime.getValue() : 0, out = outBox.isSelected() ? (Double) outTime.getValue() : 0;
        boolean tight = false;
        for (int i = 0; i < rows.size(); i++) {
            if (!every && !everyBox.isSelected() && !table.isRowSelected(i)) continue;
            Row x = rows.get(i);
            if (ins && x.fadeIn != in) { x.fadeIn = in; edited = true; }
            if (outs && x.fadeOut != out) { x.fadeOut = out; edited = true; }
            tight |= x.fadeIn + x.fadeOut > end(i) - x.start;
            model.fireTableRowsUpdated(i, i);
        }
        int first = table.getSelectedRow();
        fadeBtn.setEnabled(first >= 0 && rows.get(first).fadeOut > 0);
        note.setText(tight ? "Some fades are longer than their track, so they are shortened to fit." : in + out > 0 ? "You hear the fades when you play it. Dragging the line plays it without them." : " ");
        refresh();
    }

    // ------------------------------------------------------------------ cuts

    private void stopEdit() { if (table.isEditing()) table.getCellEditor().stopCellEditing(); }

    void cut() {
        stopEdit();
        double t = Math.round(player.at() * 100) / 100.0;
        if (rows.stream().anyMatch(r -> Math.abs(r.start - t) < CLOSE)) { note.setText("There is already a cut here."); return; }
        if (length > 0 && t > length - 1) { note.setText("That is the end of the mix."); return; }
        Row n = new Row(null, t, item.by(), "Track");
        if (everyBox.isSelected()) { n.fadeIn = rows.get(0).fadeIn; n.fadeOut = rows.get(0).fadeOut; }
        rows.add(n);
        boolean named = Tracklist.next(rows, n, names, item.by());
        if (only != null) only = n; // the line is in the new one now
        changed(n);
        note.setText("Cut at " + Timestamps.show(t) + (named ? ", and named after the next song on the tracklist." : ".") + " Double-click a name to change it.");
        if (named) songs.ensureIndexIsVisible(Math.min(names.size() - 1, n.listed + 1));
    }

    void remove() {
        stopEdit();
        int[] s = table.getSelectedRows();
        if (s.length == 0) return;
        if (s.length == rows.size()) { note.setText("At least one track has to stay."); return; }
        for (int i = s.length - 1; i >= 0; i--) rows.remove(s[i]);
        changed(rows.get(Math.min(s[0], rows.size() - 1)));
        note.setText(s.length == 1 ? "Removed one cut." : "Removed " + s.length + " cuts.");
    }

    /** Moves the selected cut and plays from there, so the change can be heard. */
    void nudge(double by) {
        stopEdit();
        int r = table.getSelectedRow();
        if (r < 0) return;
        Row x = rows.get(r);
        shift(x, x.start + by);
        changed(x);
        go(x.start);
    }

    /** Keeps a cut between its neighbours. */
    private void shift(Row x, double to) {
        int i = rows.indexOf(x);
        double lo = i == 0 ? 0 : rows.get(i - 1).start + CLOSE, hi = i + 1 < rows.size() ? rows.get(i + 1).start - CLOSE : length > 0 ? length - 1 : to;
        x.start = Math.round(Math.max(lo, Math.min(hi, to)) * 100) / 100.0;
    }

    private void changed(Row select) {
        edited = true;
        rows.sort(Comparator.comparingDouble(r -> r.start));
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).title.matches("Track( \\d+)?")) rows.get(i).title = "Track " + (i + 1);
        model.fireTableDataChanged();
        int i = rows.indexOf(select);
        if (i >= 0) { table.setRowSelectionInterval(i, i); table.scrollRectToVisible(table.getCellRect(i, 0, true)); }
        repaint();
    }

    void accept() {
        stopEdit();
        if (rows.size() < 2) { note.setText("Add at least one cut first: play the mix and press Cut here where a new track starts."); return; }
        result = new ArrayList<>();
        for (Row r : rows) {
            Mark m = r.from != null ? r.from : new Mark(0, "", "");
            m.start = r.start; m.artist = r.artist; m.title = r.title; m.fadeIn = r.fadeIn; m.fadeOut = r.fadeOut;
            result.add(m);
        }
        shut();
    }

    void cancel() {
        stopEdit();
        if (edited && JOptionPane.showConfirmDialog(this, "Close without using these cuts?", "Listen and cut", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        shut();
    }

    final class Rows extends AbstractTableModel {
        final String[] cols = {"#", "Start", "Length", "Artist", "Title", "Fades"};
        public int getRowCount() { return rows.size(); }
        public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public boolean isCellEditable(int r, int c) { return c == 1 || c == 3 || c == 4; }
        public Object getValueAt(int r, int c) {
            Row x = rows.get(r);
            double end = r + 1 < rows.size() ? rows.get(r + 1).start : length;
            return switch (c) { case 0 -> r + 1; case 1 -> Timestamps.show(x.start); case 2 -> end > x.start ? Exporter.hms(end - x.start) : ""; case 3 -> x.artist; case 4 -> x.title;
                default -> (x.fadeIn > 0 ? "in " + Timestamps.plain(x.fadeIn) + " s" : "") + (x.fadeIn > 0 && x.fadeOut > 0 ? ", " : "") + (x.fadeOut > 0 ? "out " + Timestamps.plain(x.fadeOut) + " s" : ""); };
        }
        @Override public void setValueAt(Object v, int r, int c) {
            if (r >= rows.size()) return;
            Row x = rows.get(r);
            String s = String.valueOf(v).trim();
            if (s.equals(getValueAt(r, c))) return;
            if (c == 3) x.artist = s;
            else if (c == 4) { if (!s.isEmpty()) x.title = s; }
            else {
                Double t = Timestamps.parseTime(s);
                if (t == null || length > 0 && t > length - 1 || rows.stream().anyMatch(o -> o != x && Math.abs(o.start - t) < CLOSE)) { note.setText("That time can't be used."); return; }
                x.start = t;
            }
            SwingUtilities.invokeLater(() -> changed(x));
            edited = true;
        }
    }

    // ------------------------------------------------------------------ the picture

    /** Reads the whole file once, quickly, keeping only how loud each moment is. */
    private void read() {
        final int rate = Scrub.RATE, step = rate / PER_SECOND;
        byte[] keep = new byte[Math.max(1024, (int) (length * PER_SECOND) + 64)];
        loud = keep;
        try (OutputStream copy = copy()) {
            Process p = reader = new ProcessBuilder(Player.decode(ffmpeg, file, 0, rate, 1)).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            if (shut) { p.destroyForcibly(); return; }
            int n = 0;
            try (InputStream in = new BufferedInputStream(p.getInputStream(), 1 << 16)) {
                byte[] b = new byte[step * 2];
                while (!shut && in.readNBytes(b, 0, b.length) == b.length) {
                    int max = 0;
                    for (int i = 0; i < b.length; i += 2) max = Math.max(max, Math.abs((short) (b[i] & 255 | b[i + 1] << 8)));
                    if (n == keep.length) loud = keep = Arrays.copyOf(keep, n * 2);
                    if (sound != null && !silent) try { copy.write(b); } catch (IOException e) { silent = true; sound = null; }
                    keep[n++] = (byte) (max >> 8);
                    if (n % PER_SECOND == 0) { if (!silent) copy.flush(); known = n; }
                }
            }
            known = n;
            int all = n;
            if (!shut && all > 0 && length <= 0) SwingUtilities.invokeLater(() -> { length = 1.0 * all / PER_SECOND; model.fireTableDataChanged(); });
        } catch (IOException e) { /* no picture, but everything else works */ }
    }

    /** Where the plain copy goes: about 170 MB for each hour. Without room for it, everything but the sound while dragging works. */
    private OutputStream copy() {
        try {
            Path dir = soundDir = java.nio.file.Files.createTempDirectory("mixcarver-sound-");
            if (java.nio.file.Files.getFileStore(dir).getUsableSpace() > (long) (length * Scrub.RATE * 2) + 500_000_000L) {
                Path f = dir.resolve("sound.pcm");
                OutputStream o = new BufferedOutputStream(java.nio.file.Files.newOutputStream(f), 1 << 16);
                sound = f;
                return o;
            }
        } catch (IOException e) { /* the same as no room */ }
        silent = true;
        return OutputStream.nullOutputStream();
    }

    final class Strip extends JComponent {
        final boolean near;
        private double left; // first second shown; stands still while a cut is dragged
        private int mouse;   // while the line is dragged
        private boolean held, moved; // a tap may shake a little
        private double seen = -1;

        Strip(boolean near) {
            this.near = near;
            MouseAdapter m = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    stopEdit();
                    table.requestFocusInWindow(); // so the keys work again after typing a time
                    if (!SwingUtilities.isLeftMouseButton(e)) return;
                    dragged = near ? under(e) : null;
                    if (dragged == null) { held = true; moved = false; mouse = e.getX(); grab(second(mouse)); return; }
                    int i = rows.indexOf(dragged);
                    table.setRowSelectionInterval(i, i);
                }
                @Override public void mouseDragged(MouseEvent e) {
                    if (dragged == null) { if (held && (moved |= Math.abs(e.getX() - mouse) > 3)) { mouse = e.getX(); drag(second(inside(mouse))); } return; }
                    shift(dragged, second(e.getX()));
                    int i = rows.indexOf(dragged);
                    model.fireTableRowsUpdated(Math.max(0, i - 1), i);
                    edited = true;
                    Cutter.this.repaint();
                }
                @Override public void mouseReleased(MouseEvent e) { if (held) { held = false; drop(); return; } if (dragged == null) return; Row r = dragged; dragged = null; changed(r); go(r.start); }
                @Override public void mouseMoved(MouseEvent e) { setCursor(Cursor.getPredefinedCursor(near && under(e) != null ? Cursor.E_RESIZE_CURSOR : Cursor.HAND_CURSOR)); }
            };
            addMouseListener(m); addMouseMotionListener(m);
            if (near) addMouseWheelListener(e -> { if (!held && dragged == null && e.getWheelRotation() != 0) zoom(e.getWheelRotation() > 0 ? 1 : -1, e.getX()); });
        }

        /** The comments under the mouse. */
        @Override public String getToolTipText(MouseEvent e) {
            if (near || chat.isEmpty() || !chatBox.isSelected()) return super.getToolTipText(e);
            List<Comments.Note> l = Comments.near(chat, second(e.getX()), 5 * span() / Math.max(1, getWidth()));
            if (l.isEmpty()) return super.getToolTipText(e);
            StringBuilder b = new StringBuilder("<html><table width=320 cellspacing=0 cellpadding=2>");
            for (Comments.Note n : l.subList(0, Math.min(5, l.size()))) b.append("<tr><td valign=top><b>").append(Timestamps.show(Math.floor(n.at()))).append("</b></td><td>").append(n.text().replace("&", "&amp;").replace("<", "&lt;")).append("</td></tr>");
            if (l.size() > 5) b.append("<tr><td></td><td>and ").append(l.size() - 5).append(" more</td></tr>");
            return b.append("</table></html>").toString();
        }
        @Override public Point getToolTipLocation(MouseEvent e) { return near || chat.isEmpty() ? null : new Point(e.getX() + 12, getHeight() + 4); }

        double span() { return Math.max(1, near && length > ZOOM[zoom] ? ZOOM[zoom] : length); }
        double second(int x) { return Math.max(0, Math.min(length, left + span() * x / Math.max(1, getWidth()))); }
        int x(double s) { return (int) Math.round((s - left) / span() * getWidth()); }
        private int inside(int x) { return Math.max(0, Math.min(getWidth(), x)); }
        void keepIn() { left = Math.max(0, Math.min(length - span(), left)); }

        /** Keeps the line in view. While it plays, the picture glides along under it. */
        void follow() {
            if (!near || dragged != null) return;
            double at = line(), s = span();
            if (held) { // dragging past the edge moves the picture on
                int over = mouse - inside(mouse);
                if (over != 0) { left += over * s / Math.max(1, getWidth()) * 0.15; keepIn(); if (scrub != null) scrub.target = second(inside(mouse)); }
                return;
            }
            if (at == seen) return; // it may have been zoomed or left out of view on purpose
            seen = at;
            if (at < left || at > left + s) left = at - s / 2;
            else if (player.playing()) left += (at - s / 2 - left) * 0.12;
            keepIn();
        }

        /** The cut to drag. Where the line is on top of a cut, only the number at the top moves the cut. */
        private Row under(MouseEvent e) {
            if (e.getY() > 16) return Math.abs(x(line()) - e.getX()) <= 5 ? null : under(e.getX());
            Row r = under(e.getX());
            for (int i = rows.size() - 1; r == null && i >= 0; i--) { int d = e.getX() - x(rows.get(i).start); if (d >= 0 && d <= 8 + 8 * String.valueOf(i + 1).length()) r = rows.get(i); }
            return r;
        }
        private Row under(int x) { return rows.stream().filter(r -> Math.abs(x(r.start) - x) <= 5).min(Comparator.comparingInt(r -> Math.abs(x(r.start) - x))).orElse(null); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.smooth(g0.create());
            int w = getWidth(), h = getHeight();
            double at = line();
            g.setColor(Ui.BG); g.fillRect(0, 0, w, h);
            Color plain = new Theme.Shade(0x8FA3B5, 0x55677A), faded = new Theme.Shade(0xD5DCE4, 0x313845);
            byte[] b = loud;
            for (int x = 0; x < w; x++) {
                int from = (int) ((left + span() * x / w) * PER_SECOND), to = Math.max(from + 1, (int) ((left + span() * (x + 1) / w) * PER_SECOND)), max = 0;
                for (int i = Math.max(0, from); i < Math.min(to, known); i++) max = Math.max(max, b[i]);
                int bar = Math.max(1, max * (h - 8) / 128);
                double part = fades.length == 0 ? 1 : gain(left + span() * (x + 0.5) / w);
                if (part < 1) { g.setColor(faded); g.drawLine(x, (h - bar) / 2, x, (h + bar) / 2); bar = (int) Math.round(bar * part); } // what the fade takes away is paler
                g.setColor(plain);
                if (bar > 0) g.drawLine(x, (h - bar) / 2, x, (h + bar) / 2);
            }
            int last = -99;
            for (int i = 0; i < rows.size(); i++) {
                Row r = rows.get(i);
                int x = x(r.start);
                if (x < -40 || x > w) continue;
                boolean sel = table.isRowSelected(i);
                g.setColor(sel ? Ui.CORAL : Ui.ACCENT);
                g.fillRect(x - (near ? 1 : 0), 0, near ? 3 : sel ? 2 : 1, h);
                if (near || x - last > 22) {
                    String n = String.valueOf(i + 1);
                    g.setFont(Ui.font(Font.BOLD, 11));
                    int t = g.getFontMetrics().stringWidth(n) + 8;
                    g.fillRect(x, 0, t, 15);
                    g.setColor(sel ? Color.BLACK : Ui.ON_ACCENT); g.drawString(n, x + 4, 12);
                    last = x;
                }
            }
            if (!near && chatBox.isSelected()) for (Comments.Note n : chat) {
                int x = x(n.at());
                g.setColor(Ui.BG); g.fillOval(x - 4, h - 11, 9, 9);
                g.setColor(Ui.CHAT); g.fillOval(x - 3, h - 10, 7, 7);
            }
            g.setColor(new Theme.Shade(0xD9480F, 0xFACC15));
            g.fillRect(x(at), 0, 2, h);
            g.setColor(Ui.LINE); g.drawRect(0, 0, w - 1, h - 1);
            g.dispose();
        }
    }
}
