package mixcarver;

import mixcarver.Model.*;
import mixcarver.Pictures.Song;

import javax.swing.*;
import javax.swing.border.*;
import javax.swing.table.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.prefs.Preferences;

/** The window: links and files, the songs in them, their tracks with the stem options, and saving at the bottom. */
public final class App extends Ui implements StemsBar.Host {
    static final String ONE_TICKED = "Only the linked song is ticked.";
    static final int MIN_W = 1200, MIN_H = 780, MAX_W = 2560, RECENT = 25, LIMIT = 1000;

    final ExecutorService namer = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; });
    final ExecutorService pool = Executors.newFixedThreadPool(4, r -> { Thread t = new Thread(r); t.setDaemon(true); return t; });

    JFrame frame;
    JTextField link;
    final DefaultListModel<Source> sources = new DefaultListModel<>();
    JList<Source> sourceList;
    JLabel sourceStatus;

    final Source files = Source.files(); // always at the top of the list, and only there while it has files
    Source current;
    final ItemModel itemModel = new ItemModel();
    Grid items;
    JLabel itemStatus, helpText;
    JButton retryBtn, browserBtn, setupBtn, removeBtn;
    private Runnable nameRemove;
    String setupError;
    JPanel itemCards;      // the songs, or why there are none
    JButton whyBtn;

    List<Item> chosen = List.of(); // songs selected in the middle
    Item item;                     // the only one selected, or null
    boolean filling;               // true while code, not the user, changes the detail fields
    JLabel detailHead, detailNote, songHint;
    JProgressBar detailBar;
    Item unread;                   // its details were asked for and didn't come
    JTextField fArtist, fTitle, fAlbum;
    JCheckBox cutBox;
    JLabel cutNote, fullNote;
    JButton fullBtn, findBtn;
    JPanel fullRow;
    JComboBox<String> useBox;
    final SongModel songModel = new SongModel();
    Grid songs;
    JTextField siftBox;
    private String unsifted = " "; // what the line under the list said before searching in it
    JButton tracksBtn, listenBtn, pasteBtn, moreBtn, addBtn, delBtn, allBtn, artistBtn, artBtn, allSongsBtn;
    JMenuItem swapItem;
    StemsBar stems;

    JTextField outDir;
    JComboBox<Find> findBox;
    JButton sitesBtn;
    JList<Found> foundList;
    JButton openBtn, nextBtn;
    JCheckBox splitBox, fullBox, skipBox, squareBox, creditBox, packBox, sortBox;
    JTextField packName;
    JComboBox<OnClose> closeBox;
    JLabel savedLabel;
    boolean linkOptions = true; // whether the folder, format and Square below are the ones for links
    JComboBox<Exporter.Format> formatBox;
    JComboBox<Cover.Mode> artBox;
    JComboBox<String> patternBox;
    JSpinner shift;
    Queue queue;                // null if it can't be used
    QueueBox queueBox;
    volatile QueueRun queueRun; // while it runs
    JButton waitBtn, queueBtn;
    JButton downloadBtn, cancelBtn, engineBtn, logBtn;
    JProgressBar progress;
    JLabel progressLabel;
    JTextArea log;
    JComponent logPane;
    final Pictures pictures = new Pictures(this::mode, () -> squareBox != null && squareBox.isSelected(), this::repaintTables, this::log, prefs);
    volatile boolean cancel, busy;
    private Phones phones;

    /** What happens to the work on the list when the app is closed. */
    enum Find {
        SONGS("Songs"), LISTS("Playlists");
        final String label;
        Find(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    enum OnClose {
        ASK("Ask"), KEEP("Keep my work"), CLEAR("Clear my work");
        final String label;
        OnClose(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    private final Session session;
    final Lesson lesson;   // in the tutorial's own window, else null
    final Tour tour;       // everywhere else
    JCheckBox listBox;
    JButton phoneBtn, linkBtn, filesBtn, pluginBtn, stationsBtn;
    StationsBox stationsBox;
    Cutter cutter;         // while it is open
    private javax.swing.Timer autosave;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "autosave"); t.setDaemon(true); return t; });
    private volatile String written = "";   // the work as last handed over for saving

    App() { this(null); }
    /** With a lesson, nothing is kept: no work, and no settings but those of the lesson. */
    App(Lesson l) {
        super(l == null ? Theme.prefs() : l.prefs);
        lesson = l;
        session = l == null ? Session.open() : null;
        if (l == null) { Plugins.log = this::log; Plugins.open(); }
        tour = l == null ? new Tour(this) : null;
    }

    public static void main(String[] args) {
        if (Handover.give(List.of(args), Session.place())) return;
        System.setProperty("awt.useSystemAAFontSettings", "on");
        Os.start(Theme.chosen());
        Theme.start();
        SwingUtilities.invokeLater(() -> new App().start(List.of(args)));
    }

    /** in = links and files to open straight away. */
    void start(List<String> in) {
        ToolTipManager.sharedInstance().setDismissDelay(60000);
        editMenus();
        Thread sweep = new Thread(Tools::sweep, "sweep");
        sweep.setDaemon(true);
        if (lesson == null) sweep.start();
        frame = new JFrame(lesson == null ? "Mixcarver" : "Mixcarver: tutorial");
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.setIconImages(List.of(icon(64), icon(32), icon(16)));
        stems = new StemsBar(this, prefs);
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG);
        root.add(header(), BorderLayout.NORTH);
        Columns columns = new Columns(sourcePanel(), itemPanel(), songPanel(),
                new int[]{220, 330, 580}, new int[]{480, 760, Integer.MAX_VALUE}, new int[]{250, 400},
                new int[]{prefs.getInt("col0", 250), prefs.getInt("col1", 400)},
                w -> { prefs.putInt("col0", w[0]); prefs.putInt("col1", w[1]); });
        columns.setBorder(new EmptyBorder(12, 12, 0, 12));
        JPanel middle = new JPanel(new BorderLayout());
        middle.setOpaque(false);
        middle.add(lesson != null ? lesson.bar : tour.bar, BorderLayout.NORTH); middle.add(columns, BorderLayout.CENTER);
        if (lesson != null) middle.add(lesson.side, BorderLayout.EAST);
        root.add(middle, BorderLayout.CENTER);
        root.add(bottomPanel(), BorderLayout.SOUTH);
        Tips.explain(root);
        frame.setContentPane(root);
        Os.quit(this::close);
        TransferHandler drop = new Drop();
        if (lesson == null) for (JComponent c : List.of(root, sourceList, items, songs, itemCards, log)) c.setTransferHandler(drop);
        bounds();
        loadRecent();
        choose();
        updateButtons();
        frame.setVisible(true);
        link.requestFocusInWindow();
        updateEngine();
        if (lesson == null) phones = new Phones(new Phones.Host() {
            public boolean begin(String what) { return onScreen(() -> { if (busy) return false; setBusy(true); log(what); return true; }); }
            public void end(String what) { onScreen(() -> { setBusy(false); progress.setIndeterminate(false); progress.setValue(0); progressLabel.setText(what); log(what); return true; }); }
            public java.util.function.BooleanSupplier cancel() { return () -> cancel; }
            public void log(String m) { App.this.log(m); }
            public void status(String t, double f) { App.this.status(t, f); }
        }, prefs.getBoolean("phones", false));
        openQueue();
        restore();
        if (current == null) showSource(null);
        pluginsChanged();
        take(in);
        if (session != null) {
            Handover.clear(Session.place());
            new javax.swing.Timer(300, e -> { // what is double-clicked while this window is open
                if (!frame.isVisible()) return; // during the tutorial it opens in a window of its own
                List<String> l = Handover.take(Session.place());
                if (!l.isEmpty()) { front(); take(l); }
            }).start();
        }
        if (tour == null || System.getProperty("mixcarver.settings") == null) Os.files(l -> { if (frame.isVisible()) front(); take(l); });
        if (tour != null) tour.open();
    }

    /** Windows doesn't let a program in the background come forward by asking, but it does let it be on top. */
    private void front() {
        if ((frame.getExtendedState() & JFrame.ICONIFIED) != 0) frame.setExtendedState(frame.getExtendedState() & ~JFrame.ICONIFIED);
        frame.setAlwaysOnTop(true); frame.toFront(); frame.setAlwaysOnTop(false);
    }

    /** Opens links, audio files and plugins. */
    private void take(List<String> in) {
        List<Path> paths = new ArrayList<>(), plugins = new ArrayList<>();
        for (String s : in) {
            try { Path p = Paths.get(s); if (Files.exists(p)) { (plugin(p) ? plugins : paths).add(p); continue; } } catch (InvalidPathException ignored) { /* a link */ }
            link.setText(s); addLink();
        }
        if (!paths.isEmpty()) add(paths);
        if (!plugins.isEmpty()) SwingUtilities.invokeLater(() -> addPlugins(plugins));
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

    void bounds() {
        frame.setMinimumSize(new Dimension(MIN_W, MIN_H));
        Rectangle work = workArea();
        int maxW = Math.min(MAX_W, work.width);
        frame.setMaximizedBounds(new Rectangle(work.x + (work.width - maxW) / 2, work.y, maxW, work.height));
        int w = clamp(prefs.getInt("winW", 1440), MIN_W, maxW), h = clamp(prefs.getInt("winH", 900), MIN_H, work.height);
        int x = prefs.getInt("winX", Integer.MIN_VALUE), y = prefs.getInt("winY", 0);
        frame.setSize(w, h);
        if (x == Integer.MIN_VALUE) frame.setLocationRelativeTo(null);
        else frame.setLocation(clamp(x, work.x, work.x + work.width - w), clamp(y, work.y, work.y + work.height - h));
        if (prefs.getBoolean("winMax", false)) frame.setExtendedState(JFrame.MAXIMIZED_BOTH);
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { close(); }
            @Override public void windowActivated(WindowEvent e) { if (lesson == null && Plugins.refresh()) pluginsChanged(); } // another window may have added one
        });
    }

    void close() {
        if (lesson != null) { lesson.stop(); return; }
        if (busy && JOptionPane.showConfirmDialog(frame, "Work is still running. Stop it and close?", "Close", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        boolean max = (frame.getExtendedState() & JFrame.MAXIMIZED_BOTH) != 0;
        prefs.putBoolean("winMax", max);
        if (!max) {
            Rectangle b = frame.getBounds();
            prefs.putInt("winX", b.x); prefs.putInt("winY", b.y); prefs.putInt("winW", b.width); prefs.putInt("winH", b.height);
        }
        if (!keepOrClear()) return;
        saveOptions();
        frame.setVisible(false);
        cancel = true;
        // Give running work a moment to stop its helper programs and clear its temporary files.
        new Thread(() -> {
            for (int i = 0; busy && i < 100; i++) try { Thread.sleep(100); } catch (InterruptedException e) { break; }
            if (listenDir != null) Exporter.deleteTree(listenDir);
            System.exit(0);
        }).start();
    }

    /** For the window of a lesson, when it is over. */
    void drop() { for (ExecutorService x : List.of(namer, pool, writer)) x.shutdownNow(); frame.dispose(); }

    // =========================================================================== keeping the work

    private boolean hasWork() { return !files.items.isEmpty() || Collections.list(sources.elements()).stream().anyMatch(s -> s.items != null && !s.items.isEmpty()); }

    /** Asks what to do with the work, unless that is settled. False if the user would rather stay. */
    private boolean keepOrClear() {
        if (session == null) return System.getProperty("mixcarver.settings") != null || !hasWork()
                || JOptionPane.showConfirmDialog(frame, "The work in this window can't be kept, because another Mixcarver window is open or the folder for it can't be written.\nClose anyway?", "Close Mixcarver", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
        OnClose what = (OnClose) closeBox.getSelectedItem();
        String heard = Heard.size();
        if (what == OnClose.ASK && !hasWork() && heard == null) what = OnClose.CLEAR;
        if (what == OnClose.ASK) {
            JCheckBox always = check("Do this every time (you can change it at the bottom of the window)", false);
            Object[] body = {"<html><body style='width:330px'><b>Keep your work for next time?</b><br><br><b>Keep</b>: your files, songs, ticks, edits, cuts and stem choices will be here when you open Mixcarver again." + (heard == null ? "" : " So will " + heard + " downloaded for Listen and cut, so nothing is downloaded twice.") + "<br><br>"
                    + "<b>Clear</b>: the files leave the list and your changes are forgotten. "
                    + (heard == null ? "" : heard + " downloaded for Listen and cut will be deleted too, so opening that again means a new download.<br><br>")
                    + "Either way, your links stay in the list, and your own files and everything you have saved stay on your " + Os.PC + ".</body></html>", Box.createVerticalStrut(4), always}, buttons = {"Keep", "Clear", "Cancel"};
            int r = JOptionPane.showOptionDialog(frame, body, "Close Mixcarver", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, buttons, buttons[0]);
            if (r != 0 && r != 1) return false;
            what = r == 0 ? OnClose.KEEP : OnClose.CLEAR;
            if (always.isSelected()) closeBox.setSelectedItem(what);
        }
        stopEdit();
        autosave.stop();
        Map<String, byte[]> pics = new HashMap<>();
        String now = what == OnClose.KEEP ? work(true, pics) : null;
        try { writer.submit(() -> { if (now != null) session.write(now, pics); else session.clear(); return null; }).get(20, TimeUnit.SECONDS); }
        catch (Exception e) {
            String m = e.getCause() != null ? e.getCause().getMessage() : "it took too long";
            if (JOptionPane.showConfirmDialog(frame, (now != null ? "Your work couldn't be saved: " : "Your work couldn't be cleared: ") + m + "\nClose anyway?", "Close Mixcarver", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) { autosave.start(); return false; }
        }
        return true;
    }

    /** Everything worth keeping, as text. */
    private String work(boolean closed, Map<String, byte[]> pics) {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> all = new ArrayList<>();
        int at = -1;
        for (int i = 0; i < sources.size(); i++) {
            Source s = sources.get(i);
            if (s.items == null || s.items.isEmpty()) continue;
            if (s == current) at = all.size();
            all.add(Session.source(s, cutter == null ? null : cutter.item, cutter == null ? null : cutter.draft(), pics));
        }
        m.put("version", 1); m.put("closed", closed);
        m.put("current", at); m.put("selected", chosen.stream().map(itemModel.all::indexOf).filter(i -> i >= 0).toList());
        m.put("shift", ((Number) shift.getValue()).doubleValue());
        // The options are kept in the settings. Here they only make a change of them count as one.
        m.put("options", outDir.getText() + "|" + formatBox.getSelectedItem() + "|" + squareBox.isSelected() + "|" + mode() + "|" + patternBox.getSelectedItem() + "|" + splitBox.isSelected() + "|" + fullBox.isSelected() + "|" + skipBox.isSelected() + "|" + stems.recipe());
        m.put("sources", all);
        return Json.write(m);
    }

    /** Hands the work over for saving if anything changed. */
    void autosave() {
        long began = System.nanoTime();
        Map<String, byte[]> pics = new HashMap<>();
        String now = work(false, pics);
        autosave.setDelay((int) Math.max(3000, (System.nanoTime() - began) / 10_000)); // never more than a hundredth of the time, however long the lists are
        if (now.equals(written)) return;
        written = now;
        saveOptions();
        writer.submit(() -> {
            String say, tip = "Your work is saved every few seconds, so it is still here after a crash";
            try { session.write(now, pics); say = "Autosaved " + java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")); }
            catch (IOException e) { say = "Couldn't autosave"; tip = String.valueOf(e.getMessage()); written = ""; }
            String s = say, t = tip;
            SwingUtilities.invokeLater(() -> { savedLabel.setText(s); savedLabel.setToolTipText(t); });
        });
    }

    /** Brings back the work from last time. */
    private void restore() {
        if (session == null) return;
        Heard.dir = session.songs();
        autosave = new javax.swing.Timer(3000, e -> autosave());
        Map<String, Object> m = null;
        try { m = session.read(); } catch (IOException e) { log("Your work from last time couldn't be read: " + e.getMessage()); }
        if (m != null) {
            List<Source> back = Session.maps(m.get("sources")).stream().map(session::source).toList();
            int at = 0;
            for (Source s : back) {
                if (s.local) { files.items.addAll(s.items); if (!files.items.isEmpty()) sources.add(0, files); continue; }
                int i = 0;
                while (i < sources.size() && !(sources.get(i).url.equals(s.url) && Objects.equals(sources.get(i).wantedId, s.wantedId))) i++;
                if (i < sources.size()) { sources.set(i, s); at = i + 1; } else sources.add(Math.min(Math.max(at, sources.contains(files) ? 1 : 0), sources.size()), s);
            }
            if (m.get("shift") instanceof Double d) shift.setValue(Math.max(-120.0, Math.min(120.0, d)));
            int c = m.get("current") instanceof Double d ? d.intValue() : -1;
            if (c >= 0 && c < back.size()) {
                Source s = back.get(c).local ? files : back.get(c);
                if (sources.contains(s)) {
                    sourceList.setSelectedValue(s, true);
                    if (m.get("selected") instanceof List<?> l && !l.isEmpty()) {
                        items.clearSelection();
                        for (Object o : l) if (o instanceof Double d && d < s.items.size()) items.addRowSelectionInterval(d.intValue(), d.intValue());
                    }
                }
            }
            read(new ArrayList<>(files.items));
            if (back.stream().anyMatch(s -> !s.items.isEmpty())) {
                String say = Json.bool(m, "closed") ? "Your work from last time is back." : "Mixcarver didn't close normally last time. Your work was recovered.";
                progressLabel.setText(say); log(say);
            }
        }
        autosave.start();
    }

    Rectangle workArea() {
        GraphicsConfiguration gc = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration();
        Rectangle r = gc.getBounds();
        Insets s = Toolkit.getDefaultToolkit().getScreenInsets(gc);
        return new Rectangle(r.x + s.left, r.y + s.top, r.width - s.left - s.right, r.height - s.top - s.bottom);
    }

    static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(Math.max(lo, hi), v)); }

    // =========================================================================== panels

    JComponent header() {
        JPanel h = new JPanel(new BorderLayout(16, 0));
        h.setBackground(CARD);
        h.setBorder(new EmptyBorder(12, 20, 12, 20));
        h.add(new JLabel(new ImageIcon(new Sharp(56, Ui::icon))), BorderLayout.WEST);
        JLabel t = new JLabel("Mixcarver");
        t.setFont(font(Font.BOLD, 24)); t.setForeground(NAVY);
        JLabel s = muted("Save playlists and songs, cut long mixes into tagged tracks, and split songs into stems");
        s.setFont(font(Font.PLAIN, 13));
        JPanel text = new JPanel(new GridLayout(2, 1));
        text.setOpaque(false);
        text.add(t); text.add(s);
        h.add(text, BorderLayout.CENTER);
        engineBtn = quiet("Update engine", Glyph.REFRESH, e -> installEngine(Tools.NAMES));
        JPanel right = new JPanel(new GridBagLayout());
        right.setOpaque(false);
        JButton phone = phoneBtn = quiet("Phone…", Glyph.PHONE, e -> new PhoneBox(frame, phones, v -> prefs.putBoolean("phones", v)).setVisible(true));
        phone.setToolTipText("Let Mixcarver on your phone use this computer to split songs into stems");
        JButton learn = lesson != null ? quiet("End tutorial", Glyph.CROSS, e -> lesson.stop()) : quiet("Tutorial", Glyph.QUESTION, e -> tour.choose());
        learn.setToolTipText(lesson != null ? "Goes back to your own list. You can also press Esc" : "Shows you where to press while you cut a mix, split a beat, make drum loops and use the queue");
        pluginBtn = quiet("Plugins…", Glyph.PLUG, e -> new PluginBox(this).setVisible(true));
        pluginBtn.setToolTipText("Add sites such as radio stations, one small file each");
        right.add(lesson != null ? row(learn, Theme.button(), phone, engineBtn) : row(learn, Theme.button(), phone, pluginBtn, engineBtn));
        h.add(right, BorderLayout.EAST);
        JPanel all = new JPanel(new BorderLayout());
        all.add(h, BorderLayout.CENTER); all.add(new Stripes(), BorderLayout.SOUTH);
        return all;
    }

    JComponent sourcePanel() {
        link = field("Paste a link, or search", "Link or search");
        link.setToolTipText("<html>Paste a link, or type words to search, then press Enter.<br>Links work from YouTube, SoundCloud, Bandcamp, Mixcloud, the Internet Archive, Audius and HearThis.at.<br>Links from other sites may work too.</html>");
        link.addActionListener(e -> addLink());
        JPanel paste = new JPanel(new BorderLayout(6, 0)), top = new JPanel(new BorderLayout(0, 8));
        paste.setOpaque(false); top.setOpaque(false);
        paste.add(link, BorderLayout.CENTER);
        paste.add(linkBtn = small("Add", Glyph.PLUS, e -> addLink()), BorderLayout.EAST);
        top.add(paste, BorderLayout.NORTH);
        findBox = combo(Find.values(), "find", 90);
        findBox.setToolTipText("What to look for when you type words instead of a link");
        findBox.addActionListener(e -> { prefs.put("find", ((Find) findBox.getSelectedItem()).name()); nameSites(); });
        sitesBtn = small("", Glyph.GLOBE, e -> chooseSites());
        nameSites();
        sitesBtn.setToolTipText("Choose the sites to search");
        sitesBtn.addComponentListener(new ComponentAdapter() { @Override public void componentResized(ComponentEvent e) { nameSites(); } });
        JPanel what = new JPanel(new BorderLayout(6, 0)); // the button takes the room that is left, so a long site name is never cut off
        what.setOpaque(false);
        what.add(findBox, BorderLayout.WEST); what.add(sitesBtn, BorderLayout.CENTER);
        top.add(what, BorderLayout.CENTER);
        top.add(row(filesBtn = quiet("Add files…", Glyph.FILE_PLUS, e -> addFiles()), quiet("Add folder…", Glyph.FOLDER_PLUS, e -> addFolder()), Box.createHorizontalGlue()), BorderLayout.SOUTH);
        JPanel air = new JPanel(new BorderLayout(0, 8));
        air.setOpaque(false);
        air.add(top, BorderLayout.CENTER);
        air.add(stationsBtn = small("Stations…", Glyph.RADIO, e -> stations()), BorderLayout.SOUTH);
        stationsBtn.setToolTipText("The shows of the radio stations you have plugins for");
        stationsBtn.setVisible(false);

        sourceList = new JList<>(sources);
        sourceList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        sourceList.setFixedCellWidth(100);
        sourceList.setCellRenderer(new SourceRenderer());
        sourceList.addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) showSource(sourceList.getSelectedValue()); });
        JPopupMenu m = new Theme.Menu();
        JMenuItem reload = menu("Reload", () -> { Source s = sourceList.getSelectedValue(); if (s != null && !s.local && !s.loading) { s.items = null; showSource(s); } });
        m.add(reload);
        m.add(menu("Remove from list", () -> {
            int i = sourceList.getSelectedIndex();
            if (i < 0) return;
            if (sources.get(i).local) { remove(files.items); return; }
            sources.remove(i); saveRecent();
            if (sources.isEmpty()) showSource(null);
        }));
        sourceList.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { pop(e); }
            @Override public void mouseReleased(MouseEvent e) { pop(e); }
            void pop(MouseEvent e) {
                int i = sourceList.locationToIndex(e.getPoint());
                if (e.isPopupTrigger() && i >= 0) { sourceList.setSelectedIndex(i); reload.setEnabled(!sources.get(i).local); m.show(sourceList, e.getX(), e.getY()); }
            }
        });
        sourceStatus = muted("Paste a link or type a search, or drop files here.");
        return card("1", "Links and files", air, scroll(sourceList), sourceStatus);
    }

    // =========================================================================== plugins

    private static boolean plugin(Path p) { return p.getFileName() != null && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(Plugin.ENDING); }

    void addPlugins(List<Path> l) {
        if (lesson != null) return;
        Window on = frame; // or what is open in front of it, such as Listen and cut
        for (Window w : Window.getWindows()) if (w instanceof Dialog d && d.isShowing() && d.isModal()) on = d;
        on.toFront();
        String said = PluginBox.add(on, l);
        pluginsChanged();
        if (on instanceof PluginBox b) b.fill();
        if (!said.isEmpty()) { log(said); sourceStatus.setText(said + (Plugins.stations().isEmpty() ? "" : " Press Stations to see its shows.")); }
    }

    /** Something about them is different, so what depends on them is shown anew. */
    void pluginsChanged() {
        if (lesson != null) return;
        stationsBtn.setVisible(!Plugins.stations().isEmpty());
        if (stationsBox != null) stationsBox.changed();
        sourceList.repaint();
        updateButtons();
        if (current != null && !current.local && !current.loading && current.error != null && current.site().station()) showSource(current); // it may work now
    }

    void stations() {
        if (!Tools.missing().isEmpty()) { if (!busy) installEngine(Tools.NAMES); return; }
        if (stationsBox == null) stationsBox = new StationsBox(this);
        stationsBox.setVisible(true);
        stationsBox.filter.requestFocusInWindow();
    }

    void openShow(Plugins.Show w) {
        Source s = YouTube.source(w.link());
        if (s != null) { s.title = w.name(); add(s); }
    }

    /** Stations have threads of their own, so one that hangs doesn't stop everything else. */
    private ExecutorService pool(boolean station) { return station ? Plugins.POOL : pool; }

    JComponent itemPanel() {
        items = new Grid(itemModel, Set.of(0, 1, 4), (r, c, e) -> {
            Item it = itemModel.rows.get(r);
            if (c == 4) { taste(it); return; }
            if (c == 0) { boolean on = !it.checked; for (int i : items.about(r)) itemModel.check(itemModel.rows.get(i), on); stemsChanged(); }
            else if (it.file == null || it.detailed) picture(new Song(it, null), items, c, r, e);
        });
        width(items, 0, 34, 34); width(items, 1, 48, 48); width(items, 3, 72, 84); width(items, 4, 32, 32);
        items.getColumnModel().getColumn(4).setCellRenderer(Grid.play());
        items.getColumnModel().getColumn(1).setCellRenderer(Grid.picture());
        items.getColumnModel().getColumn(2).setCellRenderer(Grid.two());
        items.getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) choose(); });
        items.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("DELETE"), "remove");
        items.getActionMap().put("remove", new AbstractAction() { public void actionPerformed(ActionEvent e) { if (current == files) remove(chosen); } });
        itemModel.addTableModelListener(e -> {
            updateButtons();
            if (allSongsBtn != null) allSongsBtn.setVisible(itemModel.rows.size() > 1);
            if (itemStatus != null && itemStatus.getText().equals(ONE_TICKED) && itemModel.all.stream().filter(i -> i.checked).count() != 1) itemStatus.setText(itemModel.all.size() + " songs");
        });
        JButton all = small("All", null, e -> { itemModel.tick(i -> !i.locked && (!i.preview || i.checked)); sifted(); }), none = small("None", null, e -> { itemModel.tick(i -> false); sifted(); }),
                picked = small("Selected", null, e -> { itemModel.tickToo(List.copyOf(chosen)); sifted(); });
        all.setToolTipText("Tick every song that is shown"); none.setToolTipText("Untick every song that is shown"); picked.setToolTipText("Tick the songs you have selected. Songs that are already ticked stay ticked");
        all.getAccessibleContext().setAccessibleName("Tick all"); none.getAccessibleContext().setAccessibleName("Untick all"); picked.getAccessibleContext().setAccessibleName("Tick selected");
        removeBtn = quiet("Remove", Glyph.BIN, e -> remove(chosen));
        removeBtn.setToolTipText("Take the selected files off the list. The files themselves stay where they are");
        removeBtn.setVisible(false);
        siftBox = field("Find in this list: title, artist or track", "Find in this list");
        siftBox.setToolTipText("Shows only the songs of this list that have all these words in them. Tracks inside a mix count too. Ctrl+F gets you here, Esc shows all songs again".replace("Ctrl", Os.MAC ? "Cmd" : "Ctrl"));
        siftBox.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            void ch() { sift(); }
            public void insertUpdate(javax.swing.event.DocumentEvent e) { ch(); } public void removeUpdate(javax.swing.event.DocumentEvent e) { ch(); } public void changedUpdate(javax.swing.event.DocumentEvent e) { ch(); }
        });
        siftBox.registerKeyboardAction(e -> siftBox.setText(""), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_FOCUSED);
        siftBox.registerKeyboardAction(e -> { if (siftBox.isShowing()) { siftBox.requestFocusInWindow(); siftBox.selectAll(); } }, KeyStroke.getKeyStroke(KeyEvent.VK_F, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()), JComponent.WHEN_IN_FOCUSED_WINDOW);
        JPanel tools = new JPanel(new BorderLayout(0, 8));
        tools.setOpaque(false);
        JPanel ticks = row(muted("Tick"), all, none, picked, removeBtn, Box.createHorizontalGlue());
        tools.add(ticks, BorderLayout.NORTH);
        removeBtn.getAccessibleContext().setAccessibleName("Remove");
        nameRemove = () -> { // in a narrow window the bin says enough
            removeBtn.setText("Remove");
            if (tools.getWidth() > 0 && ticks.getPreferredSize().width > tools.getWidth()) removeBtn.setText(null);
        };
        tools.addComponentListener(new ComponentAdapter() { @Override public void componentResized(ComponentEvent e) { nameRemove.run(); } });
        tools.add(siftBox, BorderLayout.SOUTH);
        itemStatus = Ui.status(" ");
        allSongsBtn = quiet("Select all", Glyph.ROWS, e -> items.selectAll());
        allSongsBtn.setToolTipText("Select every song, to cut or split them. Tick decides what is saved");
        allSongsBtn.setVisible(false);
        helpText = new JLabel();
        helpText.setFont(font(Font.PLAIN, 13)); helpText.setForeground(NAVY); helpText.setVerticalAlignment(SwingConstants.TOP);
        JPanel help = new JPanel(new BorderLayout(0, 12)), top = new JPanel(new BorderLayout(0, 14));
        help.setBackground(CARD); top.setOpaque(false);
        help.setBorder(new CompoundBorder(new LineBorder(LINE), new EmptyBorder(16, 16, 16, 16)));
        top.add(helpText, BorderLayout.CENTER);
        retryBtn = small("Try again", Glyph.REFRESH, e -> showSource(current)); browserBtn = small("Open in browser", Glyph.OPEN, e -> openLink(current)); findBtn = small("Find full song", Glyph.SEARCH, e -> { if (current != null && current.error != null && current.error.song != null) elsewhere(current.error.song); }); setupBtn = small("Download engine", Glyph.DOWN, e -> installEngine(Tools.NAMES));
        JPanel ways = new JPanel(new BorderLayout(0, 6)); ways.setOpaque(false);
        ways.add(row(findBtn, Box.createHorizontalGlue()), BorderLayout.NORTH); ways.add(row(retryBtn, browserBtn, setupBtn, Box.createHorizontalGlue()), BorderLayout.SOUTH);
        findBtn.setToolTipText("Searches other sites for the same artist and title. Check that it is the version you want");
        top.add(ways, BorderLayout.SOUTH);
        help.add(top, BorderLayout.NORTH);
        itemCards = new JPanel(new CardLayout());
        itemCards.setOpaque(false);
        foundList = new JList<>();
        foundList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        foundList.setFixedCellWidth(100);
        foundList.setCellRenderer(new FoundRenderer());
        foundList.addMouseListener(new MouseAdapter() { @Override public void mouseClicked(MouseEvent e) { if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) openFound(); } });
        foundList.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "open");
        foundList.getActionMap().put("open", new AbstractAction() { public void actionPerformed(ActionEvent e) { openFound(); } });
        openBtn = small("Open playlist", Glyph.LIST, e -> openFound());
        openBtn.setVisible(false);
        nextBtn = small("Show more", Glyph.MORE, e -> showMore());
        nextBtn.setToolTipText("Get the next results from every site that has more");
        nextBtn.setVisible(false);
        itemCards.add(scroll(items), "songs"); itemCards.add(help, "help"); itemCards.add(scroll(foundList), "found");
        whyBtn = quiet("Why?", Glyph.QUESTION, e -> JOptionPane.showMessageDialog(frame, explain(current.note), "Why only one song?", JOptionPane.INFORMATION_MESSAGE));
        whyBtn.setVisible(false);
        JPanel foot = new JPanel(new BorderLayout(8, 0));
        foot.setOpaque(false);
        foot.add(itemStatus, BorderLayout.CENTER); foot.add(row(whyBtn, nextBtn, allSongsBtn, openBtn), BorderLayout.EAST);
        return card("2", "Songs", "Tick to save, click to cut or split", tools, itemCards, foot);
    }

    /** Left click shows the picture large, right click offers the choices. */
    void picture(Song s, Grid g, int c, int row, MouseEvent e) {
        if (Os.right(e) || c < 0) {
            JPopupMenu m = pictures.menu(s, frame, s.item().file != null ? null : () -> web(s.item().link()), Search.partial(s.item()) ? () -> elsewhere(s.item()) : null);
            if (g == songs) { m.addSeparator(); m.add(menu("Set artist…", this::setArtist)); }
            m.show(g, e.getX(), e.getY());
            return;
        }
        int[] at = {row};
        pictures.open(s, frame, d -> {
            int n = at[0] + d;
            if (n < 0 || n >= g.getRowCount()) return null;
            at[0] = n;
            g.scrollRectToVisible(g.getCellRect(n, 0, true));
            Song x = g == songs ? songModel.rows.get(n) : new Song(itemModel.rows.get(n), null);
            return x.item().file != null && !x.item().detailed ? null : x;
        });
    }

    JComponent songPanel() {
        detailHead = new JLabel(" ");
        detailHead.setFont(font(Font.BOLD, 14)); detailHead.setForeground(NAVY);
        detailHead.setMinimumSize(new Dimension(10, 20));
        fArtist = field(); fTitle = field(); fAlbum = field();
        fAlbum.setToolTipText("For a mix from a file, this names its folder and becomes the album of every track");
        onEdit(fArtist, s -> item.artist = s);
        onEdit(fTitle, s -> item.title = s);
        onEdit(fAlbum, s -> item.album = s);
        JPanel f = new JPanel(new GridBagLayout());
        f.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.HORIZONTAL; c.insets = new Insets(2, 0, 2, 6);
        listenBtn = new Ui.MainButton("Listen and cut", 13, 7, 16);
        listenBtn.setIcon(Ui.PLAY); listenBtn.setIconTextGap(9);
        listenBtn.addActionListener(e -> listen());
        listenBtn.setToolTipText("Listen to the whole song, and mark where to cut it if you like");
        tracksBtn = new Ui.Tag(e -> showTracklist(item));
        tracksBtn.setToolTipText("Click to see the songs in this mix");
        tracksBtn.setVisible(false);
        JPanel head = new JPanel(new BorderLayout(8, 0));
        head.setOpaque(false);
        detailNote = muted(" ");
        detailNote.setBorder(new EmptyBorder(0, 0, 0, 6));
        detailBar = new JProgressBar();
        detailBar.setIndeterminate(true); detailBar.setPreferredSize(new Dimension(70, 8)); detailBar.setMaximumSize(new Dimension(70, 8)); detailBar.setVisible(false);
        head.add(detailHead, BorderLayout.CENTER); head.add(row(detailBar, detailNote, Box.createHorizontalStrut(4), tracksBtn, Box.createHorizontalStrut(6), listenBtn), BorderLayout.EAST);
        c.gridwidth = 6; c.weightx = 1; f.add(head, c);
        c.gridy = 1; c.gridwidth = 1;
        for (Object[] x : new Object[][]{{"Artist", fArtist, 1.0}, {"Title", fTitle, 1.6}, {"Album", fAlbum, 1.0}}) {
            c.weightx = 0; f.add(muted((String) x[0]), c);
            c.weightx = (Double) x[2]; f.add((Component) x[1], c);
        }

        cutBox = Ui.check("Cut into tracks", false);
        cutNote = new Ui.DoubtNote();
        cutBox.addActionListener(e -> { if (item != null) { item.cutChoice = cutBox.isSelected(); item.moveStems(cutting(item)); itemModel.refresh(); choose(); } });
        useBox = new JComboBox<>();
        useBox.setFont(font(Font.PLAIN, 12));
        useBox.setMaximumSize(new Dimension(130, 26)); useBox.setMinimumSize(new Dimension(60, 26));
        useBox.setToolTipText("Where the timestamps came from");
        useBox.addActionListener(e -> { if (!filling && item != null && useBox.getSelectedItem() != null) { item.use = (String) useBox.getSelectedItem(); item.edited = true; choose(); itemModel.refresh(); } });
        pasteBtn = small("Paste timestamps…", Glyph.CLIPBOARD, e -> pasteTimes());
        JPopupMenu more = new Theme.Menu();
        more.add(menu("Load a .cue or text file…", this::loadTimes));
        more.add(swapItem = menu("Swap artist and title", this::swap));
        swapItem.setToolTipText("For tracklists written as \"Title - Artist\"");
        moreBtn = quiet("More ▾", null, e -> more.show(moreBtn, 0, moreBtn.getHeight()));
        addBtn = quiet("+", null, e -> addMark());
        addBtn.setToolTipText("Add a track after the selected one");
        delBtn = quiet("−", null, e -> removeMarks());
        delBtn.setToolTipText("Remove the selected tracks (their audio joins the one before)");
        JPanel tools = row(cutBox, muted("using"), useBox, Box.createHorizontalGlue(), pasteBtn, moreBtn, addBtn, delBtn);
        JPanel under = new JPanel(new BorderLayout(0, 6));
        under.setOpaque(false);
        under.add(tools, BorderLayout.NORTH); under.add(cutNote, BorderLayout.CENTER);
        fullNote = Ui.status(" "); fullBtn = small("Find full song", Glyph.SEARCH, e -> { if (item != null) elsewhere(item); });
        fullBtn.setToolTipText("Searches other sites for the same artist and title");
        fullRow = new JPanel(new BorderLayout(8, 0)); fullRow.setOpaque(false); fullRow.add(fullNote, BorderLayout.CENTER); fullRow.add(fullBtn, BorderLayout.EAST); fullRow.setVisible(false);
        under.add(fullRow, BorderLayout.SOUTH);
        JPanel top = new JPanel(new BorderLayout(0, 8));
        top.setOpaque(false);
        top.add(f, BorderLayout.CENTER); top.add(under, BorderLayout.SOUTH);

        songs = new Grid(songModel, Set.of(0, 1, 7), (r, k, e) -> {
            Song s = songModel.rows.get(r);
            if (k == 0) {
                boolean on = !songModel.ticked(s);
                for (int i : songs.about(r)) songModel.tick(songModel.rows.get(i), on);
                stemsChanged();
            } else if (k == 7) {
                if (songs.about(r).length == 1) songs.setRowSelectionInterval(r, r); // so the options below are about this one
                boolean on = !pick(s).on;
                stems.set(Arrays.stream(songs.about(r)).mapToObj(i -> pick(songModel.rows.get(i))).toList(), on);
                stemsChanged();
            } else picture(s, songs, k, r, e);
        });
        width(songs, 0, 34, 34); width(songs, 1, 48, 48); width(songs, 2, 32, 44); width(songs, 3, 76, 98); width(songs, 4, 68, 82);
        songs.getColumnModel().getColumn(1).setCellRenderer(Grid.picture());
        songs.getColumnModel().getColumn(3).setCellRenderer(Grid.start());
        songs.getColumnModel().getColumn(5).setPreferredWidth(140);
        songs.getColumnModel().getColumn(6).setPreferredWidth(190);
        songs.getColumnModel().getColumn(7).setCellRenderer(Grid.chip());
        songs.getColumnModel().getColumn(7).setMinWidth(132); songs.getColumnModel().getColumn(7).setPreferredWidth(172);
        songs.getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) showStems(); });
        songHint = muted(" ");
        songHint.setMinimumSize(new Dimension(10, 16));
        allBtn = quiet("Select all", Glyph.ROWS, e -> { stopEdit(); songs.selectAll(); });
        artistBtn = quiet("Set artist…", Glyph.PERSON, e -> setArtist());
        artistBtn.setToolTipText("Give all of these tracks, or the selected ones, the same artist");
        artBtn = quiet("Find art for all songs…", Glyph.PICTURE, e -> findArt());
        artBtn.setToolTipText("Search Deezer for every song on this list");
        JPanel hint = new JPanel(new BorderLayout(8, 0));
        hint.setOpaque(false);
        hint.add(songHint, BorderLayout.CENTER); hint.add(row(artistBtn, artBtn, allBtn), BorderLayout.EAST);
        JPanel foot = new JPanel(new BorderLayout(0, 8));
        foot.setOpaque(false);
        foot.add(hint, BorderLayout.NORTH); foot.add(stems, BorderLayout.CENTER);
        return card("3", "Tracks and stems", "Optional: cut or split the songs you click in the list", top, scroll(songs), foot);
    }

    JComponent bottomPanel() {
        JPanel p = new JPanel(new BorderLayout(0, 10));
        p.setBackground(CARD);
        p.setBorder(new CompoundBorder(new MatteBorder(1, 0, 0, 0, LINE), new EmptyBorder(12, 16, 12, 16)));
        outDir = field();
        JPanel r1 = new JPanel(new BorderLayout(8, 0));
        r1.setOpaque(false);
        r1.add(label("Save to"), BorderLayout.WEST);
        r1.add(outDir, BorderLayout.CENTER);
        packBox = check("Sample pack", false); packName = field("Name of the pack", "Pack name");
        packName.setText(prefs.get("pack", "")); packName.setPreferredSize(new Dimension(150, 28)); packName.setMaximumSize(new Dimension(150, 32)); packName.setMinimumSize(new Dimension(90, 28)); packName.setEnabled(false);
        packBox.setToolTipText("<html>For loops and samples from many songs. While this is ticked, everything you save goes straight into one folder with the name of the pack,<br>with short names and a <b>Sources.txt</b> that lists where each sound came from. Nothing in the pack is replaced by another sound.<br>Choose <b>WAV</b> under Format for samplers. It is off again the next time you open the app.</html>");
        sortBox = check("Sort into folders", prefs.getBoolean("sort", false)); sortBox.setEnabled(false);
        sortBox.setToolTipText("<html>Makes folders inside the pack, by which stem a sound comes from: <b>Drums</b>, <b>Bass</b>, <b>Vocals</b> and so on. Sounds that aren't from a stem go into <b>Mixed</b>.<br>In each one, tracks whose bars you set in Listen and cut go into <b>Loops</b>, and the other cuts into <b>One-shots</b>.<br>One <b>Sources.txt</b> at the top lists them all. Sounds that are already in the pack stay where they are.</html>");
        sortBox.addActionListener(e -> prefs.putBoolean("sort", sortBox.isSelected()));
        packBox.addActionListener(e -> { packName.setEnabled(packBox.isSelected()); sortBox.setEnabled(packBox.isSelected()); if (packBox.isSelected()) packName.requestFocusInWindow(); updateButtons(); });
        r1.add(row(quiet("Browse…", Glyph.FOLDER, e -> chooseFolder()), quiet("Open folder", Glyph.OPEN, e -> { try { openFolder(Paths.get(outDir.getText().trim())); } catch (InvalidPathException x) { log("That isn't a valid folder."); } }), Box.createHorizontalStrut(6), packBox, packName, sortBox, info(Tips.PACK)), BorderLayout.EAST);

        formatBox = new JComboBox<>();
        formatBox.setFont(font(Font.PLAIN, 12));
        formatBox.setMaximumSize(new Dimension(230, 28));
        ListCellRenderer<? super Exporter.Format> plain = formatBox.getRenderer();
        formatBox.setRenderer((l, v, i, sel, foc) -> { Component x = plain.getListCellRendererComponent(l, v, i, sel, foc); if (v != null && x instanceof JLabel t) t.setText(v.label(linkOptions)); return x; });
        squareBox = check("Square", true);
        squareBox.setToolTipText("Cut the sides off pictures that aren't square");
        squareBox.addActionListener(e -> { pictures.forget(); repaintTables(); });
        artBox = combo(Cover.Mode.values(), "art", 190);
        artBox.setToolTipText("<html>Original cover is the picture from the song's page, or the one inside the file.<br>The Deezer options look up a picture for every song and track. That sends artist names and titles to deezer.com.<br>Files that have a cover keep it.</html>");
        artBox.addActionListener(e -> { itemModel.refresh(); repaintTables(); });
        patternBox = new JComboBox<>(new String[]{"{nn} - {artist} - {title}", "{artist} - {title}", "{nn} {title}", "{nn} - {artist} - {title} [{album}]"});
        patternBox.setEditable(true);
        patternBox.setFont(font(Font.PLAIN, 12));
        patternBox.setSelectedItem(prefs.get("pattern", "{nn} - {artist} - {title}"));
        patternBox.setPreferredSize(new Dimension(230, 26)); patternBox.setMaximumSize(new Dimension(260, 28));
        patternBox.setToolTipText("File name. Tokens: {nn} {artist} {title} {album}, and {bpm} {bars} for tracks whose bars you set in Listen and cut");
        shift = new JSpinner(new SpinnerNumberModel(0.0, -120.0, 120.0, 0.5));
        shift.setToolTipText("Move every cut by this many seconds");
        shift.setMaximumSize(new Dimension(70, 28));
        shift.addChangeListener(e -> updateButtons());
        JPanel r2 = row(muted("Format"), formatBox, Box.createHorizontalStrut(10), muted("Cover"), artBox, squareBox, Box.createHorizontalStrut(10), muted("Named"), patternBox,
                Box.createHorizontalStrut(10), muted("Shift cuts (s)"), shift, Box.createHorizontalGlue());
        splitBox = check("Cut mixes at their timestamps", prefs.getBoolean("split", true));
        fullBox = check("Also keep the uncut mix", prefs.getBoolean("full", false));
        skipBox = check("Skip files already saved", prefs.getBoolean("skip", true));
        creditBox = check("List sources", Credit.list = prefs.getBoolean("sources", false));
        creditBox.setToolTipText("<html>Writes a <b>Sources.txt</b> next to the saved files and stems: what each one is from, which part, its link, and its licence if the page names one.<br>Handy for sample packs, so you know whom to credit. The same goes into the tags of each file, with or without this.</html>");
        creditBox.addActionListener(e -> { Credit.list = creditBox.isSelected(); prefs.putBoolean("sources", Credit.list); });
        listBox = check("Add to list when saved", prefs.getBoolean("listSaved", false));
        listBox.setToolTipText("<html>Adds what you save to <b>Files on this " + Os.PC + "</b>, so that you can go on with it: cut it again, split it, or put it in a pack.<br>It isn't ticked there, since it is saved already. Without this, the app asks each time.</html>");
        listBox.addActionListener(e -> prefs.putBoolean("listSaved", listBox.isSelected()));
        closeBox = combo(OnClose.values(), "onClose", 130);
        closeBox.addActionListener(e -> prefs.put("onClose", ((OnClose) closeBox.getSelectedItem()).name()));
        closeBox.setToolTipText("<html>Keep: files, ticks, edits, cuts, stem choices and songs downloaded for Listen and cut are here next time.<br>Clear: start with no files or changes, and delete the songs downloaded for Listen and cut. Your links stay in the list either way.</html>");
        savedLabel = muted("");
        if (session == null) { closeBox.setEnabled(false); savedLabel.setText("Not autosaved"); savedLabel.setToolTipText("Another Mixcarver window is open and keeps its work, or the folder for it can't be written"); }
        splitBox.addActionListener(e -> { fullBox.setEnabled(splitBox.isSelected()); itemModel.refresh(); choose(); });
        fullBox.setEnabled(splitBox.isSelected());
        fullBox.addActionListener(e -> updateButtons());
        JPanel r3 = row(splitBox, Box.createHorizontalStrut(14), fullBox, Box.createHorizontalStrut(14), skipBox, Box.createHorizontalStrut(14), creditBox, Box.createHorizontalStrut(14), listBox, Box.createHorizontalGlue(), savedLabel, Box.createHorizontalStrut(12), muted("When closing"), closeBox);
        loadOptions();

        downloadBtn = new MainButton("Download"); downloadBtn.setIcon(Glyph.DOWN.icon(18, null)); downloadBtn.setIconTextGap(8);
        downloadBtn.addActionListener(e -> download());
        cancelBtn = quiet("Cancel", Glyph.CROSS, e -> { cancel = true; progressLabel.setText("Cancelling…"); });
        cancelBtn.setEnabled(false);
        progress = new JProgressBar(0, 1000);
        progress.setPreferredSize(new Dimension(200, 10));
        progressLabel = muted("Ready.");
        progressLabel.setMinimumSize(new Dimension(10, 16));
        JPanel pr = new JPanel(new BorderLayout(0, 4));
        pr.setOpaque(false);
        pr.add(progressLabel, BorderLayout.NORTH); pr.add(progress, BorderLayout.CENTER);
        logBtn = quiet("Show log", Glyph.PAGE, e -> showLog(!logPane.isVisible()));
        JPanel r4 = new JPanel(new BorderLayout(12, 0));
        r4.setOpaque(false);
        waitBtn = small("Add to queue", Glyph.QUEUE_PLUS, e -> addToQueue());
        waitBtn.setToolTipText("Keeps the ticked songs with everything you chose, to save and split them later all at once. You can go on with other songs");
        queueBtn = small("Queue", Glyph.LIST, e -> showQueue());
        queueBtn.setToolTipText("The songs that wait, and the button to start them");
        r4.add(row(downloadBtn, waitBtn, queueBtn, cancelBtn), BorderLayout.WEST); r4.add(pr, BorderLayout.CENTER); r4.add(row(logBtn), BorderLayout.EAST);
        log = new JTextArea(5, 40);
        log.setEditable(false);
        log.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JPanel rows = new JPanel();
        rows.setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        for (JComponent c : List.of(r1, r2, r3, r4)) { c.setAlignmentX(0); rows.add(c); rows.add(Box.createVerticalStrut(8)); }
        logPane = scroll(log);
        p.add(rows, BorderLayout.NORTH);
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

    void repaintTables() { if (items != null) items.repaint(); if (songs != null) songs.repaint(); }

    // =========================================================================== links

    private boolean findLists() { return findBox.getSelectedItem() == Find.LISTS; }
    private final Icon globe = Glyph.GLOBE.icon(14, null);
    private boolean tight() { return sitesBtn.getWidth() > 0 && sitesBtn.getPreferredSize().width > sitesBtn.getWidth(); }
    /** Names the sites on their button, in short when a small window leaves too little room. */
    void nameSites() {
        String s = Search.label(findLists(), prefs.get("searchOff", "")) + " ▾";
        sitesBtn.setText(s);
        sitesBtn.setIcon(globe);
        if (tight()) sitesBtn.setText(s.replace("Internet Archive", "Archive"));
        if (tight()) sitesBtn.setIcon(null);
    }

    /** The menu opens again after each click, because several sites are often switched in a row. */
    void chooseSites() {
        JPopupMenu m = new Theme.Menu();
        boolean lists = findLists();
        String off = prefs.get("searchOff", "");
        for (Search.In in : Search.In.values()) {
            JCheckBoxMenuItem i = new JCheckBoxMenuItem(in.title(lists), Search.on(lists, off).contains(in));
            i.setEnabled(in.has(lists));
            i.addActionListener(e -> { prefs.put("searchOff", Search.flip(in, lists, off)); nameSites(); chooseSites(); });
            m.add(i);
        }
        m.show(sitesBtn, 0, sitesBtn.getHeight());
    }

    void addLink() {
        String text = link.getText().trim();
        if (text.isEmpty()) return;
        Source s = YouTube.source(text, findLists(), Search.on(findLists(), prefs.get("searchOff", "")));
        if (s == null) { sourceStatus.setText("That isn't a link the app can read."); return; }
        link.setText("");
        add(s);
    }

    /** Opens the chosen result of a search for playlists, as if its link had been pasted. */
    void openFound() {
        Found f = foundList.getSelectedValue();
        if (f != null) add(YouTube.source(f.url()));
    }

    /** Looks for the whole of a song that its site only gives a part of. */
    void elsewhere(Item i) { add(Search.elsewhere(i, prefs.get("searchOff", ""))); }

    private void add(Source s) {
        for (int i = 0; i < sources.size(); i++) if (sources.get(i).url.equals(s.url) && Objects.equals(sources.get(i).wantedId, s.wantedId)) sources.remove(i--);
        int top = sources.contains(files) ? 1 : 0;
        sources.add(top, s);
        while (sources.size() > RECENT + top) sources.remove(sources.size() - 1);
        sourceList.setSelectedIndex(top);
        showSource(s);
        if (!busy && !Tools.missing().isEmpty()) installEngine(Tools.NAMES);
    }

    // =========================================================================== files

    void addFiles() {
        if (lesson != null) { lesson.songs(); return; }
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

    void add(List<Path> in) { add(in, true); }

    /** Stems that were just made join the files, unticked, since they are saved already. */
    void listStems(List<Stems.Job> jobs) {
        if (!stems.addBox.isSelected()) return;
        List<Path> l = jobs.stream().flatMap(j -> Stems.files(j).stream()).distinct().toList();
        if (l.isEmpty()) return;
        log("Added " + l.size() + (l.size() == 1 ? " stem" : " stems") + " to Files on this " + Os.PC + ".");
        add(l, false);
    }

    void add(List<Path> in, boolean tick) { add(in, tick, true); }

    /** Without show, the list that is open now stays open. */
    void add(List<Path> in, boolean tick, boolean show) {
        List<Path> plugins = in.stream().filter(App::plugin).toList();
        if (!plugins.isEmpty()) { SwingUtilities.invokeLater(() -> addPlugins(plugins)); in = in.stream().filter(p -> !plugin(p)).toList(); if (in.isEmpty()) return; }
        List<Path> from = in;
        sourceStatus.setText("Looking for audio files…");
        pool.submit(() -> {
            List<Path> found = Media.collect(from, LIMIT);
            SwingUtilities.invokeLater(() -> {
                sourceStatus.setText(found.isEmpty() ? "No audio files found there." : "Right-click a link for options.");
                if (found.isEmpty()) return;
                Set<Path> have = new HashSet<>();
                files.items.forEach(i -> have.add(i.file));
                List<Item> fresh = found.stream().filter(p -> !have.contains(p)).map(Item::new).toList();
                if (!tick) fresh.forEach(i -> i.checked = false);
                int at = files.items.size();
                files.items.addAll(fresh);
                if (!sources.contains(files)) sources.add(0, files);
                sourceList.repaint();
                if (!show && current != files && current != null) { read(fresh); return; }
                sourceList.setSelectedIndex(0);
                showSource(files);
                if (!fresh.isEmpty()) { items.setRowSelectionInterval(at, at); items.scrollRectToVisible(items.getCellRect(at, 0, true)); }
                read(fresh);
            });
        });
    }

    /** Reads tags and timestamps in the background, a few files at a time. */
    void read(List<Item> list) {
        if (list.isEmpty()) return;
        if (Tools.find("ffmpeg") == null) { itemStatus.setText("The app needs ffmpeg to read files."); if (!busy) installEngine(List.of("ffmpeg")); return; }
        for (Item it : list)
            pool.submit(() -> {
                try { Media.read(it, () -> false); } catch (Exception ex) { it.error = String.valueOf(ex.getMessage()); }
                SwingUtilities.invokeLater(() -> {
                    if (it.error == null && session != null) session.reapply(it);
                    if (it.error != null) it.checked = false;
                    if (current != files) return;
                    itemModel.refresh();
                    if (chosen.contains(it)) choose();
                });
            });
    }

    void remove(List<Item> gone) {
        if (busy) { itemStatus.setText("Wait until the work at the bottom has finished."); return; }
        files.items.removeAll(new ArrayList<>(gone));
        if (files.items.isEmpty()) { sources.removeElement(files); if (current == files) showSource(null); }
        else if (current == files) showSource(files);
        sourceList.repaint();
    }

    // =========================================================================== reading links

    /** Puts the reason and the way out where the songs would have been. */
    void trouble(Source s) {
        itemStatus.setText(" ");
        help(explain(s.error), false);
        sourceStatus.setText("Right-click a link for options.");
    }

    void help(String html, boolean setup) {
        helpText.setText(html);
        findBtn.setVisible(!setup && current != null && current.error != null && current.error.song != null);
        retryBtn.setVisible(!setup && current != null); browserBtn.setVisible(!setup && current != null); setupBtn.setVisible(setup);
        ((CardLayout) itemCards.getLayout()).show(itemCards, "help");
    }

    /** What to do first, while nothing is chosen. */
    void welcome() {
        itemStatus.setText(" ");
        help("<html><body style='width:205px'><b>Start here</b><br><br>Paste a link to a playlist, album or song at the top left, or type words to search several music sites, and press Enter.<br><br>Or add music you already have: press Add files, or drop files and folders anywhere on this window.</body></html>", false);
    }

    /** On a new computer no link can be read until the helper programs are there. Says so where the songs would be. */
    void setup() {
        boolean gone = prefs.getBoolean("gotEngine", false);
        itemStatus.setText(" ");
        help(explain("One more step", (setupError != null ? "The engine couldn't be downloaded. " + setupError : gone ? "Part of the engine has disappeared since it was downloaded: " + String.join(", ", Tools.missing()) + ". " + (Os.MAC ? "" : "Your antivirus has probably removed it.") : "The app needs its engine to read links: " + String.join(", ", Tools.missing()) + ". These are free programs, downloaded once."),
                busy ? "Wait until the download at the bottom has finished." : (setupError != null ? "Check your internet connection, then press Download engine again." : gone ? (Os.MAC ? "Press Download engine again." : "Allow the folder " + Tools.OWN + " in your antivirus, then press Download engine again.") : "Press Download engine.") + (current == null ? "" : " Your link loads by itself when it is done.")), true);
    }

    static String explain(Trouble t) { return explain(t.title, t.why, t.fix); }
    static String explain(String title, String why, String fix) {
        return "<html><body style='width:205px'><b>" + esc(title) + "</b><br><br>" + esc(why) + "<br><br><b>What you can do</b><br>" + esc(fix) + "</body></html>";
    }
    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;"); }

    interface Browser { void open(java.net.URI page) throws Exception; }
    Browser browser = u -> Desktop.getDesktop().browse(u);

    void openLink(Source s) { web(s.url); }

    /** Only web pages: the address comes from a site, and anything else could start a program. */
    void web(String url) {
        if (!url.matches("(?i)https?://.+")) { log("That isn't a web page: " + url); return; }
        try { browser.open(java.net.URI.create(url)); } catch (Exception ex) { log("Couldn't open the browser: " + ex.getMessage()); }
    }

    /** Shows only the songs that have the words in the box in them. */
    private void sift() {
        List<Item> kept = chosen;
        List<String> words = Sift.words(siftBox.getText());
        if (words.equals(itemModel.words)) return;
        if (itemModel.words.isEmpty()) unsifted = itemStatus.getText(); else if (words.isEmpty()) itemStatus.setText(unsifted);
        itemModel.sift(words);
        for (Item i : kept) { int r = itemModel.rows.indexOf(i); if (r >= 0) items.addRowSelectionInterval(r, r); }
        if (chosen.isEmpty() != kept.isEmpty() || !new HashSet<>(chosen).equals(new HashSet<>(kept))) choose();
        sifted();
    }

    /** Says what part of the list is shown, and whether there are ticked songs among the rest: those are saved too. */
    private void sifted() {
        if (current == null || current.items == null || current.lists()) return;
        int all = itemModel.all.size(), shown = itemModel.rows.size();
        if (itemModel.words.isEmpty()) return;
        long hidden = itemModel.all.stream().filter(i -> i.checked).count() - itemModel.rows.stream().filter(i -> i.checked).count();
        itemStatus.setText((shown == 0 ? "No song in this list has that in it" : shown + " of " + all + " songs shown") + (hidden == 0 ? "" : ". " + hidden + " ticked " + (hidden == 1 ? "one is" : "ones are") + " hidden, but will be saved too"));
    }

    void showSource(Source s) {
        ((CardLayout) itemCards.getLayout()).show(itemCards, "songs");
        whyBtn.setVisible(false); openBtn.setVisible(false); nextBtn.setVisible(false);
        if (s != current) { stopTaste(); pictures.forget(); if (!siftBox.getText().isEmpty()) siftBox.setText(""); }
        current = s;
        boolean local = s == files;
        removeBtn.setVisible(local); nameRemove.run();
        if (s != null && linkOptions == local) { saveOptions(); linkOptions = !local; loadOptions(); }
        items.clearSelection();
        itemModel.set(s == null || s.items == null ? List.of() : s.items);
        choose();
        if (s != null && s.items != null) { ready(s); if (s.restored) { s.restored = false; names(s); } return; }
        if (s == null) { welcome(); return; }
        if (!Tools.missing().isEmpty()) { setup(); return; }
        itemStatus.setText("Loading…");
        if (s.loading) return;
        long began = System.nanoTime();
        javax.swing.Timer clock = new javax.swing.Timer(1000, null);
        clock.addActionListener(e -> {
            long sec = (System.nanoTime() - began) / 1_000_000_000L;
            if (!s.loading) clock.stop();
            else if (current == s && sec >= 5) itemStatus.setText("Loading… " + sec + " s" + (sec < 60 ? "" : (Os.MAC ? "" : ". Your antivirus may be holding up yt-dlp.")));
        });
        clock.start();
        log("Reading " + s.url);
        s.loading = true; s.error = null;
        sourceList.repaint();
        pool(s.site().station()).submit(() -> {
            try { YouTube.load(s); } catch (Throwable ex) { s.error = ex instanceof Trouble t ? t : Trouble.of(s.site(), s.list, ex.getMessage()); }
            SwingUtilities.invokeLater(() -> {
                s.loading = false;
                sourceList.repaint();
                if (s.error != null) { s.title = s.error.title + (s.search ? ": " + s.title.replaceFirst("^(Nothing found: )?(Search|Playlists): ", "") : s.wantedId != null ? " (" + s.wantedId + ")" : s.site().youtube() || s.error.title.contains(s.site().name()) ? "" : " (" + s.site().name() + ")"); log("Couldn't load " + s.url + ": " + s.error.why); }
                saveRecent();
                if (current == s) { if (s.error == null) { itemModel.set(s.items); ready(s); } else trouble(s); }
                if (s.error == null) { int n = s.lists() ? s.found.size() : s.items.size(); log("Found " + n + (s.lists() ? " playlist" : s.site().station() ? " episode" : " song") + (n == 1 ? "" : "s") + " in " + (System.nanoTime() - began) / 1_000_000_000L + " s."); names(s); }
            });
        });
    }

    /** Fills in the names a site left out of its list, while the list stays open. */
    void names(Source s) {
        if (s.search || s.site().youtube() || s.items.stream().allMatch(i -> i.detailed)) return;
        (s.site().station() ? Plugins.POOL : namer).submit(() -> {
            try {
                YouTube.names(s, it -> SwingUtilities.invokeLater(() -> {
                    it.moveStems(cutting(it));
                    if (current != s) return;
                    itemModel.refresh();
                    if (chosen.contains(it)) choose();
                    updateButtons();
                }), () -> current != s);
            } catch (InterruptedException ignored) { }
        });
    }

    void ready(Source s) {
        if (s.local) {
            sourceStatus.setToolTipText(null);
            itemStatus.setText(s.items.size() + (s.items.size() == 1 ? " file" : " files"));
            if (!s.items.isEmpty()) items.setRowSelectionInterval(0, 0);
            return;
        }
        if (!s.site().tested()) sourceStatus.setToolTipText(s.site().name() + " hasn't been tested with this app, so some things may be missing.");
        if (s.lists()) {
            sourceStatus.setText("Right-click a link for options.");
            searched(s);
            foundList.setListData(s.found.toArray(new Found[0]));
            foundList.setSelectedIndex(0);
            foundList.ensureIndexIsVisible(0);
            openBtn.setVisible(true);
            ((CardLayout) itemCards.getLayout()).show(itemCards, "found");
            return;
        }
        whyBtn.setVisible(s.note != null);
        sourceStatus.setText("Right-click a link for options.");
        itemStatus.setText(s.note != null ? "Only the linked song was added, not the list." : s.items.size() > 1 && s.items.stream().anyMatch(i -> i.id.equals(s.wantedId))
                ? ONE_TICKED : s.items.size() + (s.site().station() ? " episode" : " song") + (s.items.size() == 1 ? "" : "s") + (s.site().tested() ? "" : ". The app hasn't been tested with " + s.site().name() + "."));
        if (s.items.size() == 1 && s.items.get(0).preview) itemStatus.setText("Only a short preview is available. Tick it to save that anyway.");
        if (s.search) searched(s);
        else if (s.missed != null) itemStatus.setText(s.missed);
        int r = 0;
        for (int i = 0; i < s.items.size(); i++) if (s.items.get(i).id.equals(s.wantedId)) r = i;
        items.setRowSelectionInterval(r, r);
        items.scrollRectToVisible(items.getCellRect(r, 0, true));
    }

    /** The line and the button under the results of a search. */
    private void searched(Source s) {
        boolean on = Search.goesOn(s);
        itemStatus.setText((s.lists() ? s.found.size() : s.items.size()) + " found" + (on ? "" : ", no more") + (s.missed == null ? "" : ". " + s.missed));
        nextBtn.setVisible(on);
        nextBtn.setEnabled(!s.more);
        nextBtn.setText(s.more ? "Loading…" : "Show more");
    }

    /** Adds the next results of a search to the end of the list. Ticks, edits and the selection stay. */
    void showMore() {
        Source s = current;
        if (s == null || s.more || !Search.goesOn(s)) return;
        s.more = true;
        searched(s);
        List<Item> had = s.items;
        pool.submit(() -> {
            Search.Batch b = null;
            String why = null;
            try { b = Search.look(s); } catch (Throwable ex) { why = (ex instanceof Trouble t ? t : Trouble.of(s.site(), null, ex.getMessage())).why; }
            Search.Batch got = b;
            String bad = why;
            SwingUtilities.invokeLater(() -> {
                s.more = false;
                if (s.items != had) return; // loaded again meanwhile
                int songs = s.items.size(), lists = s.found.size();
                if (got != null) log("Found " + Search.add(s, got) + " more for " + s.title + "."); else log("Couldn't get more for " + s.title + ": " + bad);
                sourceList.repaint();
                if (current != s) return;
                searched(s);
                if (bad != null) itemStatus.setText(bad);
                if (s.found.size() > lists) {
                    int at = foundList.getSelectedIndex();
                    foundList.setListData(s.found.toArray(new Found[0]));
                    foundList.setSelectedIndex(at);
                    foundList.ensureIndexIsVisible(lists);
                }
                if (s.items.size() > songs) { itemModel.grow(s.items); items.scrollRectToVisible(items.getCellRect(songs, 0, true)); }
            });
        });
    }

    void loadRecent() {
        for (int i = 0; i < RECENT; i++) {
            String v = prefs.get("recent" + i, null);
            if (v == null) break;
            String[] p = v.split("\n", 3);
            if (p.length < 3) continue;
            Source s = new Source(p[0], p[2]);
            s.search = Search.of(p[0]) != null;
            s.playlist = p[0].contains("list=");
            s.wantedId = p[1].isEmpty() ? null : p[1];
            sources.addElement(s);
        }
    }

    void saveRecent() {
        if (lesson != null) return; // the links of the tutorial are gone with it
        List<Source> links = Collections.list(sources.elements()).stream().filter(s -> !s.local).toList();
        for (int i = 0; i < RECENT; i++) {
            if (i >= links.size()) { prefs.remove("recent" + i); continue; }
            Source s = links.get(i);
            String t = s.title.length() > 200 ? s.title.substring(0, 200) : s.title;
            String v = s.url + "\n" + (s.wantedId == null ? "" : s.wantedId) + "\n" + t.replace('\n', ' ').replace('\0', ' ');
            if (v.length() < Preferences.MAX_VALUE_LENGTH) prefs.put("recent" + i, v);
        }
    }

    // =========================================================================== one song

    boolean cutting(Item i) { return i.cut() && splitBox.isSelected(); }

    /** Shows the tracks of the songs selected in the middle, keeping the selection on the right where possible. */
    void choose() {
        stopEdit();
        Set<Object> keep = new HashSet<>();
        for (int r : songs.getSelectedRows()) keep.add(id(songModel.rows.get(r)));
        chosen = Arrays.stream(items.getSelectedRows()).filter(r -> r < itemModel.rows.size()).mapToObj(itemModel.rows::get).toList();
        item = chosen.size() == 1 ? chosen.get(0) : null;
        unread = null;
        songModel.fill(chosen);
        for (int r = 0; r < songModel.rows.size(); r++) if (keep.contains(id(songModel.rows.get(r))) || songModel.rows.size() == 1) songs.addRowSelectionInterval(r, r);
        if (item != null && Tracklist.spread(item)) { item.moveStems(cutting(item)); itemModel.refresh(); choose(); return; }
        fields();
        showStems();
        if (item != null && item.file == null && !item.detailed) details(item);
    }

    private static Object id(Song s) { return s.mark() == null ? s.item() : s.mark(); }

    /** Tags and timestamps take a second or two to fetch, so this only happens for a song the user stays on. */
    void details(Item it) {
        pool(it.site().station()).submit(() -> {
            if (item != it) return; // the user already moved on
            Exception err = null;
            try { YouTube.ensureDetails(it, () -> item != it && !busy); } catch (Exception ex) { err = ex; }
            Exception err2 = err;
            String e = err == null ? null : err.getMessage();
            SwingUtilities.invokeLater(() -> {
                if (it.detailed) it.moveStems(cutting(it));
                itemModel.refresh();
                if (!it.detailed && err2 instanceof InterruptedException) return; // left and came back: it is being read again
                if (item == it) { if (it.detailed) choose(); else { unread = it; fields(); Trouble t = err2 instanceof Trouble x ? x : Trouble.of(it.site(), null, e); songHint.setText("Couldn't read this one: " + t.why); songHint.setToolTipText(html(t.why + " " + t.fix)); } }
                else if (chosen.contains(it)) choose();
            });
        });
    }

    void fields() {
        Item it = item;
        filling = true;
        try {
            boolean has = it != null && it.detailed, marks = has && !it.marks().isEmpty();
            boolean part = it != null && Search.partial(it);
            fullRow.setVisible(part);
            if (part) {
                fullNote.setText(it.site().name() + (it.locked ? " doesn't let this song be saved." : " only gives out a short preview of this song."));
                fullBtn.setToolTipText("Searches " + (it.duration >= Model.LONG ? "the other sites" : it.site().youtube() ? "SoundCloud" : "YouTube") + " for the same artist and title. Check that it is the version you want");
            }
            boolean loading = it != null && !has && it.error == null && it != unread;
            detailBar.setVisible(loading);
            detailNote.setText(loading ? "Loading details…" : it == null && chosen.size() > 1 ? "Select one song to edit" : it != null && !has ? "Couldn't load the details" : "");
            listenBtn.setToolTipText(loading ? "Ready as soon as the details have loaded" : has ? "Listen to the whole song, and mark where to cut it if you like" : "Select one song first");
            detailHead.setText(it != null ? (it.file == null ? it.rawTitle : it.file.getFileName()) + (it.duration > 0 ? "  ·  " + Exporter.hms(it.duration) : "") : chosen.isEmpty() ? "Nothing selected" : chosen.size() + " songs selected");
            detailHead.setToolTipText(it == null ? null : it.file == null ? it.rawTitle : it.file.toString());
            JTextField[] fs = {fArtist, fTitle, fAlbum};
            String[] v = has ? new String[]{it.artist, it.title, it.album} : loading ? new String[]{"Loading…", "Loading…", "Loading…"} : new String[]{"", "", ""};
            for (int i = 0; i < 3; i++) if (!fs[i].getText().equals(v[i])) { fs[i].setText(v[i]); fs[i].setCaretPosition(0); }
            for (JComponent c : List.of(fArtist, fTitle, fAlbum, pasteBtn, moreBtn, addBtn)) c.setEnabled(has);
            listenBtn.setEnabled(has && !busy);
            useBox.removeAllItems();
            if (has) { it.lists.keySet().forEach(useBox::addItem); useBox.setSelectedItem(it.use); }
            for (JComponent c : List.of(useBox, swapItem, delBtn)) c.setEnabled(marks && cutting(it));
            cutBox.setEnabled(marks && splitBox.isSelected());
            cutBox.setSelected(has && cutting(it));
            boolean rough = marks && Tracklist.rough(it.use), cloud = rough && !it.use.endsWith(Tracklist.ROUGH);
            String whose = rough ? Tracklist.whose(it.use) : "";
            boolean even = marks && Tracklist.even(it.use), doubt = (rough || even) && cutting(it);
            cutNote.setVisible(doubt);
            if (doubt) cutNote.setText(even ? Tracklist.all(it.use) ? "No times on the page: these cuts are evenly spaced guesses. Move them in Listen and cut." : "Songs without a time are evenly spaced guesses. Move them in Listen and cut." : cloud ? whose + "'s times can be seconds off or miss songs. Check them in Listen and cut." : whose + "'s times can be up to a minute off. Check them in Listen and cut.");
            String why = even ? "<html>The page doesn't say when these songs start, so their cuts are only a place to begin.<br>Press <b>Listen and cut</b> to move them to where the songs start.<br>Or untick <b>Cut into tracks</b> first, and place them yourself while listening: each new cut takes the next name.</html>" : rough && !cloud ? "<html>" + whose + " only notes the minute a song started, so a cut can be up to a minute off and a track may start with the end of the one before.<br>Press <b>Listen and cut</b> to check and move the cuts. Without the tick, the show stays one file.</html>" : cloud ? "<html>" + whose + "'s track times come from the uploader or from song recognition. They can be a few seconds off, or miss songs,<br>so a track may start with the end of the one before.<br>Press <b>Listen and cut</b> to check and move the cuts. Without the tick, the mix stays one file.</html>" : null;
            cutBox.setToolTipText(why != null ? why : "Saves each track of this mix as a file of its own. Without the tick it stays one file"); cutNote.setToolTipText(why);
            allBtn.setVisible(songModel.rows.size() > 1); artistBtn.setVisible(songModel.rows.size() > 1);
            tracksBtn.setText(has ? Tracklist.tag(it) : ""); tracksBtn.setVisible(!tracksBtn.getText().isEmpty());
            songHint.setText(it == null ? chosen.isEmpty() ? itemModel.rows.isEmpty() ? " " : "Click a song in the list to see it here. Ticked songs are saved either way." : "Click one mix by itself to edit its track list." : it.error != null ? "Couldn't read this file: " + it.error : !has ? "Reading tags and timestamps…"
                    : cutting(it) && !it.tracklist.isEmpty() && !even ? it.tracklist.size() + (it.tracklist.size() == 1 ? " song has" : " songs have") + " no time and " + (it.tracklist.size() == 1 ? "isn't" : "aren't") + " in this list. Listen and cut shows them."
                    : cutting(it) ? "Double-click to edit. Untick tracks you don't want."
                    : cloud && Tracklist.mostlyUnknown(it.marks(), it.duration) ? whose + " didn't recognise most of this mix, so it isn't cut by itself."
                    : even ? "This saves as one file. In Listen and cut, each new cut takes the next name on the tracklist."
                    : marks ? "This saves as one file. Tick \"Cut into tracks\" to cut it."
                    : has && !it.tracklist.isEmpty() ? "This tracklist has no times. Place the cuts in Listen and cut."
                    : "No timestamps found, so this saves as one file. Paste a tracklist, or press Listen and cut.");
            songHint.setToolTipText(songHint.getText());
        } finally { filling = false; }
    }

    void showTracklist(Item it) {
        JTextArea a = new JTextArea(Tracklist.text(it), 20, 56);
        a.setFont(font(Font.PLAIN, 13)); a.setEditable(false); a.setCaretPosition(0); a.setMargin(new Insets(6, 8, 6, 8));
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.add(muted(it.marks().size() >= 2 && !Tracklist.even(it.use) ? Tracklist.rough(it.use) ? "From " + Tracklist.whose(it.use) + ". The times may be " + Tracklist.off(it.use) + " off." : "The tracks and where they start. Source: " + it.use + "." : "From the page of this mix. Listen and cut shows it too, and names your cuts after it."), BorderLayout.NORTH);
        p.add(scroll(a), BorderLayout.CENTER);
        Object[] choices = {"Copy", "Close"};
        if (JOptionPane.showOptionDialog(frame, p, "Tracklist", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[1]) == 0)
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(a.getText()), null);
    }

    void pasteTimes() {
        Item it = item;
        JTextArea a = new JTextArea(18, 60);
        a.setFont(font(Font.PLAIN, 13));
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.add(muted("One track per line, such as \"3:20 Artist - Title\". Track lengths work too if they add up to the whole length."), BorderLayout.NORTH);
        p.add(scroll(a), BorderLayout.CENTER);
        a.addAncestorListener(new javax.swing.event.AncestorListener() {
            public void ancestorAdded(javax.swing.event.AncestorEvent e) { a.requestFocusInWindow(); }
            public void ancestorRemoved(javax.swing.event.AncestorEvent e) { }
            public void ancestorMoved(javax.swing.event.AncestorEvent e) { }
        });
        if (JOptionPane.showConfirmDialog(frame, p, "Paste timestamps", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        useText(it, a.getText(), "Pasted");
    }

    private Path listenDir;

    // ------------------------------------------------------------------ hearing how a song starts

    private Item tasted;            // the one that is playing or on its way
    private Player taster;          // null while it is on its way
    private volatile int tasteNo;   // goes up with every click, so an answer that comes too late is known
    private String tasteLine, beforeTaste;
    /** Keeps the ring turning while the first seconds are on their way. */
    private final javax.swing.Timer spin = new javax.swing.Timer(33, e -> {
        int r = tasted == null || taster != null ? -1 : itemModel.rows.indexOf(tasted);
        if (r < 0) ((javax.swing.Timer) e.getSource()).stop(); else items.repaint(items.getCellRect(r, 4, true));
    });

    Grid.Play tasting(Item i) { return i.locked || i.error != null || i.file != null && !i.detailed ? Grid.Play.NONE : i != tasted ? Grid.Play.READY : taster == null ? Grid.Play.LOADING : Grid.Play.PLAYING; }

    /** Plays the first seconds of a song, or stops them. Of a song behind a link only those are downloaded. */
    void taste(Item it) {
        boolean again = it == tasted;
        if (tasting(it) == Grid.Play.NONE) return;
        stopTaste();
        if (again) return;
        List<String> need = it.file != null ? List.of("ffmpeg") : Tools.NAMES;
        if (!Tools.missing(need).isEmpty()) { if (!busy) installEngine(need); return; }
        int no = tasteNo;
        tasted = it;
        beforeTaste = itemStatus.getText();
        tasteLine("Getting the first " + Taste.SECONDS + " seconds…");
        itemModel.refresh();
        spin.start();
        pool(it.file == null && it.site().station()).submit(() -> {
            Path got = null;
            String why = null;
            try { got = Taste.get(it, () -> no != tasteNo); } catch (Throwable ex) { why = (ex instanceof Trouble t ? t : Trouble.of(it.site(), null, ex.getMessage())).why; }
            Path file = got;
            String bad = why;
            SwingUtilities.invokeLater(() -> {
                if (no != tasteNo) return;
                if (file == null) { stopTaste(); log("Couldn't play the start of " + it.rawTitle + ": " + bad); itemStatus.setText(bad); return; }
                Runnable over = () -> SwingUtilities.invokeLater(() -> { if (no == tasteNo) stopTaste(); });
                taster = new Player(String.valueOf(Tools.find("ffmpeg")), file, over, m -> SwingUtilities.invokeLater(() -> itemStatus.setText(m)));
                taster.until = Taste.SECONDS;
                taster.play();
                tasteLine("Playing the start");
                itemModel.refresh();
            });
        });
    }

    private void tasteLine(String s) { tasteLine = s; itemStatus.setText(s); }

    void stopTaste() {
        tasteNo++;
        if (tasted == null) return;
        if (taster != null) taster.stop();
        tasted = null; taster = null;
        if (itemStatus.getText().equals(tasteLine)) itemStatus.setText(beforeTaste); // unless something else is said by now
        itemModel.refresh();
    }

    /** Opens the player to cut by ear. The song behind a link is downloaded in full first, and the download is used again for saving. */
    void listen() {
        stopEdit();
        Item it = item;
        if (it == null || busy) return;
        stopTaste();
        List<String> need = it.file != null ? List.of("ffmpeg") : Tools.NAMES;
        if (!Tools.missing(need).isEmpty()) { installEngine(need); return; }
        if (it.file != null || it.heard(false)) { listen(it); return; }
        boolean m4a = formatBox.getSelectedItem() == Exporter.Format.SAME;
        if (it.preview) it.previewOk = true;
        task(() -> {
            if (Heard.dir == null && listenDir == null) listenDir = Files.createTempDirectory("mixcarver-listen-");
            Path dir = Files.createTempDirectory(Heard.dir != null ? Files.createDirectories(Heard.dir) : listenDir, "part");
            log("Downloading to listen: " + it.rawTitle);
            boolean good = false;
            try {
                Path got = YouTube.download(it, dir, m4a, (m, f) -> status(it.rawTitle + "  ·  " + m, f), () -> cancel);
                Heard.keep(it, got, m4a);
                good = it.audio.equals(got); // or else it was moved, and only the empty folder is left
            } finally { if (!good) Exporter.deleteTree(dir); }
            return "Downloaded. Saving uses the same download." + (Heard.dir == null ? "" : " It is kept until you clear your work when closing.");
        }, m -> listen(it));
    }

    private void listen(Item it) {
        cutter = new Cutter(frame, it, it.file != null ? it.file : it.audio, cutting(it) || it.marks().size() > 1 && !Tracklist.even(it.use) ? it.marks() : List.of());
        if (lesson != null) cutter.leave = lesson::stop;
        List<Mark> m;
        try { m = cutter.ask(); } finally { cutter = null; }
        if (m != null && it.file != null) it.checked = true; // or the cuts wouldn't be saved
        if (m != null) setMarks(it, m, it.lists.containsKey(it.use) && !it.lists.get(it.use).isEmpty() ? it.use : "By hand");
    }

    void loadTimes() {
        Item it = item;
        List<Path> p = Picker.files(frame, "Load a tracklist", it.file != null ? it.file.getParent().toString() : prefs.get("cueDir", outDir.getText().trim()), false, "Cue sheets and text files", List.of("cue", "txt"));
        if (p.isEmpty()) return;
        if (it.file == null) prefs.put("cueDir", p.get(0).getParent().toString());
        try { useText(it, Media.text(p.get(0)), "Loaded"); } catch (IOException ex) { log("Couldn't read that file: " + ex.getMessage()); }
    }

    /** Takes a cue sheet or any text with timestamps. */
    boolean useText(Item it, String text, String name) {
        List<Mark> m = Media.cue(text).values().stream().filter(l -> l.size() >= 2).findFirst().orElseGet(() -> Timestamps.parse(text, it.duration, it.by()));
        m.removeIf(x -> it.duration > 0 && x.start >= it.duration - 1);
        for (Mark x : m) if (x.artist == null || x.artist.isBlank()) x.artist = it.by();
        if (m.size() < 2) { JOptionPane.showMessageDialog(frame, "No list of at least two timestamps was found there.", "Timestamps", JOptionPane.INFORMATION_MESSAGE); return false; }
        setMarks(it, m, name);
        return true;
    }

    void swap() {
        stopEdit();
        for (Mark m : item.marks()) { String a = m.artist; m.artist = m.title; m.title = a; }
        item.edited = true;
        songModel.refresh();
    }

    /** One artist for many tracks at once. */
    void setArtist() {
        stopEdit();
        List<Song> l = List.copyOf(songModel.rows);
        if (l.isEmpty()) return;
        int[] on = songs.getSelectedRows();
        Song first = l.get(on.length > 0 ? on[0] : 0);
        Artists a = Artists.ask(frame, l.stream().map(s -> s.mark() != null ? s.mark().artist : s.item().artist).toList(), on, first.item().by());
        if (a == null) return;
        String name = a.name.getText().trim();
        for (int r : a.rows()) { Song s = l.get(r); if (s.mark() != null) s.mark().artist = name; else s.item().artist = name; s.item().edited = true; }
        fields(); itemModel.refresh(); songModel.refresh();
    }

    void setMarks(Item it, List<Mark> m, String name) {
        if (Tracklist.even(name)) { it.lists.remove(name); name = "By hand"; } // no longer guesses
        it.lists.put(name, new ArrayList<>(m));
        it.use = name; it.cutChoice = true; it.edited = true;
        it.moveStems(cutting(it));
        itemModel.refresh();
        choose();
    }

    void addMark() {
        stopEdit();
        if (!cutting(item)) {
            if (item.marks().isEmpty()) setMarks(item, List.of(new Mark(0, item.artist, "Track 1"), new Mark(Math.floor(item.duration / 2), item.artist, "Track 2")), "By hand");
            else { item.cutChoice = true; item.moveStems(true); itemModel.refresh(); choose(); }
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

    // =========================================================================== art

    /** Every song on the list: the tracks of the mixes that get cut, and the other songs themselves. */
    List<Song> everySong() {
        List<Song> all = new ArrayList<>();
        for (Item i : itemModel.all) if (i.file != null && !i.detailed) continue; else if (cutting(i)) i.marks().forEach(m -> all.add(new Song(i, m))); else all.add(new Song(i, null));
        return all;
    }

    void findArt() {
        stopEdit();
        List<Song> all = everySong();
        if (all.isEmpty()) { songHint.setText("Add a link or some files first."); return; }
        long have = all.stream().filter(s -> s.mark() == null && s.item().file != null && s.item().art != null).count();
        JCheckBox over = check("Also replace the covers " + (have == 1 ? "1 file already has" : have + " files already have"), false);
        over.setOpaque(false);
        over.setVisible(have > 0);
        JComboBox<Cover.Mode> kind = new JComboBox<>(new Cover.Mode[]{Cover.Mode.ARTIST, Cover.Mode.RELEASE});
        kind.setSelectedItem(mode().online() ? mode() : Cover.Mode.RELEASE);
        Object[] body = {"Search Deezer for " + (all.size() == 1 ? "1 song" : all.size() + " songs") + "?\nThis sends their artist names and titles to deezer.com.\nPictures you chose yourself are kept.", kind, over}, buttons = {"Find art", "Cancel"};
        if (JOptionPane.showOptionDialog(frame, body, "Find art", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, buttons, buttons[0]) != 0) return;
        findArt(all, (Cover.Mode) kind.getSelectedItem(), over.isSelected());
    }

    void findArt(List<Song> all, Cover.Mode kind, boolean replace) {
        if (replace) for (Song s : all) if (s.cover().pick == Cover.Pick.AUTO && s.mark() == null && s.item().file != null && s.item().art != null) { s.cover().pick = Cover.Pick.DEEZER; s.item().edited = true; }
        artBox.setSelectedItem(kind);
        artBtn.setEnabled(false);
        pictures.all(all, (finished, done, n, found) -> {
            artBtn.setEnabled(finished);
            itemStatus.setText(!finished ? "Finding art: " + done + " of " + n : n == 0 ? "Every file already has a cover." : "Found art for " + found + " of " + n + (n == 1 ? " song" : " songs"));
            if (finished) log(itemStatus.getText());
        });
    }

    // =========================================================================== stems

    static Stems.Pick pick(Song s) { return s.mark() == null ? s.item().stems : s.mark().stems; }

    /** The parts of an entry that will be saved, or the song itself. */
    List<Stems.Pick> picks(Item i) { return cutting(i) ? i.marks().stream().filter(m -> m.on).map(m -> m.stems).toList() : List.of(i.stems); }

    /** Tells the bar which songs its options are about. */
    void showStems() { stems.show(Arrays.stream(songs.getSelectedRows()).mapToObj(r -> pick(songModel.rows.get(r))).toList(), songModel.rows.size()); }

    /** Runs something on the window's own thread and waits for the answer. */
    private static boolean onScreen(java.util.function.BooleanSupplier job) {
        boolean[] r = {false};
        try { SwingUtilities.invokeAndWait(() -> r[0] = job.getAsBoolean()); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } catch (java.lang.reflect.InvocationTargetException e) { throw new IllegalStateException(e.getCause()); }
        return r[0];
    }

    public JFrame frame() { return frame; }
    public boolean busy() { return busy; }
    public java.util.function.BooleanSupplier cancel() { return () -> cancel; }
    public void installStems() { if (!busy) task(() -> { Stems.install(this::status, () -> cancel); return "Stems are ready."; }, null); }

    /** Something about ticks or stems changed. A song has to be saved before it can be split, so switching stems on ticks it. A whole file on this PC can be split as it is. */
    public void stemsChanged() {
        for (int r : songs.getSelectedRows()) {
            Song s = songModel.rows.get(r);
            if (!pick(s).on) continue;
            if (s.mark() != null && !songModel.ticked(s)) songModel.tick(s, true);
            if (s.mark() != null || s.item().file == null) s.item().checked = true;
        }
        itemModel.refresh();
        songModel.refresh();
        showStems();
    }

    // =========================================================================== saving

    Exporter.Options options() {
        Exporter.Options o = new Exporter.Options();
        o.format = (Exporter.Format) formatBox.getSelectedItem();
        o.art = mode(); o.square = squareBox.isSelected();
        o.pattern = String.valueOf(patternBox.getSelectedItem());
        if (!o.pattern.contains("{title}")) o.pattern += " {title}";
        o.pack = packBox.isSelected() ? packName.getText().trim() : null; o.sort = packBox.isSelected() && sortBox.isSelected();
        o.split = splitBox.isSelected(); o.full = fullBox.isSelected(); o.skip = skipBox.isSelected();
        o.shift = ((Number) shift.getValue()).doubleValue();
        return o;
    }

    // =========================================================================== the queue

    private void openQueue() {
        String test = lesson != null ? lesson.queue.toString() : System.getProperty("mixcarver.queue");
        if (test == null && System.getProperty("mixcarver.settings") != null) { queueChanged(); return; }
        try {
            queue = Queue.open(test != null ? Paths.get(test) : Tools.HOME.resolve("queue"));
            if (queue == null) log("Another Mixcarver window is using the queue.");
            else if (queue.damaged > 0) log("Part of the queue couldn't be read. A copy is in " + (test != null ? test : Tools.HOME.resolve("queue")) + ".");
            if (queue != null) queue.changed = () -> SwingUtilities.invokeLater(this::queueChanged);
        } catch (IOException | RuntimeException ex) { log("The queue can't be used: " + ex.getMessage()); }
        queueChanged();
    }

    /** Shows how many songs wait. */
    void queueChanged() {
        int n = queue == null ? 0 : queue.open();
        queueBtn.setText(n == 0 ? "Queue" : "Queue (" + n + ")");
        queueBtn.setEnabled(queue != null);
        if (queueBox != null) queueBox.changed();
        updateButtons();
    }

    void showQueue() {
        if (queue == null) return;
        if (queueBox == null) queueBox = new QueueBox(this, queue);
        queueBox.fill();
        queueBox.setVisible(true);
        queueBox.toFront();
    }

    /** Asks about mixes that would be cut at evenly spaced guesses. False if the user would rather not go on. */
    private boolean guesses(List<Item> work) {
        List<Item> l = work.stream().filter(i -> cutting(i) && Tracklist.even(i.use)).toList();
        if (l.isEmpty()) return true;
        Object[] a = {"Save in one piece", "Cut anyway", "Cancel"};
        int r = JOptionPane.showOptionDialog(frame, (l.size() == 1 ? "\"" + l.get(0).title + "\" has" : l.size() + " of these mixes have") + " songs without a time. Their cuts are evenly spaced guesses,\nso tracks will start in the wrong place. You can move the cuts in Listen and cut first.",
                "Cut at guesses?", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, a, a[0]);
        if (r == 0) { for (Item i : l) { i.cutChoice = false; i.moveStems(false); } itemModel.refresh(); choose(); }
        return r == 0 || r == 1;
    }

    void addToQueue() {
        stopEdit();
        Source s = current;
        List<Item> work = ticked(), alone = alone();
        if (queue == null || s == null || work.isEmpty() && alone.isEmpty() || !guesses(work)) return;
        Exporter.Options o = options();
        if (!folder(o)) return;
        saveOptions();
        int go = !alone.isEmpty() || work.stream().flatMap(i -> picks(i).stream()).anyMatch(p -> p.on) ? stems.ready() : 0;
        if (go != 0 && go != 1) return;
        if (go == 1) { alone = List.of(); if (work.isEmpty()) return; }
        List<Item> all = new ArrayList<>(work);
        all.addAll(alone);
        Map<Item, List<Queue.Entry>> had = queue.waiting(all);
        Collection<Queue.Entry> replace = List.of();
        if (!had.isEmpty()) {
            int n = had.size();
            Object[] a = {"Replace", "Keep both", "Cancel"};
            int r = JOptionPane.showOptionDialog(frame, (n == 1 ? "\"" + had.keySet().iterator().next().title + "\" is" : n + " of these songs are") + " already waiting in the queue.\n\nReplace: only what you chose now is done.\nKeep both: first what you chose before, then this.", "Already in the queue", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, a, a[0]);
            if (r != 0 && r != 1) return;
            if (r == 0) { Set<Queue.Entry> x = new LinkedHashSet<>(); had.values().forEach(x::addAll); replace = x; }
        }
        queue(s, work, alone, o, go == 1, replace);
    }

    /** Puts copies in the queue and clears the ticks, so the same songs aren't added twice by accident. */
    void queue(Source s, List<Item> work, List<Item> alone, Exporter.Options o, boolean noStems, Collection<Queue.Entry> replace) {
        List<Item> all = new ArrayList<>(work);
        all.addAll(alone);
        List<Stems.Pick> off = noStems ? work.stream().flatMap(i -> java.util.stream.Stream.concat(java.util.stream.Stream.of(i.stems), i.marks().stream().map(m -> m.stems))).filter(p -> p.on).toList() : List.of();
        off.forEach(p -> p.on = false);
        Map<Item, Map<String, Object>> only = new IdentityHashMap<>();
        for (Item i : alone) only.put(i, Session.recipe(i.stems));
        try {
            queue.add(s, all, only, QueueRun.text(o), o.outDir.toString(), i -> only.containsKey(i) ? "Stems only: " + i.stems.recipe.kind() : QueueRun.describe(i, o), replace);
        } catch (IOException ex) {
            off.forEach(p -> p.on = true);
            JOptionPane.showMessageDialog(frame, "The queue couldn't be written, so nothing was added:\n" + ex.getMessage(), "Queue", JOptionPane.ERROR_MESSAGE);
            return;
        }
        for (Item i : all) { itemModel.check(i, false); i.stems.on = false; }
        itemModel.refresh(); songModel.refresh(); showStems();
        String m = "Added " + all.size() + (all.size() == 1 ? " song" : " songs") + " to the queue.";
        if (!busy) progressLabel.setText(m + (queueRun == null ? " Press Queue to start it." : ""));
        log(m);
        queueChanged();
    }

    void runQueue() {
        if (busy || queue == null || queue.open() == 0) return;
        boolean links = queue.all().stream().anyMatch(e -> e.link && e.open());
        List<String> need = links ? Tools.NAMES : List.of("ffmpeg");
        if (!Tools.missing(need).isEmpty()) { installEngine(need); return; }
        QueueRun[] run = {null};
        List<Stems.Job> made = Collections.synchronizedList(new ArrayList<>());

        task(() -> {
            run[0] = queueRun = new QueueRun(queue, new QueueRun.Host() {
                public void log(String m) { App.this.log(m); }
                public void status(String t, double f) { App.this.status(t, f); }
                public java.util.function.BooleanSupplier cancel() { return () -> cancel; }
                public void split(List<Stems.Job> jobs, boolean skip) throws IOException, InterruptedException { made.addAll(jobs); stems.quietly(jobs, skip); }
            });
            queue.changed.run();
            log("Starting the queue: " + queue.open() + (queue.open() == 1 ? " song." : " songs."));
            AutoCloseable awake = Os.awake();
            try { return queueRun.run(); }
            finally { awake.close(); queueRun = null; SwingUtilities.invokeLater(this::queueChanged); }
        }, m -> { listStems(made); finished(m, run[0].last, run[0].paths); });
        queueChanged();
    }

    /** Reads the folder to save to. */
    private boolean folder(Exporter.Options o) {
        try { o.outDir = Paths.get(outDir.getText().trim()); } catch (InvalidPathException e) { log("That isn't a valid folder."); return false; }
        if (!o.outDir.isAbsolute()) { log("Choose a full folder path, such as D:\\Music."); return false; }
        if (o.pack != null && o.pack.isBlank()) { progressLabel.setText("Give the sample pack a name first."); packName.requestFocusInWindow(); return false; }
        return true;
    }

    /** What can be saved now. */
    List<Item> ticked() { return itemModel.all.stream().filter(i -> i.checked && (i.file == null || i.detailed)).toList(); }

    /** Files with stems on that aren't ticked: the original is split where it is. */
    List<Item> alone() { return itemModel.all.stream().filter(i -> i.file != null && i.detailed && !i.checked && !cutting(i) && i.stems.on).toList(); }

    void updateButtons() {
        if (downloadBtn == null) return;
        Exporter.Options o = options();
        List<Item> work = ticked();
        int n = work.stream().mapToInt(i -> Exporter.count(i, o)).sum(), k = (int) work.stream().flatMap(i -> picks(i).stream()).filter(p -> p.on).count() + alone().size();
        // A long video that wasn't opened yet may still turn out to be a mix.
        boolean more = o.split && work.stream().anyMatch(i -> !i.detailed && i.duration >= Model.LONG);
        String verb = linkOptions ? "Download" : "Save", save = verb + " " + n + (more ? "+" : "") + (n == 1 && !more ? " file" : " files"), split = "plit " + k + (k == 1 ? " song" : " songs");
        downloadBtn.setText(n == 0 && k == 0 ? verb : n == 0 ? "S" + split : k == 0 ? save : save + ", s" + split);
        downloadBtn.setToolTipText(more ? "Long videos you haven't opened yet may be cut into more tracks" : "Saves all ticked songs, cut and split as you chose");
        waitBtn.setEnabled(queue != null && n + k > 0);
        downloadBtn.setEnabled(!busy && n + k > 0 && Tools.missing(linkOptions ? Tools.NAMES : List.of("ffmpeg")).isEmpty());
    }

    void saveOptions() {
        prefs.put(linkOptions ? "linkDir" : "outDir", outDir.getText().trim());
        prefs.put(linkOptions ? "linkFormat" : "format", ((Exporter.Format) formatBox.getSelectedItem()).name());
        prefs.putBoolean(linkOptions ? "linkSquare" : "square", squareBox.isSelected());
        stems.save(); prefs.put("pack", packName.getText().trim());
        prefs.put("art", mode().name());
        prefs.put("pattern", String.valueOf(patternBox.getSelectedItem()));
        prefs.putBoolean("split", splitBox.isSelected()); prefs.putBoolean("full", fullBox.isSelected()); prefs.putBoolean("skip", skipBox.isSelected());
    }

    /** Links and files each keep their own folder, format and Square, because what suits one rarely suits the other. */
    void loadOptions() {
        outDir.setText(prefs.get(linkOptions ? "linkDir" : "outDir", Paths.get(System.getProperty("user.home"), "Music", "Mixcarver").toString()));
        String f = prefs.get(linkOptions ? "linkFormat" : "format", linkOptions ? "MP3_320" : "SAME");
        formatBox.removeAllItems();
        for (Exporter.Format x : Exporter.Format.values()) if (!linkOptions || x != Exporter.Format.FLAC) { formatBox.addItem(x); if (x.name().equals(f)) formatBox.setSelectedItem(x); }
        formatBox.setToolTipText(linkOptions ? "<html>MP3 is made from the best audio the site offers.<br>M4A keeps AAC audio untouched where the site has it, and converts it otherwise.</html>"
                : "\"Same as the file\" copies the audio untouched. Uncompressed files (WAV, AIFF) become FLAC, which sounds identical");
        squareBox.setSelected(prefs.getBoolean(linkOptions ? "linkSquare" : "square", linkOptions));
        outDir.setToolTipText(linkOptions ? "Each playlist gets its own folder in here. Single songs and songs from a search go into a folder called Singles." : "Files are saved straight into this folder. A mix that is cut gets its own folder in it.");    }

    void setBusy(boolean b) { busy = b; if (b) cancel = false; cancelBtn.setEnabled(b); listenBtn.setEnabled(!b && item != null && item.detailed); updateButtons(); updateEngine(); stems.refresh(); }

    void download() {
        stopEdit();
        Source s = current;
        List<Item> work = ticked(), alone = alone();
        if (s == null || work.isEmpty() && alone.isEmpty() || !guesses(work)) return;
        Exporter.Options o = options();
        if (!folder(o)) return;
        saveOptions();
        int go = !alone.isEmpty() || work.stream().flatMap(i -> picks(i).stream()).anyMatch(p -> p.on) ? stems.ready() : 1;
        if (go != 0 && go != 1) return;
        Set<Path> used = new HashSet<>(); // starts with every original, so none is ever overwritten
        files.items.forEach(i -> used.add(Paths.get(i.file.toString().toLowerCase(Locale.ROOT))));
        String look = o.art + " " + o.square;
        for (Item i : work) if (i.preview) i.previewOk = true; // it says so in the list, and was ticked by hand
        Path[] open = {null};
        List<Path> all = new ArrayList<>();
        List<Stems.Job> made = new ArrayList<>();
        task(() -> {
            int ok = 0, bad = 0;
            List<Stems.Job> split = new ArrayList<>();
            try (Ahead ahead = new Ahead(work, () -> cancel)) { for (int i = 0; i < work.size() && !cancel; i++) {
                Item it = work.get(i);
                String tag = "[" + (i + 1) + "/" + work.size() + "] " + it.rawTitle;
                log(tag);
                double done = i;
                if (it.savedLook != null && !it.savedLook.equals(look)) { it.onlyLook = !it.edited; it.edited = true; } else it.onlyLook = false;
                try {
                    for (Exporter.Saved f : Exporter.export(s, it, ahead, o, used, this::log, (m, d) -> status(tag + "  ·  " + m, d < 0 ? -1 : (done + d) / work.size()), () -> cancel)) {
                        all.add(f.file());
                        Stems.Pick p = f.mark() != null ? f.mark().stems : o.split && it.cut() ? null : it.stems;
                        if (p != null && p.on) split.add(new Stems.Job(f.file(), p.recipe));
                    }
                    it.edited = false; // saved now, so the next run may skip it
                    it.savedLook = look;
                    ok++;
                } catch (IOException ex) {
                    bad++;
                    log("  FAILED: " + ex.getMessage());
                    if (it.file != null) continue;
                    Trouble t = ex instanceof Trouble x ? x : Trouble.of(it.site(), null, ex.getMessage());
                    if (String.valueOf(ex.getMessage()).contains("403")) log("  " + it.site().name() + " keeps refusing. Press \"Update engine\" and try again.");
                    else if (!t.title.equals("Couldn't load")) log("  " + t.fix);
                    if (t.stop && i + 1 < work.size()) { log("Stopped here, because " + it.site().name() + " asked for fewer requests. Download again later: what is saved is skipped."); bad += work.size() - i - 1; break; }
                }
            } }
            // A partial pick must not replace the playlist file of a complete earlier run.
            if (s.playlist && o.pack == null && !cancel && bad == 0 && work.size() == s.items.size() && !all.isEmpty())
                try { Exporter.m3u(Exporter.folder(o, s).resolve(Exporter.safe(s.title, 90) + ".m3u8"), all); } catch (IOException ex) { log("Couldn't write the playlist file: " + ex.getMessage()); }
            for (Item it : alone) split.add(new Stems.Job(it.file, it.stems.recipe));
            int n = go != 0 || cancel ? 0 : stems.run(split, o.skip);
            if (n >= 0 && go == 0) made.addAll(split);
            open[0] = work.isEmpty() ? alone.get(0).file.resolveSibling("Stems") : ok == 0 ? null : work.size() == 1 ? o.last : Exporter.folder(o, s);
            String m = o.written > 0 ? "Saved " + o.written + (o.written == 1 ? " file" : " files") : "";
            if (n > 0) m += (m.isEmpty() ? "Split " : " and split ") + n + (n == 1 ? " song" : " songs") + " into stems";
            m = m.isEmpty() ? bad > 0 || n < 0 ? "Nothing was saved." : "Nothing new to do: everything was already saved." : m + ".";
            return m + (bad == 0 ? "" : " " + bad + (bad == 1 ? " song" : " songs") + " failed (see the log).") + (n < 0 ? " Making stems failed (see the log)." : "");
        }, m -> { listStems(made); finished(m, open[0], all); });
    }

    /** Says what was done, and offers to go on with the new files. */
    void finished(String m, Path folder, List<Path> saved) {
        if (lesson != null) { lesson.saved(m); return; } // it says so itself
        Set<Path> have = new HashSet<>();
        files.items.forEach(i -> have.add(i.file));
        List<Path> fresh = saved.stream().distinct().filter(p -> !have.contains(p) && Files.isRegularFile(p)).toList();
        boolean always = listBox.isSelected(), ask = !always && !fresh.isEmpty();
        if (always && !fresh.isEmpty()) { add(fresh, false, false); m += "\n" + (fresh.size() == 1 ? "It is" : "They are") + " in Files on this " + Os.PC + " now."; }
        JCheckBox every = check("Always add what I save (you can change it at the bottom of the window)", false);
        Object text = !ask ? m : new Object[]{m, " ", "Do you want to go on working with " + (fresh.size() == 1 ? "it? It" : "them? They") + " can be added to Files on this " + Os.PC + ".", every};
        List<Object> o = new ArrayList<>();
        if (ask) o.add("Add to list");
        if (folder != null) o.add("Open folder");
        o.add("Close");
        int r = JOptionPane.showOptionDialog(frame, text, "Finished", JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null, o.toArray(), folder != null ? "Open folder" : o.get(0));
        Object did = r < 0 ? "Close" : o.get(r);
        if (ask && every.isSelected()) { listBox.setSelected(true); prefs.putBoolean("listSaved", true); }
        if (ask && (did.equals("Add to list") || every.isSelected())) add(fresh, false, true);
        if (did.equals("Open folder")) openFolder(folder);
    }

    /** Runs a job in the background with the progress bar and Cancel button. then gets its message if it wasn't stopped. */
    void task(Callable<String> job, Consumer<String> then) {
        setBusy(true);
        Thread t = new Thread(() -> {
            String r;
            boolean good = false;
            try { r = job.call(); good = true; } catch (InterruptedException e) { r = "Cancelled."; } catch (Exception e) { r = "Failed: " + (e.getMessage() == null ? e : e.getMessage()); }
            String end = r;
            boolean full = good;
            SwingUtilities.invokeLater(() -> {
                boolean stopped = cancel;
                setBusy(false);
                itemModel.refresh();
                if (chosen.stream().anyMatch(i -> i.detailed)) choose();
                progress.setIndeterminate(false); progress.setValue(full && !stopped ? 1000 : 0);
                progressLabel.setText(stopped ? "Cancelled." : end); log(stopped ? "Cancelled." : end);
                if (full && !stopped && then != null) then.accept(end);
            });
        }, "work");
        t.setDaemon(true);
        t.start();
    }

    public void status(String text, double f) {
        SwingUtilities.invokeLater(() -> {
            if (cancel) return;
            progressLabel.setText(text);
            progress.setIndeterminate(f < 0);
            if (f >= 0) progress.setValue((int) (f * 1000));
        });
    }

    public void log(String s) {
        SwingUtilities.invokeLater(() -> { log.append(s + "\n"); log.setCaretPosition(log.getDocument().getLength()); if (s.contains("FAILED") && !logPane.isVisible()) showLog(true); });
    }

    void chooseFolder() {
        List<Path> p = Picker.folders(frame, "Save to", outDir.getText().trim(), false);
        if (!p.isEmpty()) { outDir.setText(p.get(0).toString()); saveOptions(); }
    }

    void openFolder(Path p) {
        try { Files.createDirectories(p); Desktop.getDesktop().open(p.toFile()); } catch (Exception ex) { log("Couldn't open the folder: " + ex.getMessage()); }
    }

    // =========================================================================== engine

    void updateEngine() {
        boolean need = !Tools.missing().isEmpty();
        engineBtn.setText(need ? "Download engine" : "Update engine");
        engineBtn.setEnabled(!busy); setupBtn.setEnabled(!busy);
        engineBtn.setToolTipText(need ? "Missing: " + String.join(", ", Tools.missing()) + (Tools.find("ffmpeg") == null ? "" : ". Files work without it, links don't.") : "Get the latest yt-dlp. Do this when downloads start failing.");
    }

    /** Gets what is missing of these programs, or a newer yt-dlp if nothing is. */
    void installEngine(List<String> need) { installEngine(need, () -> { }); }

    /** And then goes on, if that worked. */
    void installEngine(List<String> need, Runnable then) {
        List<String> want = Tools.missing(need).isEmpty() ? List.of("yt-dlp") : Tools.missing(need);
        Map<String, String> what = Map.of("yt-dlp", "yt-dlp (about 23 MB)", "ffmpeg", "ffmpeg (about 200 MB)", "deno", "deno (about 42 MB)");
        String m = (need.size() == 1 ? "Mixcarver uses ffmpeg to read and write audio files.\n\n" : "") + "Download the latest official build from GitHub?\n\n  " + String.join("\n  ", want.stream().map(what::get).toList())
                + "\n\nEach file is checked against its published checksum.\nSaved in " + Tools.OWN;
        if (JOptionPane.showConfirmDialog(frame, m, "Engine", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        setBusy(true);
        cancelBtn.setEnabled(false);
        setupError = null;
        if (!Tools.missing().isEmpty() && current != null && current.items == null) setup();
        pool.submit(() -> {
            String end = need.size() == 1 ? "ffmpeg is ready." : "Engine is up to date.", bad = null;
            try { for (String n : want) { Tools.install(n, this::status); log("Installed " + n + "."); } prefs.putBoolean("gotEngine", true); }
            catch (Exception ex) { bad = ex.getMessage() == null ? ex.getClass().getSimpleName() + "." : ex.getMessage(); end = "Engine download failed: " + bad; }
            String e = end, why = bad;
            SwingUtilities.invokeLater(() -> {
                setupError = why;
                setBusy(false);
                progress.setIndeterminate(false); progress.setValue(0);
                progressLabel.setText(e); log(e);
                read(files.items.stream().filter(i -> !i.detailed && i.error == null).toList());
                if (current != null && current.items == null) showSource(current);
                else if (current == files) ready(files);
                if (why == null) then.run();
            });
        });
    }

    // =========================================================================== tables

    final class ItemModel extends AbstractTableModel {
        List<Item> all = List.of();  // the whole list
        List<Item> rows = List.of(); // what is shown of it
        List<String> words = List.of();
        final String[] cols = {"", "", "Title", "Length", ""};
        void set(List<Item> r) { all = r; rows = words.isEmpty() ? r : r.stream().filter(i -> Sift.has(i, words)).toList(); fireTableDataChanged(); }
        /** The same rows with new ones after them, so the selection stays. */
        void grow(List<Item> r) {
            int n = rows.size();
            List<Item> fresh = words.isEmpty() ? r : new ArrayList<>(rows);
            if (!words.isEmpty()) r.subList(all.size(), r.size()).stream().filter(i -> Sift.has(i, words)).forEach(fresh::add);
            all = r; rows = fresh;
            if (rows.size() > n) fireTableRowsInserted(n, rows.size() - 1);
        }
        /** Shows only the songs with these words in them. */
        void sift(List<String> w) { words = w; set(all); }
        /** Names that came in later may fit the words too. Nothing is taken away here, or a song would vanish while its title is being typed. */
        private void late() {
            if (words.isEmpty() || rows.size() == all.size()) return;
            Set<Item> now = Collections.newSetFromMap(new IdentityHashMap<>());
            now.addAll(rows);
            List<Item> more = all.stream().filter(i -> now.contains(i) || Sift.has(i, words)).toList();
            if (more.size() == rows.size()) return;
            List<Item> kept = Arrays.stream(items.getSelectedRows()).mapToObj(rows::get).toList();
            rows = more;
            fireTableDataChanged();
            for (Item i : kept) { int r = rows.indexOf(i); items.addRowSelectionInterval(r, r); }
            sifted();
        }
        void tick(java.util.function.Predicate<Item> p) { rows.forEach(i -> check(i, p.test(i))); refresh(); songModel.refresh(); showStems(); }
        void tickToo(List<Item> l) { l.forEach(i -> check(i, true)); refresh(); songModel.refresh(); showStems(); }
        void check(Item i, boolean on) {
            if (i.file == null) { i.checked = on; if (!on) { i.stems.on = false; if (cutting(i)) i.marks().forEach(m -> m.stems.on = false); } }
            else if (i.error == null) { i.checked = on; if (!on && cutting(i)) i.marks().forEach(m -> m.stems.on = false); } // whole files can be split without saving a copy
        }
        void refresh() { late(); if (!rows.isEmpty()) fireTableRowsUpdated(0, rows.size() - 1); }
        public int getRowCount() { return rows.size(); }
        public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public Class<?> getColumnClass(int c) { return c == 0 ? Boolean.class : String.class; }
        public Object getValueAt(int r, int c) {
            Item i = rows.get(r);
            return switch (c) {
                case 0 -> i.checked;
                case 1 -> i.file == null || i.detailed ? pictures.small(new Song(i, null)) : Pictures.NOTHING;
                case 2 -> new Grid.Two(i.title, under(i));
                case 4 -> tasting(i);
                default -> i.duration > 0 ? Exporter.hms(i.duration) : "";
            };
        }

        private String under(Item i) {
            if (i.error != null) return "Couldn't be read";
            if (i.file != null && !i.detailed) return "Reading…";
            long n = picks(i).stream().filter(p -> p.on).count();
            List<String> x = new ArrayList<>();
            if (all.size() > 1 && i.file == null) x.add(String.valueOf(i.index));
            if (i.locked) x.add("Can't be saved");
            if (i.preview) x.add("Preview only");
            if (current != null && current.mixed()) x.add(i.site().name());
            if (!i.artist.isBlank()) x.add(i.artist);
            if (cutting(i)) x.add(i.marks().size() + " tracks"); else if (!Tracklist.tag(i).isEmpty()) x.add(Tracklist.tag(i));
            if (n > 0) x.add(cutting(i) ? n + " into stems" : "stems");
            return x.isEmpty() ? " " : String.join("  ·  ", x);
        }
    }

    /** One row for each song in the selected entries: every track of a mix, or the song itself. */
    final class SongModel extends AbstractTableModel {
        final List<Song> rows = new ArrayList<>();
        final String[] cols = {"", "", "#", "Start", "Length", "Artist", "Title", "Stems"};

        void fill(List<Item> items) {
            rows.clear();
            for (Item i : items) if (i.file != null && !i.detailed) continue; else if (cutting(i)) i.marks().forEach(m -> rows.add(new Song(i, m))); else rows.add(new Song(i, null));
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
        @Override public boolean isCellEditable(int r, int c) { return rows.get(r).item().detailed && (c == 5 || c == 6) || c == 3 && rows.get(r).mark() != null; }
        public Object getValueAt(int r, int c) {
            Song s = rows.get(r);
            Mark m = s.mark();
            return switch (c) {
                case 0 -> ticked(s);
                case 1 -> pictures.small(s);
                case 2 -> m == null ? "" : String.valueOf(s.item().marks().indexOf(m) + 1);
                case 3 -> m != null ? Timestamps.show(m.start) : Tracklist.tag(s.item()).isEmpty() ? "" : Grid.LISTED;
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
    static final class FoundRenderer extends DefaultListCellRenderer {
        @Override public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean foc) {
            Found f = (Found) v;
            JPanel p = new JPanel(new BorderLayout());
            p.setBorder(new CompoundBorder(new MatteBorder(0, sel ? 4 : 0, 0, 0, ACCENT), new EmptyBorder(7, sel ? 8 : 12, 7, 8)));
            p.setBackground(sel ? SELECT : i % 2 == 0 ? CARD : STRIPE);
            JLabel n = label(f.title()), sub = muted(f.about());
            n.setFont(font(sel ? Font.BOLD : Font.PLAIN, 13)); sub.setFont(font(Font.PLAIN, 11));
            p.add(n, BorderLayout.CENTER); p.add(sub, BorderLayout.SOUTH);
            p.setToolTipText(f.title());
            return p;
        }
    }
    static final class SourceRenderer extends DefaultListCellRenderer {
        @Override public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean foc) {
            Source s = (Source) v;
            JPanel p = new JPanel(new BorderLayout());
            p.setBorder(new CompoundBorder(new MatteBorder(0, sel ? 4 : 0, 0, 0, ACCENT), new EmptyBorder(6, sel ? 8 : 12, 6, 8)));
            p.setBackground(sel ? SELECT : i % 2 == 0 ? CARD : STRIPE);
            boolean waiting = !s.loading && s.items == null && s.error == null && s.title.startsWith("Loading");
            JLabel n = label(waiting ? "Not loaded yet" : s.title);
            n.setFont(font(sel ? Font.BOLD : Font.PLAIN, 13));
            String kind = s.local ? "" : s.search ? "Search" : s.album ? "Album" : s.playlist && s.note == null ? "Playlist" : "Single";
            Site site = s.local ? null : s.site();
            if (!s.local && !site.youtube()) kind = site.name() + (s.items == null ? "" : site.station() ? s.playlist ? " show" : " episode" : s.album ? " album" : s.playlist ? " playlist" : " song");
            JLabel sub = muted(s.local ? s.items.size() + (s.items.size() == 1 ? " file" : " files") : s.loading ? "Loading…" : s.error != null ? "Couldn't load. Select to see why" : waiting ? "Needs the engine" : s.items == null ? kind : kind + " · " + (s.lists() ? s.found.size() : s.items.size()));
            sub.setFont(font(Font.PLAIN, 11));
            p.add(n, BorderLayout.CENTER); p.add(sub, BorderLayout.SOUTH);
            p.setToolTipText(s.title);
            return p;
        }
    }
}
