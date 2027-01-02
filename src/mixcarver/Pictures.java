package mixcarver;

import mixcarver.Model.*;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.*;
import java.util.prefs.Preferences;

/** Small pictures for the tables, looked up and scaled in the background, and the window that shows one large. */
final class Pictures {
    /** A song in a table: a whole file, or a track of a mix. */
    record Song(Item item, Mark mark) {
        Cover cover() { return mark == null ? item.cover : mark.cover; }
        String name() { String a = Cover.artist(item, mark), t = Cover.title(item, mark); return a.isBlank() ? t : a + "  –  " + t; }
    }

    static final int SMALL = 36;
    private final ExecutorService pool = Executors.newFixedThreadPool(4, r -> { Thread t = new Thread(r, "pictures"); t.setDaemon(true); return t; });
    private final Map<byte[], Icon> icons = Collections.synchronizedMap(new ById());
    private final Supplier<Cover.Mode> mode;
    private final BooleanSupplier square;
    private final Runnable repaint;
    private final Consumer<String> log;
    private final Preferences prefs;

    /** Identity keys, so that comparing pictures never reads them. */
    private static final class ById extends IdentityHashMap<byte[], Icon> { }

    Pictures(Supplier<Cover.Mode> mode, BooleanSupplier square, Runnable repaint, Consumer<String> log, Preferences prefs) { this.mode = mode; this.square = square; this.repaint = repaint; this.log = log; this.prefs = prefs; }

    void forget() { icons.clear(); }

    /** The small picture for a row. Starts whatever is still missing and repaints when it is there. */
    Icon small(Song s) {
        Cover c = s.cover();
        Cover.Mode m = mode.get();
        if (!c.searching && c.missing(s.item, s.mark, m)) {
            c.searching = true;
            pool.submit(() -> { try { c.find(s.item, s.mark, m); } finally { c.searching = false; later(); } });
        }
        Item it = s.item;
        if (it.file == null && m != Cover.Mode.NONE && it.thumb == null && !it.thumbAsked) {
            it.thumbAsked = true;
            pool.submit(() -> { try { it.thumb = YouTube.small(it); later(); } catch (InterruptedException ignored) { } });
        }
        byte[] b = c.image(s.item, s.mark, m, false);
        if (b == null) return NOTHING;
        Icon i = icons.get(b);
        if (i == null) {
            icons.put(b, NOTHING);
            pool.submit(() -> { BufferedImage x = scaled(b, SMALL * 3, true); if (x != null) icons.put(b, new ImageIcon(new Ui.Sharp(SMALL, n -> fit(x, n)))); later(); });
            return NOTHING;
        }
        return i;
    }

    /** Looks up every picture still missing. progress gets the counts a few times a second, the last time with finished set. */
    void all(List<Song> songs, Progress progress) {
        List<Song> todo = songs.stream().filter(s -> s.cover().online(s.item, s.mark, mode.get())).toList();
        todo.forEach(this::small);
        javax.swing.Timer t = new javax.swing.Timer(250, null);
        t.addActionListener(e -> {
            Cover.Mode m = mode.get();
            long left = todo.stream().filter(s -> s.cover().searching || s.cover().missing(s.item, s.mark, m)).count();
            long found = todo.stream().filter(s -> s.cover().found()).count();
            boolean idle = todo.stream().noneMatch(s -> s.cover().searching);
            if (left == 0 || idle) t.stop(); // idle with some left: the cover setting was changed meanwhile
            progress.at(left == 0 || idle, todo.size() - (int) left, todo.size(), (int) found);
        });
        t.start();
    }

    interface Progress { void at(boolean finished, int done, int all, int found); }

    private void later() { SwingUtilities.invokeLater(() -> { repaint.run(); if (large != null && large.isVisible()) large.refresh(); }); }

    /** Halving step by step keeps a big picture sharp when it is made small. */
    static BufferedImage scaled(byte[] raw, int size, boolean square) {
        try {
            BufferedImage b = ImageIO.read(new ByteArrayInputStream(raw));
            if (b == null) return null;
            if (square) { int s = Math.min(b.getWidth(), b.getHeight()); b = b.getSubimage((b.getWidth() - s) / 2, (b.getHeight() - s) / 2, s, s); }
            return fit(b, size);
        } catch (IOException | RuntimeException e) { return null; }
    }

    /** Makes the longest side this many pixels. */
    static BufferedImage fit(BufferedImage b, int size) {
        double k = Math.min(1.0 * size / b.getWidth(), 1.0 * size / b.getHeight());
        int w = Math.max(1, (int) Math.round(b.getWidth() * k)), h = Math.max(1, (int) Math.round(b.getHeight() * k));
        while (true) {
            int nw = Math.max(w, b.getWidth() / 2), nh = Math.max(h, b.getHeight() / 2);
            if (k >= 1) { nw = w; nh = h; }
            BufferedImage d = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = d.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(b, 0, 0, nw, nh, null);
            g.dispose();
            b = d;
            if (nw == w && nh == h) return b;
        }
    }

    /** Stands in for a missing picture: a soft square with a note. */
    static final Icon NOTHING = new Icon() {
        public int getIconWidth() { return SMALL; }
        public int getIconHeight() { return SMALL; }
        public void paintIcon(Component c, Graphics g0, int x, int y) {
            Graphics2D g = Ui.smooth(g0.create());
            g.setColor(new Theme.Shade(0xE9EAF0, 0x2E303B)); g.fillRoundRect(x, y, SMALL, SMALL, 8, 8);
            g.setColor(new Theme.Shade(0xA9ABBA, 0x6B6E80));
            g.setStroke(new BasicStroke(2f));
            g.fillOval(x + 11, y + 22, 8, 6); g.drawLine(x + 18, y + 25, x + 18, y + 9); g.drawLine(x + 18, y + 9, x + 24, y + 13);
            g.dispose();
        }
    };

    // ------------------------------------------------------------------ choosing

    /** The choices for a song. page opens where it comes from, and is null for a file. full looks for the whole song elsewhere, and is null if this is it. */
    JPopupMenu menu(Song s, Frame frame, Runnable page, Runnable full) {
        JPopupMenu m = new Theme.Menu();
        if (page != null) { m.add(Ui.menu("Open source page", page)); if (full != null) m.add(Ui.menu("Find full song", full)); m.addSeparator(); }
        m.add(Ui.menu("View larger", () -> open(s, frame, null)));
        m.addSeparator();
        m.add(Ui.menu("Choose image file…", () -> choose(s, frame)));
        m.add(Ui.menu("Search Deezer", () -> search(s)));
        m.add(Ui.menu(s.mark == null ? "Use the original picture" : "Use the picture of the mix", () -> own(s)));
        return m;
    }

    private void done(Song s) { s.item.edited = true; later(); }
    void search(Song s) { s.cover().again(s.item, s.mark); done(s); small(s); }
    void own(Song s) { s.cover().pick = Cover.Pick.FILE; done(s); }

    void choose(Song s, Component parent) {
        List<Path> p = Picker.files(parent, "Choose a picture", prefs.get("imgDir", s.item.file != null ? s.item.file.getParent().toString() : System.getProperty("user.home")), false, "Images", List.of("jpg", "jpeg", "png", "gif", "bmp"));
        if (p.isEmpty()) return;
        prefs.put("imgDir", p.get(0).getParent().toString());
        try {
            byte[] b = Exporter.jpeg(Files.readAllBytes(p.get(0)), false);
            if (b == null) { log.accept("That image can't be read: " + p.get(0)); return; }
            s.cover().custom = b; s.cover().pick = Cover.Pick.CUSTOM;
            done(s);
        } catch (IOException ex) { log.accept("Couldn't read the image: " + ex.getMessage()); }
    }

    // ------------------------------------------------------------------ large

    Large large;

    /** step moves to another song (-1 or 1) and returns it, or null at the end of the list. */
    void open(Song s, Frame frame, IntFunction<Song> step) {
        if (large == null) large = new Large(frame);
        large.step = step;
        large.show(s);
    }

    final class Large extends JDialog {
        Song song;
        IntFunction<Song> step;
        final JLabel image = new JLabel("", SwingConstants.CENTER), caption = new JLabel(" "), source = Ui.muted(" ");
        private byte[] shown;
        private boolean wasSquare;

        Large(Frame frame) {
            super(frame, "Cover", false);
            JPanel p = new JPanel(new BorderLayout(0, 10));
            p.setBackground(Ui.CARD);
            p.setBorder(new EmptyBorder(14, 14, 12, 14));
            image.setPreferredSize(new Dimension(500, 500));
            image.setOpaque(true); image.setBackground(Ui.BG); image.setForeground(Ui.MUTED); image.setFont(Ui.font(Font.PLAIN, 13));
            caption.setFont(Ui.font(Font.BOLD, 15)); caption.setForeground(Ui.NAVY);
            caption.setPreferredSize(new Dimension(500, 22)); source.setPreferredSize(new Dimension(500, 34));
            JPanel text = new JPanel(new BorderLayout(0, 2)), south = new JPanel(new BorderLayout(0, 10));
            text.setOpaque(false); south.setOpaque(false);
            text.add(caption, BorderLayout.NORTH); text.add(source, BorderLayout.CENTER);
            south.add(text, BorderLayout.NORTH);
            south.add(Ui.row(Ui.small("Choose image file…", Glyph.PICTURE, e -> choose(song, this)), Ui.small("Search Deezer", Glyph.SEARCH, e -> search(song)), Ui.quiet("Use original", Glyph.BACK, e -> own(song)),
                    Box.createHorizontalGlue(), Ui.quiet("Close", null, e -> setVisible(false))), BorderLayout.SOUTH);
            p.add(image, BorderLayout.CENTER); p.add(south, BorderLayout.SOUTH);
            setContentPane(p);
            key("ESCAPE", () -> setVisible(false)); key("UP", () -> move(-1)); key("DOWN", () -> move(1));
            pack();
            setResizable(false);
            setLocationRelativeTo(frame);
        }

        private void key(String k, Runnable r) { getRootPane().registerKeyboardAction(e -> r.run(), KeyStroke.getKeyStroke(k), JComponent.WHEN_IN_FOCUSED_WINDOW); }
        private void move(int d) { Song s = step == null ? null : step.apply(d); if (s != null) show(s); }

        void show(Song s) { song = s; shown = null; refresh(); setVisible(true); }

        void refresh() {
            Cover.Mode m = mode.get();
            small(song);
            Item it = song.item;
            if (it.file == null && m != Cover.Mode.NONE && it.art == null && !it.artAsked) { it.artAsked = true; pool.submit(() -> { try { YouTube.art(it); later(); } catch (InterruptedException ignored) { } }); }
            byte[] b = song.cover().image(it, song.mark, m, true);
            caption.setText(song.name());
            source.setText(Ui.html(song.cover().source(song.item, song.mark, m)));
            image.setText(b != null ? "" : song.cover().missing(song.item, song.mark, m) ? "Searching…" : "No picture");
            boolean square = Pictures.this.square.getAsBoolean() && Exporter.crops(it, b);
            if (b == shown && b != null && square == wasSquare) return;
            shown = b; wasSquare = square;
            BufferedImage x = b == null ? null : scaled(b, 1500, square);
            image.setIcon(x == null ? null : new ImageIcon(new Ui.Sharp(500, n -> fit(x, n))));
        }
    }
}
