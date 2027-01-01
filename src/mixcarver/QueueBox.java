package mixcarver;

import mixcarver.Queue.*;

import java.awt.*;
import java.awt.event.*;
import java.io.IOException;
import java.nio.file.Paths;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.*;

/** The window with the songs that wait to be saved and split. It can stay open next to the main one. */
final class QueueBox extends JDialog {
    private final App app;
    private final Queue q;
    final Model model = new Model();
    final JTable table = new JTable(model);
    final JButton go = new Ui.MainButton("Start queue"), after = Ui.small("Stop after this song", Glyph.STOP, e -> soon()), remove = Ui.quiet("Remove", Glyph.BIN, e -> remove()),
            again = Ui.quiet("Try failed again", Glyph.REFRESH, e -> again()), clear = Ui.quiet("Clear finished", Glyph.CHECK, e -> clear()), folder = Ui.quiet("Open folder", Glyph.OPEN, e -> folder());
    final JLabel sum = Ui.muted(" "), why = Ui.muted(" ");
    private final javax.swing.Timer later;

    QueueBox(App app, Queue q) {
        super(app.frame, "Queue", false);
        this.app = app; this.q = q;
        go.setIcon(Ui.PLAY); go.setIconTextGap(9);
        go.addActionListener(e -> app.runQueue());
        after.setToolTipText("Finishes the song that is being saved, then stops. The rest stays in the queue");
        remove.setToolTipText("Take the selected songs out of the queue. Files that were already saved stay");
        Ui.style(table);
        table.setIntercellSpacing(new java.awt.Dimension(14, 0));
        table.setRowHeight(30);
        table.setAutoCreateRowSorter(false);
        Ui.width(table, 1, 230, 340); Ui.width(table, 3, 110, 150);
        table.getSelectionModel().addListSelectionListener(e -> buttons());
        table.registerKeyboardAction(e -> remove(), KeyStroke.getKeyStroke("DELETE"), JComponent.WHEN_FOCUSED);
        JPanel root = new JPanel(new BorderLayout(0, 10)), top = new JPanel(new BorderLayout(12, 0)), end = new JPanel(new BorderLayout(0, 8));
        root.setBackground(Ui.CARD); root.setBorder(new EmptyBorder(16, 16, 16, 16));
        for (JPanel p : List.of(top, end)) p.setOpaque(false);
        top.add(Ui.row(go, Box.createHorizontalStrut(4), after), BorderLayout.WEST); top.add(sum, BorderLayout.CENTER);
        why.setMinimumSize(new Dimension(10, 16));
        end.add(why, BorderLayout.NORTH); end.add(Ui.row(remove, again, clear, Box.createHorizontalGlue(), folder), BorderLayout.SOUTH);
        root.add(top, BorderLayout.NORTH); root.add(Ui.scroll(table), BorderLayout.CENTER); root.add(end, BorderLayout.SOUTH);
        Tips.explain(root);
        setContentPane(root);
        setSize(920, 520);
        setMinimumSize(new Dimension(640, 320));
        setLocationRelativeTo(app.frame);
        later = new javax.swing.Timer(120, e -> fill());
        later.setRepeats(false);
        fill();
    }

    /** Called from any thread whenever something changed. */
    void changed() { SwingUtilities.invokeLater(() -> { if (!later.isRunning()) later.start(); }); }

    void fill() {
        Set<Long> kept = new HashSet<>();
        for (Entry e : selected()) kept.add(e.id);
        List<Entry> now = q.all();
        boolean same = now.size() == model.rows.size();
        for (int i = 0; same && i < now.size(); i++) same = now.get(i).id == model.rows.get(i).id;
        model.rows = now;
        if (same) { if (!now.isEmpty()) model.fireTableRowsUpdated(0, now.size() - 1); }
        else {
            model.fireTableDataChanged();
            ListSelectionModel s = table.getSelectionModel();
            s.setValueIsAdjusting(true);
            for (int i = 0; i < now.size(); i++) if (kept.contains(now.get(i).id)) s.addSelectionInterval(i, i);
            s.setValueIsAdjusting(false);
        }
        int[] n = new int[State.values().length];
        for (Entry e : now) n[e.state.ordinal()]++;
        int open = n[State.WAITING.ordinal()] + n[State.SAVED.ordinal()], done = n[State.DONE.ordinal()], bad = n[State.FAILED.ordinal()];
        List<String> l = new ArrayList<>(List.of(open + " waiting"));
        if (done > 0) l.add(done + " finished");
        if (bad > 0) l.add(bad + " failed");
        sum.setText(now.isEmpty() ? "Tick songs in the main window and press \"Add to queue\"." : String.join("  ·  ", l));
        buttons();
    }

    void buttons() {
        boolean on = app.queueRun != null;
        List<Entry> l = selected();
        go.setText(on ? "Running…" : "Start queue");
        go.setEnabled(!app.busy() && q.open() > 0);
        after.setVisible(on); after.setEnabled(on && !app.queueRun.soon);
        after.setText(on && app.queueRun.soon ? "Stopping after this song…" : "Stop after this song");
        remove.setEnabled(l.stream().anyMatch(e -> !working(e)));
        again.setEnabled(model.rows.stream().anyMatch(e -> e.state == State.FAILED));
        clear.setEnabled(model.rows.stream().anyMatch(e -> e.state == State.DONE));
        folder.setEnabled(l.size() == 1);
        why.setText(l.size() == 1 && !l.get(0).why.isEmpty() ? l.get(0).why : l.size() == 1 ? "Goes to " + l.get(0).dir : "The queue is kept when the app closes or the power goes. Changing a song in the list doesn't change it here.");
        why.setToolTipText(l.size() == 1 && !l.get(0).why.isEmpty() ? l.get(0).why : null);
    }

    private boolean working(Entry e) { return app.queueRun != null && app.queueRun.now.contains(e.id); }
    private List<Entry> selected() { return Arrays.stream(table.getSelectedRows()).filter(r -> r < model.rows.size()).mapToObj(r -> model.rows.get(r)).toList(); }

    private void soon() { if (app.queueRun != null) app.queueRun.soon = true; buttons(); }
    private void remove() { act(() -> q.remove(selected().stream().filter(e -> !working(e)).toList())); }
    private void again() { act(() -> q.retry(q.all())); }
    private void clear() { act(() -> q.remove(q.all().stream().filter(e -> e.state == State.DONE).toList())); }
    private void folder() { Entry e = selected().get(0); app.openFolder(e.files.isEmpty() ? Paths.get(e.dir) : e.files.get(0).file().getParent()); }

    private interface Act { void run() throws IOException; }
    private void act(Act a) { try { a.run(); } catch (IOException ex) { app.log("Couldn't write the queue: " + ex.getMessage()); why.setText("Couldn't write the queue: " + ex.getMessage()); return; } fill(); app.queueChanged(); }

    final class Model extends AbstractTableModel {
        List<Entry> rows = List.of();
        private final String[] cols = {"Song", "What", "Save to", "State"};
        public int getRowCount() { return rows.size(); }
        public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        public Object getValueAt(int r, int c) {
            Entry e = rows.get(r);
            return switch (c) {
                case 0 -> e.name;
                case 1 -> e.what;
                case 2 -> e.dir;
                default -> working(e) ? "Working…" : switch (e.state) { case WAITING -> "Waiting"; case SAVED -> "Stems to do"; case DONE -> "Finished"; case FAILED -> "Failed"; };
            };
        }
    }
}
