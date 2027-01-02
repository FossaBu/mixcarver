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
    static final double CLOSE = 0.05;      // two cuts are never nearer than this: a short drum hit
    static final double[] ZOOM = {2, 5, 10, 20, 30, 60, 120, 300, 600}; // seconds in the close-up
    static final double[] SPEEDS = {0.5, 0.75, 1, 1.25, 1.5, 2, 3, 4};

    /** A cut while it is being edited. The track it came from keeps its cover and stem choices. */
    static final class Row {
        final Mark from; double start, fadeIn, fadeOut; int bars; String artist, title;
        double[] own; // see Mark
        int listed = -1; // which song of the tracklist it is
        Row(Mark from, double start, String artist, String title) { if (from != null) { fadeIn = from.fadeIn; fadeOut = from.fadeOut; bars = from.bars; own = from.own; } this.from = from; this.start = start; this.artist = artist; this.title = title; }
    }

    final List<Row> rows = new ArrayList<>();
    final Rows model = new Rows();
    final JTable table = new JTable(model);
    final List<String> names;              // the tracklist, to name the cuts after
    final JList<String> songs;
    final Player player;
    private static final Icon PLAY = Glyph.PLAY.icon(14, null), PAUSE = Glyph.PAUSE.icon(14, null);
    final JButton playBtn = Ui.small("Play", Glyph.PLAY, e -> toggle()), cutBtn = new Ui.MainButton("Cut here");
    final JTextField time = Ui.field();     // where the line is. It can be typed too
    final JLabel total = Ui.muted(""), note = Ui.muted(" ");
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
    JButton okBtn, noBtn, hearBtn;
    Runnable leave;                        // what closing the window does instead, in the tutorial
    double typed = Double.NaN;             // the last time that was typed, -1 if it couldn't be read
    private boolean marking;               // the time was clicked, and has the keys
    static java.util.prefs.Preferences own; // where the tutorial remembers fades, so that the user's stay
    private static java.util.prefs.Preferences prefs() { return own != null ? own : Theme.prefs(); }
    final JButton artistBtn = Ui.quiet("Set artist…", Glyph.PERSON, e -> setArtist());
    final JButton snap = Ui.quiet("Snap line to hit", Glyph.SNAP, e -> snap());
    final JButton fadeBtn = Ui.quiet("Play fade out", Glyph.PLAY, e -> hearFade());
    final JComboBox<Integer> barsBox = new JComboBox<>(new Integer[]{0, 1, 2, 3, 4, 6, 8, 12, 16, 32});
    final JCheckBox loopBox = Ui.check("Loop", false);
    private boolean once;                  // it stops at the end of the track, even with Loop on
    private JLabel balloon;                // the comments under the mouse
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
        okBtn = ok; noBtn = no; hearBtn = hear;
        del.setToolTipText("Remove the selected cuts (their sound joins the track before)");
        hear.setToolTipText("Play the selected track from its start, and stop at the next cut"); fadeBtn.setToolTipText("Play the selected track from 2 seconds before it fades out, and stop where it ends"); playBtn.setToolTipText("Play on from the line, through all the cuts"); less.setToolTipText("Move the selected cut a little earlier"); more.setToolTipText("Move the selected cut a little later");
        for (JButton b : List.of(playBtn, cutBtn, back, on, del, less, more, hear, fadeBtn, in, out)) b.setFocusable(false); // so Space always means play
        playBtn.setPreferredSize(new Dimension(90, 28)); playBtn.setMinimumSize(new Dimension(90, 28));
        time.setFont(Ui.clock(Font.BOLD, 15)); total.setFont(Ui.clock(Font.PLAIN, 13)); time.setHorizontalAlignment(SwingConstants.RIGHT); time.setPreferredSize(new Dimension(102, 28)); time.setMinimumSize(new Dimension(72, 28)); time.setMaximumSize(new Dimension(102, 28));
        time.getAccessibleContext().setAccessibleName("Time of the line");
        time.setToolTipText("<html>Where the line is. Click it, type a time and press Enter to go there,<br>such as <b>1:05</b> or <b>1:05.25</b>. <b>1.05</b> means 1:05 too. Esc leaves it as it was.</html>");
        time.addActionListener(e -> typed());
        time.addMouseListener(new MouseAdapter() { // the first click marks all of it, so that typing replaces the old time, even if the mouse moved a little
            private boolean fresh;
            @Override public void mousePressed(MouseEvent e) { fresh = e.getClickCount() == 1 && !marking; marking = true; }
            @Override public void mouseReleased(MouseEvent e) { if (fresh) time.selectAll(); }
        });
        time.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { time.selectAll(); }
            @Override public void focusLost(FocusEvent e) { marking = false; if (!e.isTemporary()) showTime(); }
        });
        time.registerKeyboardAction(e -> table.requestFocusInWindow(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_FOCUSED);
        total.setPreferredSize(new Dimension(76, 20));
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
        for (JSpinner s : List.of(inTime, outTime)) s.addChangeListener(e -> timed(s, s == inTime ? "fadeIn" : "fadeOut"));
        inBox.setToolTipText("The selected tracks start silent and get louder. Your original file isn't changed"); outBox.setToolTipText("The selected tracks get quieter until they end silent");
        everyBox.setToolTipText("<html>While this is ticked, all tracks share the same fades, also the ones you cut later.<br>Untick it to give every track its own fades back.</html>"); everyBox.setFocusable(false);
        everyBox.setSelected(rows.stream().anyMatch(r -> r.own != null));
        everyBox.addActionListener(e -> every(everyBox.isSelected()));
        barsBox.setRenderer(new Bars()); barsBox.setFocusable(false); barsBox.setMaximumRowCount(12); barsBox.setFont(Ui.font(Font.PLAIN, 12)); barsBox.setPreferredSize(new Dimension(142, 26)); barsBox.setMaximumSize(new Dimension(142, 28));
        barsBox.setToolTipText("For loops: how many bars of 4 beats the selected track is. The one with a sensible tempo is usually right. The tempo goes into the file name");
        barsBox.addActionListener(e -> bars());
        artistBtn.setFocusable(false); artistBtn.setToolTipText("Give all tracks, or the selected ones, the same artist");
        snap.setFocusable(false); snap.setToolTipText("<html>Moves the line, or the selected cuts, to where the nearest drum hit starts. It takes the one you used last, and the button says which.<br>Easiest: put the line near a hit, press this, then press Cut here. You can also press S</html>");
        loopBox.setFocusable(false); loopBox.addActionListener(e -> loop());
        loopBox.setToolTipText("Play the selected track over and over, to hear whether it loops well. You can also press L. Nothing about the saved file changes");
        player.gain = this::gain;
        Ui.width(table, 5, 110, 140); Ui.width(table, 6, 96, 110);
        Ui.width(table, 0, 34, 40); Ui.width(table, 1, 94, 108); Ui.width(table, 2, 74, 88);
        for (int i = 1; i < 3; i++) table.getColumnModel().getColumn(i).setCellRenderer(new javax.swing.table.DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) { super.getTableCellRendererComponent(t, v, sel, foc, r, c); setFont(Ui.clock(Font.PLAIN, 14)); return this; }
        });
        table.getSelectionModel().addListSelectionListener(e -> { aim(false); showFades(); repaint(); });
        table.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { int r = table.rowAtPoint(e.getPoint());
                if (Os.right(e)) { if (r < 0) return; stopEdit(); if (!table.isRowSelected(r)) table.setRowSelectionInterval(r, r); JPopupMenu m = new Theme.Menu(); m.add(Ui.menu("Set artist…", Cutter.this::setArtist)); m.show(table, e.getX(), e.getY()); return; }
                if (r >= 0 && e.getClickCount() == 1 && !table.isEditing()) { go(rows.get(r).start); aim(false); } }
        });

        JPanel strips = new JPanel(new BorderLayout(0, 6)), north = new JPanel(new BorderLayout(0, 10)), south = new JPanel(new BorderLayout(0, 10)), root = new JPanel(new BorderLayout(0, 10));
        for (JPanel p : List.of(strips, north, south)) p.setOpaque(false);
        whole.setPreferredSize(new Dimension(860, 54)); close.setPreferredSize(new Dimension(860, 130));
        whole.setToolTipText("The whole mix. Click to go there, or drag to hear where you are"); close.setToolTipText("<html>Drag to hear where you are. The mouse wheel zooms.<br>Drag a cut, or the number on top of it, to move the cut. Close to the line, it jumps onto it.</html>");
        strips.add(whole, BorderLayout.NORTH); strips.add(close, BorderLayout.CENTER);
        ToolTipManager.sharedInstance().registerComponent(whole);
        chatBox.setVisible(false); chatBox.setFocusable(false); chatBox.setForeground(Ui.CHAT);
        chatBox.setToolTipText("What people wrote about a moment in this mix. Point at a dot to read it. They are only a help: they never become cuts");
        chatBox.addActionListener(e -> { chatShown = chatBox.isSelected(); hover(null); whole.repaint(); });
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
        north.add(Ui.row(playBtn, back, on, Box.createHorizontalStrut(8), Ui.muted("Speed"), speedBox, Box.createHorizontalStrut(8), time, total, Box.createHorizontalGlue(), Ui.muted("Zoom"), out, zoomed, in, Box.createHorizontalStrut(12), cutBtn), BorderLayout.SOUTH);
        note.setText("Space plays and pauses, M cuts, the arrow keys move 5 seconds, or 1 with Shift.");
        note.setMinimumSize(new Dimension(10, 16));
        JPanel tools = new JPanel(new GridLayout(2, 1, 0, 6));
        tools.setOpaque(false);
        tools.add(Ui.row(del, less, more, snap, hear, loopBox, Box.createHorizontalStrut(6), fadeBtn, Box.createHorizontalGlue(), artistBtn));
        tools.add(Ui.row(inBox, inTime, Box.createHorizontalStrut(14), outBox, outTime, Box.createHorizontalStrut(14), everyBox, Box.createHorizontalGlue(), Ui.muted("Bars"), barsBox));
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
        Tips.explain(root);
        setContentPane(root);
        key("SPACE", this::toggle); key("L", loopBox::doClick); key("S", this::snap); key("M", this::cut); key("LEFT", () -> move(-5)); key("RIGHT", () -> move(5));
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

    /** Shows the comments near the mouse at once, below the top picture. None hides them. */
    private void hover(MouseEvent e) {
        List<Comments.Note> l = e == null || chat.isEmpty() || !chatBox.isSelected() ? List.of() : Comments.near(chat, whole.second(e.getX()), REACH * whole.span() / Math.max(1, whole.getWidth()));
        if (l.equals(whole.lit)) return;
        whole.lit = l;
        whole.repaint();
        JLayeredPane over = getRootPane().getLayeredPane();
        if (balloon == null) {
            balloon = new JLabel();
            balloon.setOpaque(true); balloon.setFont(Ui.font(Font.PLAIN, 13));
            over.add(balloon, JLayeredPane.POPUP_LAYER);
        }
        balloon.setVisible(!l.isEmpty());
        if (l.isEmpty()) return;
        StringBuilder b = new StringBuilder("<html><table cellspacing=0 cellpadding=2>");
        for (Comments.Note n : l.subList(0, Math.min(5, l.size()))) b.append("<tr><td valign=top width=48><b>").append(Timestamps.show(Math.floor(n.at()))).append("</b></td><td width=290>").append(n.text().replace("&", "&amp;").replace("<", "&lt;")).append("</td></tr>");
        if (l.size() > 5) b.append("<tr><td></td><td>and ").append(l.size() - 5).append(" more here</td></tr>");
        balloon.setText(b.append("</table></html>").toString());
        balloon.setBackground(UIManager.getColor("ToolTip.background")); balloon.setForeground(UIManager.getColor("ToolTip.foreground"));
        balloon.setBorder(new CompoundBorder(new LineBorder(Ui.CHAT), new EmptyBorder(4, 8, 4, 8)));
        balloon.setSize(balloon.getPreferredSize());
        Point p = SwingUtilities.convertPoint(whole, whole.x(l.get(0).at()), whole.getHeight() + 5, over);
        balloon.setLocation(Math.max(4, Math.min(over.getWidth() - balloon.getWidth() - 4, p.x - 24)), p.y);
    }
    /** What is shown there now, or null. */
    String said() { return balloon == null || !balloon.isVisible() ? null : balloon.getText(); }
    private static final int REACH = 10; // points at a dot from this many pixels away

    /** Shows the window until it is closed. Returns the cuts, or null if they weren't wanted. */
    List<Mark> ask() {
        tick.start();
        refresh();
        table.setRowSelectionInterval(0, 0);
        SwingUtilities.invokeLater(table::requestFocusInWindow); // and not the time, or Space would be typed into it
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

    void toggle() { aim(true); stopEdit(); only = null; player.until = Double.POSITIVE_INFINITY; int s = table.getSelectedRow(); if (player.playing()) player.pause(); else if (loopBox.isSelected() && s >= 0) { Row r = rows.get(s); play(r, at(player.at()) == r && player.at() < end(s) - 0.05 ? player.at() : r.start, false); return; } else { if (length > 0 && player.at() >= length - 0.2) player.seek(0); player.play(); } refresh(); }
    private Player player() { return player; }

    void go(double t) { seek(Math.max(0, length > 0 ? Math.min(t, length) : t)); close.seen = -1; refresh(); aim(true); }
    /** Moves the line. When one track is playing, it is the one there from now on. */
    private void seek(double t) { if (only != null) only = at(t); limit(); player.seek(t); }
    private Row at(double t) { Row x = rows.get(0); for (Row r : rows) if (r.start <= t + 0.005) x = r; return x; }
    /** The cut to stop at may have been moved or removed meanwhile. */
    private void limit() {
        if (only != null && !rows.contains(only)) only = at(player.at());
        int i = only == null ? -1 : rows.indexOf(only);
        player.until = i < 0 || i + 1 >= rows.size() ? Double.POSITIVE_INFINITY : rows.get(i + 1).start;
        player.loop = i >= 0 && loopBox.isSelected() && !once ? only.start : Double.NaN;
    }
    /** Loop was switched on or off. While it plays, the selected track starts to repeat, or plays to its end and stops. */
    private void loop() {
        int s = table.getSelectedRow();
        if (loopBox.isSelected() && player.playing() && s >= 0) {
            if (at(player.at()) == rows.get(s)) { only = rows.get(s); once = false; } else play(rows.get(s), rows.get(s).start, false);
        }
        note.setText(loopBox.isSelected() ? "Play repeats the selected track." : " ");
        refresh();
    }
    private void move(double s) { go(player.at() + s); }
    /** Plays the selected track and stops at the next cut, or goes back to its start. */
    void hear() { int r = table.getSelectedRow(); if (r >= 0) play(rows.get(r), rows.get(r).start, false); }
    private void play(Row r, double from, boolean once) { stopEdit(); this.once = once; player.pause(); only = r; go(from); only = r; limit(); player.play(); refresh(); aim(false); }

    /** Plays the fade out of the selected track, and the two seconds before it. */
    void hearFade() {
        int r = table.getSelectedRow();
        if (r < 0 || rows.get(r).fadeOut <= 0) return;
        Row x = rows.get(r);
        play(x, Math.max(x.start, end(r) - Exporter.fades(x.fadeIn, x.fadeOut, end(r) - x.start)[1] - 2), true);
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
        aim(true);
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
        barsBox.repaint(); // the length may have changed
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
        if (!time.isFocusOwner()) showTime(); // not while a time is being typed
        playBtn.setText(player.playing() ? "Pause" : "Play"); playBtn.setIcon(player.playing() ? PAUSE : PLAY);
        whole.repaint(); close.repaint();
    }

    private void showTime() {
        String s = Timestamps.show(player.playing() ? Math.floor(line() * 10) / 10 : line());
        if (!s.equals(time.getText())) time.setText(s);
        total.setText("/ " + Exporter.hms(length));
    }

    /** Goes to the time that was typed. */
    private void typed() {
        String s = time.getText().trim();
        double t = moment(s), dotted = s.matches("\\d{1,3}[.,][0-5]\\d([.,]\\d+)?") ? moment(s.replaceFirst("[.,]", ":")) : Double.NaN; // there is no colon on the number pad, so 1.05 is 1:05 too
        boolean dot = dotted < length;
        if (dot) t = dotted;
        typed = -1;
        if (Double.isNaN(t)) { note.setText("Type a time such as 1:05 or 1:05.25."); time.selectAll(); return; }
        if (length > 0 && t >= length) { note.setText("It is only " + Exporter.hms(length) + " long."); time.selectAll(); return; }
        if (scrub != null) return;
        table.requestFocusInWindow(); // so that Space plays again
        typed = t;
        if (Math.abs(t - line()) > 0.006) go(t); // the time it shows is rounded, and Enter alone mustn't move the line off a hit
        note.setText(dot ? "Read as " + Timestamps.show(t) + ", minutes and seconds." : t > 0 && t < 1 ? "That is less than a second in. For 20 seconds type 0:20" : " ");
    }

    /** Reads 1:05, 1:05.25, 1:02:03 or 65.25 seconds. NaN if it is none of them. */
    static double moment(String s) {
        s = s.trim().replace(',', '.');
        if (!s.matches("(\\d+:){0,2}(\\d+(\\.\\d*)?|\\.\\d+)")) return Double.NaN;
        double v = 0;
        for (String x : s.split(":")) v = v * 60 + Double.parseDouble(x);
        return v;
    }

    // ------------------------------------------------------------------ fades

    /** A length as people say it: 5 ms or 3 s. */
    static String span(double s) { return s < 1 ? Timestamps.plain(Math.round(s * 1e4) / 10.0) + " ms" : Timestamps.plain(Math.round(s * 1000) / 1000.0) + " s"; }

    /** Reads 5 ms, 5ms, 0.005 or 3 s. A number alone is in the unit that was there. NaN if it is none of them. */
    static double span(String t, double was) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d*[.,]?\\d+)\\s*(ms|s|sec|seconds?)?").matcher(t.trim().toLowerCase(Locale.ROOT));
        if (!m.matches()) return Double.NaN;
        double v = Double.parseDouble(m.group(1).replace(',', '.'));
        if ("ms".equals(m.group(2)) || m.group(2) == null && was < 1 && v >= 1) v /= 1000;
        return Math.max(0.001, Math.min(60, Math.round(v * 1000) / 1000.0));
    }

    private static final double[] STEPS = {0.001, 0.002, 0.003, 0.005, 0.007, 0.01, 0.015, 0.02, 0.03, 0.05, 0.075, 0.1, 0.15, 0.2, 0.3, 0.4, 0.5}; // and from there by half a second

    private static JSpinner seconds(String key) {
        JSpinner s = new JSpinner(new SpinnerNumberModel(last(key, false), 0.001, 60.0, 0.5) {
            private double now() { return getNumber().doubleValue(); }
            @Override public Object getNextValue() {
                for (double x : STEPS) if (x > now() + 1e-6) return x;
                double x = Math.floor(now() * 2 + 1e-6) / 2 + 0.5;
                return x > 60 ? null : (Object) x;
            }
            @Override public Object getPreviousValue() {
                if (now() > 0.5 + 1e-6) return Math.max(0.5, Math.ceil(now() * 2 - 1e-6) / 2 - 0.5);
                for (int i = STEPS.length - 1; i >= 0; i--) if (STEPS[i] < now() - 1e-6) return STEPS[i];
                return null;
            }
        });
        JSpinner.DefaultEditor e = new JSpinner.DefaultEditor(s);
        JFormattedTextField f = e.getTextField();
        f.setFormatterFactory(new javax.swing.text.DefaultFormatterFactory(new JFormattedTextField.AbstractFormatter() {
            @Override public Object stringToValue(String t) throws java.text.ParseException { double v = span(t, (Double) s.getValue()); if (Double.isNaN(v)) throw new java.text.ParseException(t, 0); return v; }
            @Override public String valueToString(Object v) { return v == null ? "" : span((Double) v); }
        }));
        f.setEditable(true); f.setHorizontalAlignment(SwingConstants.RIGHT); f.setFont(Ui.font(Font.PLAIN, 12));
        s.setEditor(e);
        s.setPreferredSize(new Dimension(78, 26)); s.setMaximumSize(new Dimension(78, 28));
        s.setToolTipText("<html>How long it takes, from 1 ms to 60 s. You can type it too, such as <b>5 ms</b> or <b>2 s</b>.<br>For loops and hits, a few milliseconds are enough to stop clicks. Keep the fade in very short, so that a drum hit stays sharp.</html>");
        return s;
    }

    /** What was last used, apart for long tracks and for loops. */
    private static double last(String key, boolean loop) { return Math.max(0.001, Math.min(60, prefs().getDouble(loop ? key + "Loop" : key, !loop ? 3 : key.equals("fadeIn") ? 0.002 : 0.005))); }

    /** Something this short, or with bars, is a loop or a hit, and three seconds of fade would be far too much for it. */
    private boolean loop(int row) { return rows.get(row).bars > 0 || end(row) - rows.get(row).start <= 15; }

    private void timed(JSpinner s, String key) {
        int r = table.getSelectedRow();
        if (!filling && r >= 0 && r < rows.size()) prefs().putDouble(loop(r) ? key + "Loop" : key, (Double) s.getValue());
        fade(s == inTime, s == outTime, false);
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
        for (JComponent c : List.of(inBox, outBox, inTime, outTime, everyBox, barsBox)) c.setEnabled(any);
        fadeBtn.setEnabled(any && rows.get(r).fadeOut > 0);
        if (!any) return;
        Row x = rows.get(r);
        filling = true;
        barsBox.setSelectedItem(x.bars); barsBox.repaint();
        inBox.setSelected(x.fadeIn > 0); outBox.setSelected(x.fadeOut > 0);
        // The time of a track without a fade stays what was last used, ready for the next one
        inTime.setValue(x.fadeIn > 0 ? x.fadeIn : last("fadeIn", loop(r)));
        outTime.setValue(x.fadeOut > 0 ? x.fadeOut : last("fadeOut", loop(r)));
        filling = false;
    }

    /** Ticked, all tracks get the fades of the selected one. Unticked, each gets back what it had, and a track cut in between has none. */
    private void every(boolean on) {
        if (on) {
            for (Row r : rows) r.own = new double[]{r.fadeIn, r.fadeOut};
            edited = true;
            fade(true, true, true);
            note.setText("All tracks share these fades now. Untick it to give each one its own back.");
            return;
        }
        for (Row r : rows) if (r.own != null) { r.fadeIn = r.own[0]; r.fadeOut = r.own[1]; r.own = null; edited = true; }
        if (!rows.isEmpty()) model.fireTableRowsUpdated(0, rows.size() - 1);
        showFades(); refresh();
        note.setText("Every track has its own fades again.");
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
        double t = Math.round(player.at() * 10000) / 10000.0; // finer than it shows, so that it stays on a hit
        if (rows.stream().anyMatch(r -> Math.abs(r.start - t) < CLOSE)) { note.setText("There is already a cut here."); return; }
        if (length > 0 && t > length - tail()) { note.setText("That is the end of the mix."); return; }
        Row n = new Row(null, t, item.by(), "Track");
        if (everyBox.isSelected()) { n.own = new double[2]; n.fadeIn = rows.get(0).fadeIn; n.fadeOut = rows.get(0).fadeOut; }
        rows.add(n);
        boolean named = Tracklist.next(rows, n, names, item.by());
        aim(false);
        if (only != null) only = n; // the line is in the new one now
        changed(n);
        note.setText("Cut at " + Timestamps.show(t) + (named ? ", and named after the next song on the tracklist." : ".") + " Double-click a name to change it.");
        if (named) songs.ensureIndexIsVisible(Math.min(names.size() - 1, n.listed + 1));
    }

    /** So near the end of the sound there is nothing left to cut off. */
    private double tail() { return length >= Model.LONG ? 1 : CLOSE; }

    private boolean line = true;
    /** Snap takes what was used last: the line, or the selected cuts. */
    private void aim(boolean line) {
        this.line = line;
        snap.setText(line ? "Snap line to hit" : table.getSelectedRowCount() > 1 ? "Snap cuts to hit" : "Snap cut to hit");
    }

    /** Moves the line to where the nearest hit starts, ready to cut there. */
    private void snapLine() {
        if (snapping) return;
        snapping = true;
        player.pause(); only = null;
        double was = line();
        refresh();
        Thread t = new Thread(() -> {
            double to = Double.NaN;
            try { to = Hit.near(ffmpeg, file, was); if (Double.isNaN(to)) to = Hit.near(ffmpeg, file, was, 2); } catch (IOException e) { /* the line stays */ }
            double hit = to;
            SwingUtilities.invokeLater(() -> {
                snapping = false;
                if (shut || scrub != null || player.playing() || Math.abs(player.at() - was) > 0.0005) return; // it was moved meanwhile
                if (Double.isNaN(hit)) { note.setText("There is no clear hit within 2 seconds of the line."); return; }
                boolean there = Math.abs(hit - was) < 0.0005;
                go(hit);
                note.setText(rows.stream().anyMatch(r -> Math.abs(r.start - hit) < CLOSE) ? "The line is at the start of a hit. There is already a cut here." : (there ? "The line is already at the start of a hit." : "The line is at the start of the nearest hit now.") + " Press Cut here to cut there.");
            });
        }, "snap");
        t.setDaemon(true); t.start();
    }

    /** Moves the selected cuts to where the nearest hit starts, or the line if that was used last. */
    void snap() {
        stopEdit();
        if (line) { snapLine(); return; }
        List<Row> l = Arrays.stream(table.getSelectedRows()).mapToObj(rows::get).toList();
        if (l.isEmpty() || snapping) return;
        snapping = true;
        Map<Row, Double> was = new LinkedHashMap<>();
        l.forEach(r -> was.put(r, r.start));
        Thread t = new Thread(() -> {
            Map<Row, Double> to = new LinkedHashMap<>();
            for (var x : was.entrySet()) { if (shut) return; try { to.put(x.getKey(), Hit.near(ffmpeg, file, x.getValue())); } catch (IOException e) { /* this one stays */ } }
            SwingUtilities.invokeLater(() -> snapped(was, to));
        }, "snap");
        t.setDaemon(true); t.start();
    }
    private boolean snapping;
    private void snapped(Map<Row, Double> was, Map<Row, Double> to) {
        snapping = false;
        if (shut) return;
        int moved = 0, there = 0;
        Row first = null;
        for (var x : to.entrySet()) {
            Row r = x.getKey(); double t = x.getValue();
            if (!rows.contains(r) || r.start != was.get(r) || Double.isNaN(t) || t > length - tail() || rows.stream().anyMatch(o -> o != r && Math.abs(o.start - t) < CLOSE)) continue;
            if (first == null) first = r;
            if (Math.abs(r.start - t) < 0.0005) { there++; continue; }
            r.start = t; moved++;
        }
        int none = was.size() - moved - there;
        if (moved > 0) {
            changed(first);
            for (Row r : was.keySet()) { int i = rows.indexOf(r); if (i >= 0) table.addRowSelectionInterval(i, i); }
            if (!player.playing() || only != null) go(first.start);
            aim(false);
        }
        note.setText((moved > 0 ? "Moved " + moved + (moved == 1 ? " cut" : " cuts") + " to the start of the nearest hit." : there > 0 && none == 0 ? (there == 1 ? "This cut is already at the start of a hit." : "These cuts are already at the start of a hit.") + " To snap the line instead, move it first." : "") + (none > 0 ? (moved > 0 ? " " : "") + (was.size() == 1 ? "There is no clear hit within half a second." : none + " had no clear hit within half a second.") : ""));
    }

    // ------------------------------------------------------------------ tempo

    private final class Bars extends DefaultListCellRenderer {
        @Override public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean foc) {
            super.getListCellRendererComponent(l, v, i, sel, foc);
            int n = v instanceof Integer x ? x : 0, r = table.getSelectedRow();
            double s = r < 0 || r >= rows.size() ? 0 : end(r) - rows.get(r).start;
            setText(n == 0 ? "Not set" : s <= 0 ? String.valueOf(n) : n + (n == 1 ? " bar" : " bars") + " · " + Exporter.bpm(n, s) + " BPM");
            return this;
        }
    }
    /** One artist for many tracks at once. */
    private void setArtist() {
        stopEdit();
        List<Row> l = List.copyOf(rows);
        int[] on = table.getSelectedRows();
        Artists a = Artists.ask(this, l.stream().map(r -> r.artist).toList(), on, item.by());
        if (a == null) return;
        for (int r : a.rows()) l.get(r).artist = a.name.getText().trim();
        edited = true;
        model.fireTableRowsUpdated(0, rows.size() - 1);
    }

    private void bars() {
        if (filling) return;
        for (int r : table.getSelectedRows()) { rows.get(r).bars = (Integer) barsBox.getSelectedItem(); edited = true; model.fireTableRowsUpdated(r, r); }
        showFades();
        if ((Integer) barsBox.getSelectedItem() > 0) note.setText("The tempo goes into the file name and follows when you move a cut.");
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
        go(x.start); aim(false);
    }

    /** Keeps a cut between its neighbours. */
    private void shift(Row x, double to) {
        int i = rows.indexOf(x);
        double lo = i == 0 ? 0 : rows.get(i - 1).start + CLOSE, hi = i + 1 < rows.size() ? rows.get(i + 1).start - CLOSE : length > 0 ? length - tail() : to;
        x.start = Math.round(Math.max(lo, Math.min(hi, to)) * 10000) / 10000.0;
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
            m.start = r.start; m.artist = r.artist; m.title = r.title; m.fadeIn = r.fadeIn; m.fadeOut = r.fadeOut; m.own = r.own; m.bars = r.bars;
            result.add(m);
        }
        shut();
    }

    void cancel() {
        if (leave != null) { leave.run(); return; }
        stopEdit();
        if (edited && JOptionPane.showConfirmDialog(this, "Close without using these cuts?", "Listen and cut", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        shut();
    }

    /** Closes it without asking, and without the cuts. */
    void quit() { if (!shut) shut(); }

    final class Rows extends AbstractTableModel {
        final String[] cols = {"#", "Start", "Length", "Artist", "Title", "Fades", "Tempo"};
        public int getRowCount() { return rows.size(); }
        public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public boolean isCellEditable(int r, int c) { return c == 1 || c == 3 || c == 4; }
        public Object getValueAt(int r, int c) {
            Row x = rows.get(r);
            double end = r + 1 < rows.size() ? rows.get(r + 1).start : length;
            return switch (c) { case 0 -> r + 1; case 1 -> Timestamps.show(x.start); case 2 -> end > x.start ? Exporter.hms(end - x.start) : ""; case 3 -> x.artist; case 4 -> x.title;
                case 6 -> x.bars == 0 || end <= x.start ? "" : Exporter.bpm(x.bars, end - x.start) + " BPM, " + x.bars;
                default -> (x.fadeIn > 0 ? "in " + span(x.fadeIn) : "") + (x.fadeIn > 0 && x.fadeOut > 0 ? ", " : "") + (x.fadeOut > 0 ? "out " + span(x.fadeOut) : ""); };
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
                if (t == null || length > 0 && t > length - tail() || rows.stream().anyMatch(o -> o != x && Math.abs(o.start - t) < CLOSE)) { note.setText("That time can't be used."); return; }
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
        List<Comments.Note> lit = List.of(); // the comments that can be read now

        Strip(boolean near) {
            this.near = near;
            MouseAdapter m = new MouseAdapter() {
                int pressed, aside; boolean free; // aside: how far from the cut it was taken, such as by its number
                @Override public void mousePressed(MouseEvent e) {
                    stopEdit();
                    table.requestFocusInWindow(); // so the keys work again after typing a time
                    if (!near) hover(null);
                    if (!SwingUtilities.isLeftMouseButton(e)) return;
                    dragged = near ? under(e) : null;
                    if (dragged == null) { held = true; moved = false; mouse = e.getX(); grab(second(mouse)); return; }
                    pressed = e.getX(); aside = pressed - x(dragged.start); moved = false;
                    free = Math.abs(x(dragged.start) - x(line())) > STICK; // one that is on the line already has to come off first
                    int i = rows.indexOf(dragged);
                    table.setRowSelectionInterval(i, i);
                }
                @Override public void mouseDragged(MouseEvent e) {
                    if (dragged == null) { if (held && (moved |= Math.abs(e.getX() - mouse) > 3)) { mouse = e.getX(); drag(second(inside(mouse))); } return; }
                    if (!moved && Math.abs(e.getX() - pressed) <= 3) return; // only a click so far
                    moved = true;
                    int to = e.getX() - aside;
                    boolean on = Math.abs(to - x(line())) <= STICK;
                    free |= !on;
                    shift(dragged, on && free ? line() : second(to));
                    note.setText(Math.abs(dragged.start - line()) < 0.0002 ? "The cut is on the line." : " ");
                    int i = rows.indexOf(dragged);
                    model.fireTableRowsUpdated(Math.max(0, i - 1), i);
                    edited = true;
                    Cutter.this.repaint();
                }
                @Override public void mouseReleased(MouseEvent e) { if (held) { held = false; drop(); return; } if (dragged == null) return; Row r = dragged; dragged = null; if (moved) { changed(r); refresh(); } else go(r.start); aim(false); } // the line stays where it is, unless the cut was only clicked
                @Override public void mouseExited(MouseEvent e) { if (!near) hover(null); }
                @Override public void mouseMoved(MouseEvent e) { if (!near) hover(e); setCursor(Cursor.getPredefinedCursor(near && under(e) != null ? Cursor.E_RESIZE_CURSOR : Cursor.HAND_CURSOR)); }
            };
            addMouseListener(m); addMouseMotionListener(m);
            if (near) addMouseWheelListener(e -> { if (!held && dragged == null && e.getWheelRotation() != 0) zoom(e.getWheelRotation() > 0 ? 1 : -1, e.getX()); });
        }

        /** The comments have their own way to show, which doesn't wait. */
        @Override public String getToolTipText(MouseEvent e) { return lit.isEmpty() ? super.getToolTipText(e) : null; }

        private static final int STICK = 8; // so many pixels from the line, a dragged cut jumps onto it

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
            if (!near && !lit.isEmpty()) { int x = x(lit.get(0).at()); g.setColor(Ui.BG); g.fillOval(x - 7, h - 15, 15, 15); g.setColor(Ui.CHAT); g.fillOval(x - 5, h - 13, 11, 11); }
            g.setColor(new Theme.Shade(0xD9480F, 0xFACC15));
            g.fillRect(x(at), 0, 2, h);
            g.setColor(Ui.LINE); g.drawRect(0, 0, w - 1, h - 1);
            g.dispose();
        }
    }
}
