package mixcarver;

import mixcarver.Model.*;
import mixcarver.Pictures.Song;

import javax.swing.*;
import javax.swing.border.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** The window: files on the left, the songs in them on the right with the stem options under them, saving at the bottom. */
public final class App extends Ui implements StemsBar.Host {
    static final int MIN_W = 1160, MIN_H = 780, LIMIT = 1000;

    final ExecutorService pool = Executors.newFixedThreadPool(4, r -> { Thread t = new Thread(r); t.setDaemon(true); return t; });

    JFrame frame;
    JSplitPane panes;
    final ItemModel itemModel = new ItemModel();
    Grid files;
    JLabel itemStatus;

    List<Item> chosen = List.of(); // files selected on the left
    Item item;                     // the only one selected, or null
    boolean filling;               // true while code, not the user, changes the detail fields
    JLabel art, detailHead, songHint;
    JTextField fArtist, fTitle, fAlbum;
    JCheckBox cutBox;
    JComboBox<String> useBox;
    final SongModel songModel = new SongModel();
    Grid songs;
    JButton pasteBtn, loadBtn, swapBtn, addBtn, delBtn, allBtn, artBtn, allFilesBtn;
    StemsBar stems;

    JTextField outDir;
    JCheckBox splitBox, fullBox, skipBox, squareBox;
    JComboBox<Exporter.Format> formatBox;
    JComboBox<Cover.Mode> artBox;
    JComboBox<String> patternBox;
    JSpinner shift;
    JButton saveBtn, cancelBtn, engineBtn, logBtn;
    JProgressBar progress;
    JLabel progressLabel;
    JTextArea log;
    JComponent logPane;
    final Pictures pictures = new Pictures(this::mode, this::repaintTables, this::log, prefs);
    volatile boolean cancel, busy;

    public static void main(String[] args) {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        Theme.start();
        SwingUtilities.invokeLater(() -> new App().start(Arrays.stream(args).map(Paths::get).toList()));
    }

    void start(List<Path> in) {
        ToolTipManager.sharedInstance().setDismissDelay(60000);
        editMenus();
        frame = new JFrame("Mixcarver");
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.setIconImages(List.of(icon(64), icon(32), icon(16)));
        stems = new StemsBar(this, prefs);
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG);
        root.add(header(), BorderLayout.NORTH);
        panes = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, true, itemPanel(), songPanel());
        panes.setBorder(new EmptyBorder(12, 12, 0, 12));
        panes.setOpaque(false);
        panes.setDividerSize(10);
        panes.setDividerLocation(prefs.getInt("split1", 430));
        ((javax.swing.plaf.basic.BasicSplitPaneUI) panes.getUI()).getDivider().setBorder(null);
        root.add(panes, BorderLayout.CENTER);
        root.add(bottomPanel(), BorderLayout.SOUTH);
        TransferHandler drop = new Drop();
        for (JComponent c : List.of(root, files, songs, log)) c.setTransferHandler(drop);
        frame.setContentPane(root);
        bounds();
        choose();
        updateButtons();
        updateEngine();
        frame.setVisible(true);
        if (!in.isEmpty()) add(in);
    }

    void bounds() {
        frame.setMinimumSize(new Dimension(MIN_W, MIN_H));
        GraphicsConfiguration gc = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration();
        Rectangle r = gc.getBounds();
        Insets s = Toolkit.getDefaultToolkit().getScreenInsets(gc);
        Rectangle work = new Rectangle(r.x + s.left, r.y + s.top, r.width - s.left - s.right, r.height - s.top - s.bottom);
        int w = clamp(prefs.getInt("winW", 1360), MIN_W, work.width), h = clamp(prefs.getInt("winH", 880), MIN_H, work.height);
        int x = prefs.getInt("winX", Integer.MIN_VALUE), y = prefs.getInt("winY", 0);
        frame.setSize(w, h);
        if (x == Integer.MIN_VALUE) frame.setLocationRelativeTo(null);
        else frame.setLocation(clamp(x, work.x, work.x + work.width - w), clamp(y, work.y, work.y + work.height - h));
        if (prefs.getBoolean("winMax", false)) frame.setExtendedState(JFrame.MAXIMIZED_BOTH);
        frame.addWindowListener(new WindowAdapter() { @Override public void windowClosing(WindowEvent e) { close(); } });
    }

    static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(Math.max(lo, hi), v)); }

    void close() {
        if (busy && JOptionPane.showConfirmDialog(frame, "Work is still running. Stop it and close?", "Close", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        boolean max = (frame.getExtendedState() & JFrame.MAXIMIZED_BOTH) != 0;
        prefs.putBoolean("winMax", max);
        if (!max) {
            Rectangle b = frame.getBounds();
            prefs.putInt("winX", b.x); prefs.putInt("winY", b.y); prefs.putInt("winW", b.width); prefs.putInt("winH", b.height);
        }
        prefs.putInt("split1", panes.getDividerLocation());
        saveOptions();
        frame.setVisible(false);
        cancel = true;
        // Give running work a moment to stop its helper programs and clear its temporary files.
        new Thread(() -> {
            for (int i = 0; busy && i < 100; i++) try { Thread.sleep(100); } catch (InterruptedException e) { break; }
            System.exit(0);
        }).start();
    }

    /** Accepts files and folders dropped anywhere on the window. */
    final class Drop extends TransferHandler {
        @Override public boolean canImport(TransferSupport s) { return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor); }
        @Override public boolean importData(TransferSupport s) {
            try {
                List<Path> in = new ArrayList<>();
                for (Object f : (List<?>) s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor)) in.add(((File) f).toPath());
                add(in);
                return true;
            } catch (Exception e) { return false; }
        }
    }

    // =========================================================================== panels

    JComponent header() {
        JPanel h = new JPanel(new BorderLayout(16, 0));
        h.setBackground(CARD);
        h.setBorder(new EmptyBorder(12, 20, 12, 20));
        h.add(new JLabel(new ImageIcon(new Sharp(56, Ui::icon))), BorderLayout.WEST);
        JLabel t = new JLabel("Mixcarver");
        t.setFont(font(Font.BOLD, 24)); t.setForeground(NAVY);
        JLabel s = muted("Cut long mixes into tagged tracks, and split songs into stems");
        s.setFont(font(Font.PLAIN, 13));
        JPanel text = new JPanel(new GridLayout(2, 1));
        text.setOpaque(false);
        text.add(t); text.add(s);
        h.add(text, BorderLayout.CENTER);
        engineBtn = small("Get ffmpeg", e -> installEngine());
        JPanel right = new JPanel(new GridBagLayout());
        right.setOpaque(false);
        right.add(row(Theme.button(), engineBtn));
        h.add(right, BorderLayout.EAST);
        JPanel all = new JPanel(new BorderLayout());
        all.add(h, BorderLayout.CENTER); all.add(new Stripes(), BorderLayout.SOUTH);
        return all;
    }

    JComponent itemPanel() {
        files = new Grid(itemModel, Set.of(0, 1), (r, c, e) -> {
            Item it = itemModel.rows.get(r);
            if (c == 0) { boolean on = !it.checked; for (int i : files.about(r)) itemModel.check(itemModel.rows.get(i), on); stemsChanged(); }
            else if (it.detailed) picture(new Song(it, null), files, c, r, e);
        });
        width(files, 0, 34, 34); width(files, 1, 48, 48); width(files, 3, 64, 76);
        files.getColumnModel().getColumn(1).setCellRenderer(Grid.picture());
        files.getColumnModel().getColumn(2).setCellRenderer(Grid.two());
        files.getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) choose(); });
        files.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("DELETE"), "remove");
        files.getActionMap().put("remove", new AbstractAction() { public void actionPerformed(ActionEvent e) { remove(); } });
        itemModel.addTableModelListener(e -> { updateButtons(); if (allFilesBtn != null) allFilesBtn.setVisible(itemModel.rows.size() > 1); });
        JPanel tools = row(small("Add files…", e -> addFiles()), small("Add folder…", e -> addFolder()), small("Remove", e -> remove()), Box.createHorizontalGlue());
        itemStatus = Ui.status("Add files, or drop files and folders anywhere here.");
        allFilesBtn = small("Select all", e -> files.selectAll());
        allFilesBtn.setToolTipText("Select every file, to cut or split them. Tick decides what is saved");
        allFilesBtn.setVisible(false);
        JPanel foot = new JPanel(new BorderLayout(8, 0));
        foot.setOpaque(false);
        foot.add(itemStatus, BorderLayout.CENTER);
        foot.add(row(small("Tick all", e -> itemModel.tick(true)), small("Clear ticks", e -> itemModel.tick(false)), allFilesBtn), BorderLayout.EAST);
        return card("1", "Files", tools, scroll(files), foot);
    }

    /** Left click shows the picture large, right click offers the choices. */
    void picture(Song s, Grid g, int c, int row, MouseEvent e) {
        if (SwingUtilities.isRightMouseButton(e) || c < 0) { pictures.menu(s, g, e.getX(), e.getY(), frame); return; }
        int[] at = {row};
        pictures.open(s, frame, d -> {
            int n = at[0] + d;
            if (n < 0 || n >= g.getRowCount()) return null;
            Song x = g == songs ? songModel.rows.get(n) : new Song(itemModel.rows.get(n), null);
            if (!x.item().detailed) return null;
            at[0] = n;
            g.scrollRectToVisible(g.getCellRect(n, 0, true));
            return x;
        });
    }

    JComponent songPanel() {
        art = new JLabel(Pictures.NOTHING, SwingConstants.CENTER);
        detailHead = new JLabel(" ");
        detailHead.setFont(font(Font.BOLD, 14)); detailHead.setForeground(NAVY);
        detailHead.setMinimumSize(new Dimension(10, 20));
        fArtist = field(); fTitle = field(); fAlbum = field();
        onEdit(fArtist, s -> item.artist = s);
        onEdit(fTitle, s -> item.title = s);
        onEdit(fAlbum, s -> item.album = s);
        fAlbum.setToolTipText("For a mix, this names its folder and becomes the album of every track. If empty, the title is used");
        JPanel f = new JPanel(new GridBagLayout());
        f.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.HORIZONTAL; c.insets = new Insets(2, 0, 2, 6);
        c.gridwidth = 6; c.weightx = 1; f.add(detailHead, c);
        c.gridy = 1; c.gridwidth = 1;
        for (Object[] x : new Object[][]{{"Artist", fArtist, 1.0}, {"Title", fTitle, 1.6}, {"Album", fAlbum, 1.0}}) {
            c.weightx = 0; f.add(muted((String) x[0]), c);
            c.weightx = (Double) x[2]; f.add((Component) x[1], c);
        }

        cutBox = check("Cut into tracks", false);
        cutBox.addActionListener(e -> { if (item != null) { item.cutChoice = cutBox.isSelected(); moveStems(item); itemModel.refresh(); choose(); } });
        useBox = new JComboBox<>();
        useBox.setFont(font(Font.PLAIN, 12));
        useBox.setMaximumSize(new Dimension(130, 26));
        useBox.setToolTipText("Where the timestamps came from");
        useBox.addActionListener(e -> { if (!filling && item != null && useBox.getSelectedItem() != null) { item.use = (String) useBox.getSelectedItem(); item.edited = true; choose(); itemModel.refresh(); } });
        pasteBtn = small("Paste timestamps…", e -> pasteTimes());
        loadBtn = small("Load .cue…", e -> loadTimes());
        loadBtn.setToolTipText("Use a cue sheet or a text file with timestamps. One with the same name as the audio file is found by itself");
        swapBtn = small("Swap artist/title", e -> { stopEdit(); for (Mark m : item.marks()) { String a = m.artist; m.artist = m.title; m.title = a; } item.edited = true; songModel.refresh(); });
        swapBtn.setToolTipText("For tracklists written as \"Title - Artist\"");
        addBtn = small("+", e -> addMark());
        addBtn.setToolTipText("Add a track after the selected one");
        delBtn = small("−", e -> removeMarks());
        delBtn.setToolTipText("Remove the selected tracks (their audio joins the one before)");
        JPanel tools = row(cutBox, muted("using"), useBox, Box.createHorizontalGlue(), pasteBtn, loadBtn, swapBtn, addBtn, delBtn);
        JPanel top = new JPanel(new BorderLayout(0, 8));
        top.setOpaque(false);
        top.add(f, BorderLayout.CENTER); top.add(tools, BorderLayout.SOUTH);

        songs = new Grid(songModel, Set.of(0, 1, 7), (r, k, e) -> {
            Song s = songModel.rows.get(r);
            if (k == 0) {
                boolean on = !songModel.ticked(s);
                for (int i : songs.about(r)) songModel.tick(songModel.rows.get(i), on);
                stemsChanged();
            } else if (k == 7) {
                if (songs.about(r).length == 1) songs.setRowSelectionInterval(r, r); // so the options below are about this one
                boolean on = !pick(s).on;
                for (int i : songs.about(r)) setStems(songModel.rows.get(i), on);
                stemsChanged();
            } else picture(s, songs, k, r, e);
        });
        width(songs, 0, 34, 34); width(songs, 1, 48, 48); width(songs, 2, 38, 46); width(songs, 3, 70, 84); width(songs, 4, 62, 74);
        songs.getColumnModel().getColumn(1).setCellRenderer(Grid.picture());
        songs.getColumnModel().getColumn(5).setPreferredWidth(150);
        songs.getColumnModel().getColumn(6).setPreferredWidth(210);
        songs.getColumnModel().getColumn(7).setCellRenderer(Grid.chip());
        songs.getColumnModel().getColumn(7).setMinWidth(110); songs.getColumnModel().getColumn(7).setPreferredWidth(180);
        songs.getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) showStems(); });
        songHint = muted(" ");
        songHint.setMinimumSize(new Dimension(10, 16));
        allBtn = small("Select all", e -> { stopEdit(); songs.selectAll(); });
        JPanel hint = new JPanel(new BorderLayout(8, 0));
        hint.setOpaque(false);
        hint.add(songHint, BorderLayout.CENTER); artBtn = small("Find art for all songs…", e -> findArt());
        artBtn.setToolTipText("Search Deezer for every song in every file on the list");
        hint.add(row(artBtn, allBtn), BorderLayout.EAST);
        JPanel foot = new JPanel(new BorderLayout(0, 8));
        foot.setOpaque(false);
        foot.add(hint, BorderLayout.NORTH); foot.add(stems, BorderLayout.CENTER);
        return card("2", "Songs and stems", top, scroll(songs), foot);
    }

    JComponent bottomPanel() {
        JPanel p = new JPanel(new BorderLayout(0, 10));
        p.setBackground(CARD);
        p.setBorder(new CompoundBorder(new MatteBorder(1, 0, 0, 0, LINE), new EmptyBorder(12, 16, 12, 16)));
        outDir = field();
        outDir.setText(prefs.get("outDir", Paths.get(System.getProperty("user.home"), "Music", "Mixcarver").toString()));
        JPanel r1 = new JPanel(new BorderLayout(8, 0));
        r1.setOpaque(false);
        r1.add(label("Save to"), BorderLayout.WEST);
        r1.add(outDir, BorderLayout.CENTER);
        r1.add(row(small("Browse…", e -> chooseFolder()), small("Open folder", e -> { try { openFolder(Paths.get(outDir.getText().trim())); } catch (InvalidPathException x) { log("That isn't a valid folder."); } })), BorderLayout.EAST);

        formatBox = combo(Exporter.Format.values(), "format", 240);
        formatBox.setToolTipText("\"Same as the file\" copies the audio untouched. Uncompressed files (WAV, AIFF) become FLAC, which sounds identical");
        artBox = combo(Cover.Mode.values(), "art", 190);
        artBox.setToolTipText("<html>Deezer looks up a picture for every track of a mix, and for files without a cover.<br>It sends artist names and titles to deezer.com. Files that have a cover keep it.</html>");
        artBox.addActionListener(e -> { itemModel.refresh(); repaintTables(); });
        squareBox = check("Square", prefs.getBoolean("square", false));
        squareBox.setToolTipText("Cut the sides off pictures that aren't square");
        patternBox = new JComboBox<>(new String[]{"{nn} - {artist} - {title}", "{artist} - {title}", "{nn} {title}", "{nn} - {artist} - {title} [{album}]"});
        patternBox.setEditable(true);
        patternBox.setFont(font(Font.PLAIN, 12));
        patternBox.setSelectedItem(prefs.get("pattern", "{nn} - {artist} - {title}"));
        patternBox.setPreferredSize(new Dimension(230, 26)); patternBox.setMaximumSize(new Dimension(260, 28));
        patternBox.setToolTipText("File name. Tokens: {nn} {artist} {title} {album}");
        shift = new JSpinner(new SpinnerNumberModel(0.0, -120.0, 120.0, 0.5));
        shift.setToolTipText("Move every cut by this many seconds");
        shift.setMaximumSize(new Dimension(70, 28));
        shift.addChangeListener(e -> updateButtons());
        JPanel r2 = row(muted("Format"), formatBox, Box.createHorizontalStrut(10), muted("Cover"), artBox, squareBox, Box.createHorizontalStrut(10), muted("Named"), patternBox,
                Box.createHorizontalStrut(10), muted("Shift cuts (s)"), shift, Box.createHorizontalGlue());
        splitBox = check("Cut mixes into tracks", prefs.getBoolean("split", true));
        fullBox = check("Also save the uncut mix, with chapters and .cue", prefs.getBoolean("full", false));
        skipBox = check("Skip files already saved", prefs.getBoolean("skip", true));
        splitBox.addActionListener(e -> { fullBox.setEnabled(splitBox.isSelected()); itemModel.refresh(); choose(); });
        fullBox.setEnabled(splitBox.isSelected());
        fullBox.addActionListener(e -> updateButtons());
        JPanel r3 = row(splitBox, Box.createHorizontalStrut(14), fullBox, Box.createHorizontalStrut(14), skipBox, Box.createHorizontalGlue());

        saveBtn = new MainButton("Save");
        saveBtn.addActionListener(e -> save());
        cancelBtn = small("Cancel", e -> { cancel = true; progressLabel.setText("Cancelling…"); });
        cancelBtn.setEnabled(false);
        progress = new JProgressBar(0, 1000);
        progress.setPreferredSize(new Dimension(200, 10));
        progressLabel = muted("Ready.");
        JPanel pr = new JPanel(new BorderLayout(0, 4));
        pr.setOpaque(false);
        pr.add(progressLabel, BorderLayout.NORTH); pr.add(progress, BorderLayout.CENTER);
        JPanel r4 = new JPanel(new BorderLayout(12, 0));
        r4.setOpaque(false);
        r4.add(row(saveBtn, cancelBtn), BorderLayout.WEST); r4.add(pr, BorderLayout.CENTER);
        logBtn = small("Show log", e -> showLog(!logPane.isVisible()));
        r4.add(row(logBtn), BorderLayout.EAST);
        log = new JTextArea(5, 40);
        log.setEditable(false);
        log.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JPanel rows = new JPanel();
        rows.setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        for (JComponent c : List.of(r1, r2, r3, r4)) { c.setAlignmentX(0); rows.add(c); rows.add(Box.createVerticalStrut(8)); }
        p.add(rows, BorderLayout.NORTH);
        logPane = scroll(log);
        p.add(logPane, BorderLayout.CENTER);
        showLog(prefs.getBoolean("log", false));
        return p;
    }

    void showLog(boolean on) {
        logPane.setVisible(on);
        logBtn.setText(on ? "Hide log" : "Show log");
        prefs.putBoolean("log", on);
        frame.revalidate();
    }

    Cover.Mode mode() { return artBox == null ? Cover.Mode.OWN : (Cover.Mode) artBox.getSelectedItem(); }

    /** Every song in every file: the tracks of the mixes that get cut, and the other files themselves. */
    List<Song> everySong() {
        List<Song> all = new ArrayList<>();
        for (Item i : itemModel.rows) if (i.detailed) { if (cutting(i)) i.marks().forEach(m -> all.add(new Song(i, m))); else all.add(new Song(i, null)); }
        return all;
    }

    void findArt() {
        stopEdit();
        List<Song> all = everySong();
        if (all.isEmpty()) { songHint.setText("Add some files first."); return; }
        long have = all.stream().filter(s -> s.mark() == null && s.item().art != null).count();
        JComboBox<Cover.Mode> kind = new JComboBox<>(new Cover.Mode[]{Cover.Mode.ARTIST, Cover.Mode.RELEASE});
        kind.setSelectedItem(mode().online() ? mode() : Cover.Mode.RELEASE);
        JCheckBox over = check("Also replace the covers " + (have == 1 ? "1 file already has" : have + " files already have"), false);
        over.setOpaque(false);
        over.setVisible(have > 0);
        Object[] body = {"Search Deezer for " + (all.size() == 1 ? "1 song" : all.size() + " songs") + "?\nThis sends their artist names and titles to deezer.com.\nPictures you chose yourself are kept.", kind, over}, buttons = {"Find art", "Cancel"};
        if (JOptionPane.showOptionDialog(frame, body, "Find art", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, buttons, buttons[0]) != 0) return;
        findArt(all, (Cover.Mode) kind.getSelectedItem(), over.isSelected());
    }

    void findArt(List<Song> all, Cover.Mode kind, boolean replace) {
        if (replace) for (Song s : all) if (s.cover().pick == Cover.Pick.AUTO && s.mark() == null && s.item().art != null) { s.cover().pick = Cover.Pick.DEEZER; s.item().edited = true; }
        artBox.setSelectedItem(kind);
        artBtn.setEnabled(false);
        pictures.all(all, (finished, done, n, found) -> {
            artBtn.setEnabled(finished);
            itemStatus.setText(!finished ? "Finding art: " + done + " of " + n : n == 0 ? "Every file already has a cover." : "Found art for " + found + " of " + n + (n == 1 ? " song" : " songs"));
            if (finished) log(itemStatus.getText());
        });
    }

    void repaintTables() { if (files != null) files.repaint(); if (songs != null) songs.repaint(); }

    // =========================================================================== files

    void addFiles() {
        List<String> ext = new ArrayList<>(Media.AUDIO);
        ext.add("cue");
        addPicked(Picker.files(frame, "Add files", musicFolder(), true, "Audio files and cue sheets", ext));
    }

    void addFolder() { addPicked(Picker.folders(frame, "Add everything in a folder", musicFolder(), true)); }

    private String musicFolder() { return prefs.get("inDir", Paths.get(System.getProperty("user.home"), "Music").toString()); }

    private void addPicked(List<Path> in) {
        if (in.isEmpty()) return;
        if (in.get(0).getParent() != null) prefs.put("inDir", in.get(0).getParent().toString());
        add(in);
    }

    void add(List<Path> in) {
        itemStatus.setText("Looking for audio files…");
        pool.submit(() -> {
            List<Path> found = Media.collect(in, LIMIT);
            SwingUtilities.invokeLater(() -> {
                Set<Path> have = new HashSet<>();
                itemModel.rows.forEach(i -> have.add(i.file));
                List<Item> fresh = found.stream().filter(p -> !have.contains(p)).map(Item::new).toList();
                int at = itemModel.rows.size();
                itemModel.rows.addAll(fresh);
                itemModel.fireTableDataChanged();
                if (!fresh.isEmpty()) files.setRowSelectionInterval(at, at);
                count(found.isEmpty() ? "No audio files found there." : null);
                read(fresh);
            });
        });
    }

    void count(String note) {
        int n = itemModel.rows.size();
        itemStatus.setText(note != null ? note : n == 0 ? "Add files, or drop files and folders anywhere here." : n + (n == 1 ? " file" : " files"));
    }

    /** Reads tags and timestamps in the background, a few files at a time. */
    void read(List<Item> items) {
        if (!Tools.missing().isEmpty()) { if (!items.isEmpty()) { itemStatus.setText("Press \"Get ffmpeg\" (top right) to read these files."); if (!busy) installEngine(); } return; }
        for (Item it : items) {
            pool.submit(() -> {
                try { Media.read(it, () -> false); } catch (Exception ex) { it.error = String.valueOf(ex.getMessage()); }
                SwingUtilities.invokeLater(() -> {
                    if (it.error != null) it.checked = false;
                    itemModel.refresh();
                    if (chosen.contains(it)) choose();
                });
            });
        }
    }

    void remove() {
        if (busy) return;
        List<Item> gone = Arrays.stream(files.getSelectedRows()).mapToObj(itemModel.rows::get).toList();
        itemModel.rows.removeAll(gone);
        itemModel.fireTableDataChanged();
        choose();
        count(null);
    }

    // =========================================================================== songs

    boolean cutting(Item i) { return i.cut() && splitBox.isSelected(); }

    /** Shows the songs of the files selected on the left, keeping the selection on the right where possible. */
    void choose() {
        stopEdit();
        Set<Object> keep = new HashSet<>();
        for (int r : songs.getSelectedRows()) keep.add(id(songModel.rows.get(r)));
        chosen = Arrays.stream(files.getSelectedRows()).filter(r -> r < itemModel.rows.size()).mapToObj(itemModel.rows::get).toList();
        item = chosen.size() == 1 ? chosen.get(0) : null;
        songModel.fill(chosen);
        for (int r = 0; r < songModel.rows.size(); r++) if (keep.contains(id(songModel.rows.get(r))) || songModel.rows.size() == 1) songs.addRowSelectionInterval(r, r);
        fields();
        showStems();
    }

    private static Object id(Song s) { return s.mark() == null ? s.item() : s.mark(); }

    void fields() {
        Item it = item;
        filling = true;
        try {
            boolean has = it != null && it.detailed, marks = has && !it.marks().isEmpty();
            detailHead.setText(it != null ? it.file.getFileName() + (has ? "  ·  " + Exporter.hms(it.duration) : "") : chosen.isEmpty() ? "Nothing selected" : chosen.size() + " files selected");
            JTextField[] fs = {fArtist, fTitle, fAlbum};
            String[] v = has ? new String[]{it.artist, it.title, it.album} : new String[]{"", "", ""};
            for (int i = 0; i < 3; i++) if (!fs[i].getText().equals(v[i])) { fs[i].setText(v[i]); fs[i].setCaretPosition(0); }
            for (JComponent c : List.of(fArtist, fTitle, fAlbum, pasteBtn, loadBtn, addBtn)) c.setEnabled(has);
            useBox.removeAllItems();
            if (has) { it.lists.keySet().forEach(useBox::addItem); useBox.setSelectedItem(it.use); }
            for (JComponent c : List.of(useBox, swapBtn, delBtn)) c.setEnabled(marks && cutting(it));
            cutBox.setEnabled(marks && splitBox.isSelected());
            cutBox.setSelected(has && cutting(it));
            allBtn.setVisible(songModel.rows.size() > 1);
            songHint.setText(it == null ? chosen.isEmpty() ? " " : "All songs in the selected files."
                    : it.error != null ? html("Couldn't read this file: " + it.error) : !has ? "Reading tags and timestamps…"
                    : cutting(it) ? "Double-click to edit. Untick tracks you don't want. Hold Shift or Ctrl to select several."
                    : marks ? "This saves as one file. Tick \"Cut into tracks\" to cut it at its timestamps."
                    : "No timestamps found, so this saves as one file. Paste or load a tracklist to cut it.");
        } finally { filling = false; }
    }

    void pasteTimes() {
        Item it = item;
        JTextArea a = new JTextArea(18, 60);
        a.setFont(font(Font.PLAIN, 13));
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.add(muted("One track per line, such as \"3:20 Artist - Title\". Track lengths work too if they add up to the whole file."), BorderLayout.NORTH);
        p.add(scroll(a), BorderLayout.CENTER);
        a.addAncestorListener(new javax.swing.event.AncestorListener() {
            public void ancestorAdded(javax.swing.event.AncestorEvent e) { a.requestFocusInWindow(); }
            public void ancestorRemoved(javax.swing.event.AncestorEvent e) { }
            public void ancestorMoved(javax.swing.event.AncestorEvent e) { }
        });
        if (JOptionPane.showConfirmDialog(frame, p, "Paste timestamps", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        useText(it, a.getText(), "Pasted");
    }

    void loadTimes() {
        Item it = item;
        List<Path> p = Picker.files(frame, "Load a tracklist", it.file.getParent().toString(), false, "Cue sheets and text files", List.of("cue", "txt"));
        if (p.isEmpty()) return;
        try { useText(it, Media.text(p.get(0)), "Loaded"); } catch (IOException ex) { log("Couldn't read that file: " + ex.getMessage()); }
    }

    /** Takes a cue sheet or any text with timestamps. */
    boolean useText(Item it, String text, String name) {
        List<Mark> m = Media.cue(text).values().stream().filter(l -> l.size() >= 2).findFirst().map(l -> Media.fill(l, it)).orElseGet(() -> Timestamps.parse(text, it.duration, it.artist));
        if (m.size() < 2) { JOptionPane.showMessageDialog(frame, "No list of at least two timestamps was found there.", "Timestamps", JOptionPane.INFORMATION_MESSAGE); return false; }
        setMarks(it, m, name);
        return true;
    }

    void setMarks(Item it, List<Mark> m, String name) {
        it.lists.put(name, new ArrayList<>(m));
        it.use = name; it.cutChoice = true; it.edited = true;
        moveStems(it);
        itemModel.refresh();
        choose();
    }

    void addMark() {
        stopEdit();
        if (!cutting(item)) {
            if (item.marks().isEmpty()) setMarks(item, List.of(new Mark(0, item.artist, "Track 1"), new Mark(Math.floor(item.duration / 2), item.artist, "Track 2")), "By hand");
            else { item.cutChoice = true; moveStems(item); itemModel.refresh(); choose(); }
            return;
        }
        List<Mark> ms = item.marks();
        int r = songs.getSelectedRow() < 0 ? ms.size() - 1 : songs.getSelectedRow();
        double from = ms.get(r).start, to = r + 1 < ms.size() ? ms.get(r + 1).start : item.duration;
        Mark m = new Mark(Math.floor((from + to) / 2), ms.get(r).artist, "New track");
        ms.add(r + 1, m);
        item.edited = true;
        songs.clearSelection();
        choose();
        songs.setRowSelectionInterval(r + 1, r + 1);
        itemModel.refresh();
    }

    void removeMarks() {
        stopEdit();
        int[] rs = songs.getSelectedRows();
        if (rs.length == 0) { songHint.setText("Select the tracks to remove first."); return; }
        for (int i = rs.length - 1; i >= 0; i--) item.marks().remove(rs[i]);
        item.edited = true;
        choose();
        itemModel.refresh();
    }

    void stopEdit() { if (songs != null && songs.isEditing()) songs.getCellEditor().stopCellEditing(); }

    void onEdit(JTextField f, Consumer<String> set) {
        f.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            void ch() { if (!filling && item != null) { set.accept(f.getText().trim()); item.edited = true; itemModel.refresh(); songModel.refresh(); } }
            public void insertUpdate(javax.swing.event.DocumentEvent e) { ch(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { ch(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { ch(); }
        });
    }

    // =========================================================================== stems

    static Stems.Pick pick(Song s) { return s.mark() == null ? s.item().stems : s.mark().stems; }

    /** The songs of a file that will be saved, or the file itself. */
    List<Stems.Pick> picks(Item i) { return cutting(i) ? i.marks().stream().filter(m -> m.on).map(m -> m.stems).toList() : List.of(i.stems); }

    void setStems(Song s, boolean on) {
        stems.set(List.of(pick(s)), on);
        if (on && s.mark() != null) { s.mark().on = true; s.item().checked = true; } // a track has to be cut out before it can be split
    }

    /** Keeps the choice when a file changes between being cut and being saved whole. */
    void moveStems(Item i) {
        if (i.marks().isEmpty()) return;
        List<Stems.Pick> tracks = i.marks().stream().map(m -> m.stems).toList();
        if (cutting(i) && i.stems.on && tracks.stream().noneMatch(p -> p.on)) { tracks.forEach(p -> { p.on = true; p.recipe = i.stems.recipe; }); i.checked = true; }
        if (!cutting(i)) tracks.stream().filter(p -> p.on).findFirst().ifPresent(p -> { i.stems.on = true; i.stems.recipe = p.recipe; });
    }

    /** Tells the bar which songs its options are about. */
    void showStems() { stems.show(Arrays.stream(songs.getSelectedRows()).mapToObj(r -> pick(songModel.rows.get(r))).toList(), songModel.rows.size()); }

    public JFrame frame() { return frame; }
    public boolean busy() { return busy; }
    public java.util.function.BooleanSupplier cancel() { return () -> cancel; }
    public void installStems() { if (!busy) task(() -> { Stems.install(this::status, () -> cancel); return "Stems are ready."; }, null); }

    /** Something about ticks or stems changed. */
    public void stemsChanged() {
        for (int r : songs.getSelectedRows()) { Song s = songModel.rows.get(r); if (s.mark() != null && s.mark().stems.on) { s.mark().on = true; s.item().checked = true; } }
        itemModel.refresh();
        songModel.refresh();
        showStems();
    }

    // =========================================================================== saving

    List<Item> ticked() { return itemModel.rows.stream().filter(i -> i.checked && i.detailed).toList(); }

    /** Stems switched on for a file that isn't itself ticked: the original is split where it is. */
    List<Item> alone() { return itemModel.rows.stream().filter(i -> i.detailed && !i.checked && !cutting(i) && i.stems.on).toList(); }

    Exporter.Options options() {
        Exporter.Options o = new Exporter.Options();
        o.format = (Exporter.Format) formatBox.getSelectedItem();
        o.art = mode(); o.square = squareBox.isSelected();
        o.pattern = String.valueOf(patternBox.getSelectedItem());
        if (!o.pattern.contains("{title}")) o.pattern += " {title}";
        o.split = splitBox.isSelected(); o.full = fullBox.isSelected(); o.skip = skipBox.isSelected();
        o.shift = ((Number) shift.getValue()).doubleValue();
        return o;
    }

    void updateButtons() {
        if (saveBtn == null) return;
        Exporter.Options o = options();
        List<Item> work = ticked();
        int n = work.stream().mapToInt(i -> Exporter.count(i, o)).sum(), k = (int) work.stream().flatMap(i -> picks(i).stream()).filter(p -> p.on).count() + alone().size();
        String save = "Save " + n + (n == 1 ? " file" : " files"), split = "plit " + k + (k == 1 ? " song" : " songs");
        saveBtn.setText(n == 0 && k == 0 ? "Save" : n == 0 ? "S" + split : k == 0 ? save : save + ", s" + split);
        saveBtn.setEnabled(!busy && n + k > 0 && Tools.missing().isEmpty());
    }

    void setBusy(boolean b) { busy = b; if (b) cancel = false; cancelBtn.setEnabled(b); updateButtons(); updateEngine(); stems.refresh(); }

    void saveOptions() {
        prefs.put("outDir", outDir.getText().trim());
        prefs.put("format", ((Enum<?>) formatBox.getSelectedItem()).name());
        stems.save();
        prefs.put("art", mode().name());
        prefs.putBoolean("square", squareBox.isSelected());
        prefs.put("pattern", String.valueOf(patternBox.getSelectedItem()));
        prefs.putBoolean("split", splitBox.isSelected()); prefs.putBoolean("full", fullBox.isSelected()); prefs.putBoolean("skip", skipBox.isSelected());
    }

    void save() {
        stopEdit();
        List<Item> work = ticked(), alone = alone();
        if (work.isEmpty() && alone.isEmpty()) return;
        Exporter.Options o = options();
        try { o.outDir = Paths.get(outDir.getText().trim()); } catch (InvalidPathException e) { log("That isn't a valid folder."); return; }
        if (!o.outDir.isAbsolute()) { log("Choose a full folder path, such as D:\\Music."); return; }
        saveOptions();
        int go = !alone.isEmpty() || work.stream().flatMap(i -> picks(i).stream()).anyMatch(p -> p.on) ? stems.ready() : 1;
        if (go != 0 && go != 1) return;
        Set<Path> used = new HashSet<>();
        itemModel.rows.forEach(i -> used.add(Paths.get(i.file.toString().toLowerCase(Locale.ROOT))));
        String look = o.art + " " + o.square;
        Path[] open = {null};
        task(() -> {
            int ok = 0, bad = 0;
            List<Stems.Job> split = new ArrayList<>();
            for (int i = 0; i < work.size() && !cancel; i++) {
                Item it = work.get(i);
                String tag = "[" + (i + 1) + "/" + work.size() + "] " + it.name;
                log(tag);
                double done = i;
                if (it.savedLook != null && !it.savedLook.equals(look)) it.edited = true;
                try {
                    for (Exporter.Saved s : Exporter.export(it, o, used, this::log, (m, f) -> status(tag + "  ·  " + m, f < 0 ? -1 : (done + f) / work.size()), () -> cancel)) {
                        Stems.Pick p = s.mark() != null ? s.mark().stems : o.split && it.cut() ? null : it.stems;
                        if (p != null && p.on) split.add(new Stems.Job(s.file(), p.recipe));
                    }
                    it.edited = false; // saved now, so the next run may skip it
                    it.savedLook = look;
                    ok++;
                } catch (IOException ex) { bad++; log("  FAILED: " + ex.getMessage()); }
            }
            for (Item it : alone) split.add(new Stems.Job(it.file, it.stems.recipe));
            int n = go != 0 || cancel ? 0 : stems.run(split, o.skip);
            open[0] = work.isEmpty() ? alone.get(0).file.resolveSibling("Stems") : ok == 0 ? null : work.size() == 1 ? o.last : o.outDir;
            String m = o.written > 0 ? "Saved " + o.written + (o.written == 1 ? " file" : " files") : "";
            if (n > 0) m += (m.isEmpty() ? "Split " : " and split ") + n + (n == 1 ? " song" : " songs") + " into stems";
            m = m.isEmpty() ? bad > 0 || n < 0 ? "Nothing was saved." : "Nothing new to do: everything was already saved." : m + ".";
            return m + (bad == 0 ? "" : " " + bad + (bad == 1 ? " file" : " files") + " failed (see the log).") + (n < 0 ? " Making stems failed (see the log)." : "");
        }, m -> finished(m, open[0]));
    }

    void finished(String m, Path folder) {
        Object[] o = folder == null ? new Object[]{"Close"} : new Object[]{"Open folder", "Close"};
        int r = JOptionPane.showOptionDialog(frame, m, "Finished", JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null, o, o[0]);
        if (r == 0 && folder != null) openFolder(folder);
    }

    /** Runs a job in the background with the progress bar and Cancel button. then gets its message if it wasn't stopped. */
    void task(Callable<String> job, Consumer<String> then) {
        setBusy(true);
        pool.submit(() -> {
            String r;
            boolean good = false;
            try { r = job.call(); good = true; } catch (InterruptedException e) { r = "Cancelled."; } catch (Exception e) { r = "Failed: " + (e.getMessage() == null ? e : e.getMessage()); }
            String end = r;
            boolean full = good;
            SwingUtilities.invokeLater(() -> {
                boolean stopped = cancel;
                setBusy(false);
                progress.setIndeterminate(false); progress.setValue(full && !stopped ? 1000 : 0);
                progressLabel.setText(stopped ? "Cancelled." : end); log(stopped ? "Cancelled." : end);
                if (full && !stopped && then != null) then.accept(end);
            });
        });
    }

    public void status(String text, double f) {
        SwingUtilities.invokeLater(() -> {
            if (cancel) return;
            progressLabel.setText(text);
            progress.setIndeterminate(f < 0);
            if (f >= 0) progress.setValue((int) (f * 1000));
        });
    }

    public void log(String s) { SwingUtilities.invokeLater(() -> { log.append(s + "\n"); log.setCaretPosition(log.getDocument().getLength()); if (s.contains("FAILED") && !logPane.isVisible()) showLog(true); }); }

    void chooseFolder() {
        List<Path> p = Picker.folders(frame, "Save to", outDir.getText().trim(), false);
        if (!p.isEmpty()) { outDir.setText(p.get(0).toString()); saveOptions(); }
    }

    void openFolder(Path p) {
        try { Files.createDirectories(p); Desktop.getDesktop().open(p.toFile()); } catch (Exception ex) { log("Couldn't open the folder: " + ex.getMessage()); }
    }

    void updateEngine() { engineBtn.setVisible(!Tools.missing().isEmpty()); engineBtn.setEnabled(!busy); }

    void installEngine() {
        String m = "Mixcarver uses ffmpeg to read and write audio.\n\nDownload the latest build (about 180 MB) from GitHub?\nIt is checked against its published checksum and saved in\n" + Tools.OWN;
        if (JOptionPane.showConfirmDialog(frame, m, "Get ffmpeg", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        task(() -> {
            Tools.install("ffmpeg", this::status);
            SwingUtilities.invokeLater(() -> { count(null); read(itemModel.rows.stream().filter(i -> !i.detailed && i.error == null).toList()); });
            return "ffmpeg is ready.";
        }, null);
        cancelBtn.setEnabled(false);
    }

    // =========================================================================== tables

    final class ItemModel extends AbstractTableModel {
        final List<Item> rows = new ArrayList<>();
        final String[] cols = {"", "", "Title", "Length"};
        void tick(boolean on) { rows.forEach(i -> check(i, on && i.error == null)); refresh(); songModel.refresh(); showStems(); }
        void check(Item i, boolean on) { if (i.error != null) return; i.checked = on; if (!on && cutting(i)) i.marks().forEach(m -> m.stems.on = false); }
        void refresh() { if (!rows.isEmpty()) fireTableRowsUpdated(0, rows.size() - 1); }
        public int getRowCount() { return rows.size(); }
        public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public Class<?> getColumnClass(int c) { return c == 0 ? Boolean.class : String.class; }
        public Object getValueAt(int r, int c) {
            Item i = rows.get(r);
            return switch (c) {
                case 0 -> i.checked;
                case 1 -> i.detailed ? pictures.small(new Song(i, null)) : Pictures.NOTHING;
                case 2 -> new Grid.Two(i.title, under(i));
                default -> i.duration > 0 ? Exporter.hms(i.duration) : "";
            };
        }

        private String under(Item i) {
            if (i.error != null) return "Couldn't be read";
            if (!i.detailed) return "Reading…";
            long n = picks(i).stream().filter(p -> p.on).count();
            List<String> x = new ArrayList<>();
            if (!i.artist.isBlank()) x.add(i.artist);
            if (cutting(i)) x.add(i.marks().size() + " tracks");
            if (n > 0) x.add(cutting(i) ? n + " into stems" : "stems");
            return x.isEmpty() ? " " : String.join("  ·  ", x);
        }
    }

    /** One row for each song in the selected files: every track of a mix, or the file itself. */
    final class SongModel extends AbstractTableModel {
        final List<Song> rows = new ArrayList<>();
        final String[] cols = {"", "", "#", "Start", "Length", "Artist", "Title", "Stems"};

        void fill(List<Item> items) {
            rows.clear();
            for (Item i : items) if (i.detailed) { if (cutting(i)) i.marks().forEach(m -> rows.add(new Song(i, m))); else rows.add(new Song(i, null)); }
            fireTableDataChanged();
        }
        void refresh() { if (!rows.isEmpty()) fireTableRowsUpdated(0, rows.size() - 1); }
        boolean ticked(Song s) { return s.mark() == null ? s.item().checked : s.mark().on && s.item().checked; }
        void tick(Song s, boolean on) {
            Item i = s.item();
            if (s.mark() == null) { itemModel.check(i, on); return; }
            if (on && !i.checked) { i.marks().forEach(m -> m.on = false); i.checked = true; } // only the ones ticked from here on
            s.mark().on = on;
            if (!on) s.mark().stems.on = false;
            if (i.marks().stream().noneMatch(m -> m.on)) { i.checked = false; i.marks().forEach(m -> m.on = true); }
            i.edited = true;
        }
        public int getRowCount() { return rows.size(); }
        public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public Class<?> getColumnClass(int c) { return c == 0 ? Boolean.class : String.class; }
        @Override public boolean isCellEditable(int r, int c) { return c == 5 || c == 6 || c == 3 && rows.get(r).mark() != null; }
        public Object getValueAt(int r, int c) {
            Song s = rows.get(r);
            Mark m = s.mark();
            return switch (c) {
                case 0 -> ticked(s);
                case 1 -> pictures.small(s);
                case 2 -> m == null ? "" : String.valueOf(s.item().marks().indexOf(m) + 1);
                case 3 -> m == null ? "" : Timestamps.show(m.start);
                case 4 -> {
                    if (m == null) yield Exporter.hms(s.item().duration);
                    List<Mark> ms = s.item().marks();
                    int i = ms.indexOf(m);
                    double e = i + 1 < ms.size() ? ms.get(i + 1).start : s.item().duration;
                    yield e > m.start ? Exporter.hms(e - m.start) : "?";
                }
                case 5 -> Cover.artist(s.item(), m);
                case 6 -> Cover.title(s.item(), m);
                default -> pick(s).on ? new Grid.Chip(true, pick(s).recipe.brief()) : new Grid.Chip(false, "+ Stems");
            };
        }
        @Override public void setValueAt(Object v, int r, int c) {
            if (r >= getRowCount()) return;
            Song s = rows.get(r);
            Mark m = s.mark();
            String x = String.valueOf(v).trim();
            if (x.equals(getValueAt(r, c))) return;
            s.item().edited = true;
            if (c == 3) {
                Double t = Timestamps.parseTime(x);
                if (t == null) return;
                m.start = t;
                s.item().marks().sort(Comparator.comparingDouble(k -> k.start));
                SwingUtilities.invokeLater(App.this::choose);
                return;
            }
            if (m == null) { if (c == 5) s.item().artist = x; else s.item().title = x; fields(); }
            else if (c == 5) m.artist = x; else m.title = x;
            itemModel.refresh();
            refresh();
        }
    }
}
