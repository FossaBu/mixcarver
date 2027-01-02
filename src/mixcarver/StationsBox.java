package mixcarver;

import mixcarver.Plugins.Show;

import java.awt.*;
import java.awt.event.*;
import java.text.Normalizer;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.event.*;

/** All shows of all stations in one list. Every station is read by itself, so the list grows as they answer. */
final class StationsBox extends JDialog {
    private static final long WEEK = 7 * 86400_000L;

    /** What is known about one station. */
    private static final class State { List<Show> shows = List.of(); boolean loading; String why; volatile boolean stop; }
    record Row(Plugin from, Show show) { }

    private final App app;
    private final Map<String, State> states = new LinkedHashMap<>();
    private List<Plugin> stations = List.of();
    final JTextField filter = Ui.field("Find a show", "Find");
    final JComboBox<String> which = new JComboBox<>();
    final DefaultListModel<Row> model = new DefaultListModel<>();
    final JList<Row> list = new JList<>(model);
    final JLabel status = Ui.status(" ");
    final JButton open = new Ui.MainButton("Open show"), again = Ui.quiet("Refresh", Glyph.REFRESH, e -> refresh());
    private boolean filling;

    StationsBox(App app) {
        super(app.frame, "Stations", false);
        this.app = app;
        JPanel root = new JPanel(new BorderLayout(0, 10)), top = new JPanel(new BorderLayout(8, 0)), end = new JPanel(new BorderLayout(0, 8));
        root.setBackground(Ui.CARD); root.setBorder(new EmptyBorder(16, 16, 14, 16));
        for (JPanel p : List.of(top, end)) p.setOpaque(false);
        top.add(filter, BorderLayout.CENTER); top.add(which, BorderLayout.EAST);
        which.setFont(Ui.font(Font.PLAIN, 13));
        which.addActionListener(e -> { if (!filling) sift(); });
        filter.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { sift(); }
            public void removeUpdate(DocumentEvent e) { sift(); }
            public void changedUpdate(DocumentEvent e) { }
        });
        filter.addActionListener(e -> go());
        filter.addKeyListener(new KeyAdapter() { @Override public void keyPressed(KeyEvent e) {
            int d = e.getKeyCode() == KeyEvent.VK_DOWN ? 1 : e.getKeyCode() == KeyEvent.VK_UP ? -1 : 0, n = list.getSelectedIndex() + d;
            if (d != 0 && n >= 0 && n < model.size()) { list.setSelectedIndex(n); list.ensureIndexIsVisible(n); }
        } });
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Look());
        list.setFixedCellWidth(100); list.setFixedCellHeight(44);
        list.addListSelectionListener(e -> open.setEnabled(list.getSelectedValue() != null));
        list.addMouseListener(new MouseAdapter() { @Override public void mouseClicked(MouseEvent e) { if (e.getClickCount() == 2) go(); } });
        list.registerKeyboardAction(e -> go(), KeyStroke.getKeyStroke("ENTER"), JComponent.WHEN_FOCUSED);
        open.addActionListener(e -> go());
        open.setEnabled(false);
        open.setToolTipText("Puts the show on the list with its past episodes");
        again.setToolTipText("Asks the stations for their shows again. That happens by itself once a week");
        status.setMinimumSize(new Dimension(10, 16));
        end.add(status, BorderLayout.NORTH);
        end.add(Ui.row(open, Box.createHorizontalGlue(), again), BorderLayout.SOUTH);
        root.add(top, BorderLayout.NORTH); root.add(Ui.scroll(list), BorderLayout.CENTER); root.add(end, BorderLayout.SOUTH);
        getRootPane().registerKeyboardAction(e -> setVisible(false), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        Tips.explain(root);
        setContentPane(root);
        setSize(560, 620);
        setMinimumSize(new Dimension(420, 340));
        setLocationRelativeTo(app.frame);
        changed();
    }

    /** Plugins were added, removed or switched. */
    void changed() {
        List<Plugin> now = Plugins.stations();
        Map<String, Plugin> had = new HashMap<>();
        for (Plugin p : stations) had.put(p.id, p);
        for (Plugin p : stations) if (!now.contains(p)) { State s = states.remove(p.id); if (s != null) s.stop = true; }
        stations = now;
        String keep = (String) which.getSelectedItem();
        filling = true;
        which.removeAllItems();
        which.addItem("All stations");
        for (Plugin p : now) which.addItem(p.name);
        which.setSelectedItem(keep == null ? "All stations" : keep);
        if (which.getSelectedIndex() < 0) which.setSelectedIndex(0);
        which.setVisible(now.size() > 1);
        filling = false;
        for (Plugin p : now) if (!states.containsKey(p.id)) {
            State s = new State();
            states.put(p.id, s);
            Plugins.Shows kept = Plugins.kept(p);
            if (kept != null) s.shows = kept.list();
            if (kept == null || System.currentTimeMillis() - kept.when() > WEEK) load(p, s);
        }
        sift();
    }

    private void refresh() { for (Plugin p : stations) { State s = states.get(p.id); if (!s.loading && shown(p)) load(p, s); } sift(); }

    private void load(Plugin p, State s) {
        s.loading = true; s.why = null;
        Plugins.POOL.submit(() -> {
            List<Show> got = null;
            String why = null;
            try {
                got = Plugins.shows(p, l -> SwingUtilities.invokeLater(() -> { if (s.loading && l.size() > s.shows.size()) { s.shows = l; sift(); } }), () -> s.stop).list();
            } catch (Trouble e) { why = e.why; } catch (InterruptedException e) { return; } catch (Throwable e) { why = String.valueOf(e.getMessage()); }
            List<Show> l = got;
            String w = why;
            SwingUtilities.invokeLater(() -> {
                if (s.stop) return;
                s.loading = false; s.why = w;
                if (l != null) s.shows = l; else app.log("Couldn't read the shows of " + p.name + ": " + w);
                sift();
            });
        });
    }

    private boolean shown(Plugin p) { return which.getSelectedIndex() <= 0 || stations.size() < 2 || p == stations.get(which.getSelectedIndex() - 1); }

    private static String plain(String s) { return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT); }

    /** Shows what fits the words in the box, and keeps the selection where it can. */
    private void sift() {
        Row had = list.getSelectedValue();
        String[] words = plain(filter.getText()).trim().split("\\s+");
        List<Row> rows = new ArrayList<>();
        for (Plugin p : stations) if (shown(p)) for (Show s : states.get(p.id).shows) {
            String in = plain(s.name() + " " + s.about() + " " + p.name);
            if (Arrays.stream(words).allMatch(in::contains)) rows.add(new Row(p, s));
        }
        rows.sort(Comparator.comparing((Row r) -> r.show.name(), String.CASE_INSENSITIVE_ORDER).thenComparing(r -> r.from.name));
        boolean same = rows.size() == model.size();
        for (int i = 0; same && i < rows.size(); i++) same = rows.get(i).equals(model.get(i));
        if (!same) {
            model.clear();
            model.addAll(rows);
            int at = had == null ? -1 : rows.indexOf(had);
            if (at < 0 && !filter.getText().isBlank() && !rows.isEmpty()) at = 0;
            if (at >= 0) { list.setSelectedIndex(at); list.ensureIndexIsVisible(at); }
        }
        List<String> busy = new ArrayList<>(), bad = new ArrayList<>();
        for (Plugin p : stations) if (shown(p)) { State s = states.get(p.id); if (s.loading) busy.add(p.name); else if (s.why != null) bad.add(stations.size() == 1 ? s.why : p.name + ": " + s.why); }
        status.setText(stations.isEmpty() ? "No station is switched on. See Plugins at the top right of the main window."
                : (rows.size() + (rows.size() == 1 ? " show" : " shows")) + (busy.isEmpty() ? "" : " · Asking " + String.join(", ", busy) + "…") + (bad.isEmpty() ? "" : " · " + String.join(" ", bad)));
        again.setEnabled(stations.stream().anyMatch(p -> shown(p) && !states.get(p.id).loading));
        open.setEnabled(list.getSelectedValue() != null);
    }

    private void go() {
        Row r = list.getSelectedValue();
        if (r != null) app.openShow(r.show);
    }

    private final class Look implements ListCellRenderer<Row> {
        public Component getListCellRendererComponent(JList<? extends Row> l, Row r, int i, boolean sel, boolean foc) {
            JPanel p = new JPanel(new BorderLayout());
            p.setBorder(new CompoundBorder(new MatteBorder(0, sel ? 4 : 0, 0, 0, Ui.ACCENT), new EmptyBorder(4, sel ? 8 : 12, 4, 8)));
            p.setBackground(sel ? Ui.SELECT : i % 2 == 0 ? Ui.CARD : Ui.STRIPE);
            JLabel n = Ui.label(r.show.name());
            n.setFont(Ui.font(sel ? Font.BOLD : Font.PLAIN, 13));
            String about = r.show.about();
            JLabel sub = Ui.muted(stations.size() < 2 ? about : r.from.name + (about.isEmpty() ? "" : " · " + about));
            sub.setFont(Ui.font(Font.PLAIN, 11));
            p.add(n, BorderLayout.CENTER); if (!sub.getText().isEmpty()) p.add(sub, BorderLayout.SOUTH);
            return p;
        }
    }
}
