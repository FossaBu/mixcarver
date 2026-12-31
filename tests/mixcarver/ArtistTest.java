package mixcarver;

import mixcarver.Model.*;
import java.awt.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.swing.*;

/** Which artist tracks start with, and one artist for many of them. Arguments: a sound file and a folder for pictures. */
public final class ArtistTest {
    static int wrong;
    static void check(String what, boolean ok, Object info) { System.out.println((ok ? "ok    " : "WRONG ") + what + (ok ? "" : ": " + info)); if (!ok) wrong++; }
    static Item page(String title, String channel, String text, String more) throws Exception {
        Item i = new Item(); i.id = "x"; i.duration = 4490;
        YouTube.details(i, Json.parse("{\"title\":" + Json.write(title) + ",\"channel\":" + Json.write(channel) + ",\"duration\":4490,\"description\":" + Json.write(text) + more + "}")); return i;
    }
    static String artists(Item i) { return String.join("|", i.marks().stream().map(m -> m.artist).toList()); }
    static Artists open() { for (Window w : Window.getWindows()) if (w.isShowing() && w instanceof JDialog d) { Artists a = in(d); if (a != null) return a; } return null; }
    static Artists in(Container c) { for (Component x : c.getComponents()) { if (x instanceof Artists a) return a; if (x instanceof Container k) { Artists a = in(k); if (a != null) return a; } } return null; }
    /** Presses a button, does something in the question, and answers it. */
    static void ask(JButton b, java.util.function.Consumer<Artists> then, String pic, boolean yes) throws Exception {
        SwingUtilities.invokeLater(b::doClick); LinksTest.until(() -> open() != null); Thread.sleep(200);
        LinksTest.ui(() -> then.accept(open())); if (pic != null) LinksTest.shot(SwingUtilities.getRootPane(open()), pic);
        LinksTest.ui(() -> ((JOptionPane) SwingUtilities.getAncestorOfClass(JOptionPane.class, open())).setValue(yes ? JOptionPane.OK_OPTION : JOptionPane.CANCEL_OPTION)); LinksTest.until(() -> open() == null); Thread.sleep(100);
    }

    public static void main(String[] a) throws Exception {
        String list = "Tracklist\n0:00 Xtal\n4:53 Tha\n14:01 Pulsewidth\n17:49 Ageispolis";
        Item i = page("Aphex Twin - Selected Ambient Works 85-92", "Hi, I'm Ben.", list, "");
        check("the artist in the title, not the uploader", artists(i).equals("Aphex Twin|Aphex Twin|Aphex Twin|Aphex Twin"), artists(i));
        check("the uploader without one", artists(page("Summer mix", "DJ Host", list, "")).startsWith("DJ Host|"), "");
        check("names in the list win", artists(page("Host - Mix", "Up", "0:00 A - One\n5:00 B - Two\n9:00 Three", "")).equals("A|B|Host"), "");
        check("chapters too", artists(page("Aphex Twin - Album", "Ben", "", ",\"chapters\":[{\"start_time\":0,\"title\":\"One\"},{\"start_time\":300,\"title\":\"Two\"}]")).equals("Aphex Twin|Aphex Twin"), "");
        check("the credit still names the uploader's page", Credit.of(Map.of(), i.channel, i.rawTitle, 0, 5).from().contains("Ben"), "");

        LinksTest.ui(() -> { Theme.start(); Theme.set(true); LinksTest.app = new App(); LinksTest.app.start(List.of()); }); App app = LinksTest.app;
        LinksTest.ui(() -> app.add(List.of(Path.of(a[0])))); LinksTest.until(() -> app.files.items.size() == 1 && app.files.items.get(0).detailed); Item f = app.files.items.get(0);
        LinksTest.ui(() -> { f.artist = "Aphex Twin"; f.edited = false; List<Mark> m = new ArrayList<>(); for (int k = 0; k < 5; k++) m.add(new Mark(k * 9, k == 0 ? "Aphex Twin" : k == 4 ? "Guest" : "Hi, I'm Ben.", "Track " + (k + 1))); app.items.setRowSelectionInterval(0, 0); app.setMarks(f, m, "Description"); app.frame.setSize(app.frame.getMinimumSize()); app.frame.validate(); });
        LinksTest.until(() -> app.songModel.rows.size() == 5); Thread.sleep(300); LinksTest.shot(app.frame.getContentPane(), a[1] + "/app.png");
        ask(app.artistBtn, q -> { check("suggests the artist", q.name.getText().equals("Aphex Twin") && q.all.isSelected() && q.same.isVisible(), q.name.getText()); q.same.setSelected(true); }, a[1] + "/ask.png", true);
        check("only those by one artist", artists(f).equals("Aphex Twin|Aphex Twin|Aphex Twin|Aphex Twin|Guest") && f.edited, artists(f));
        LinksTest.ui(() -> app.songs.setRowSelectionInterval(1, 2)); ask(app.artistBtn, q -> { check("the selected ones first", q.chosen.isSelected(), ""); q.name.setText(" Me "); }, null, true);
        check("only the selected", artists(f).equals("Aphex Twin|Me|Me|Aphex Twin|Guest"), artists(f));
        ask(app.artistBtn, q -> { q.all.setSelected(true); q.name.setText("No"); }, null, false); ask(app.artistBtn, q -> { q.all.setSelected(true); q.name.setText("  "); }, null, true);
        check("cancelled or empty changes nothing", artists(f).equals("Aphex Twin|Me|Me|Aphex Twin|Guest"), artists(f));

        Cutter[] c = {null}; List<Mark>[] got = new List[1]; LinksTest.ui(() -> c[0] = new Cutter(app.frame, f, f.file, f.marks())); SwingUtilities.invokeLater(() -> got[0] = c[0].ask()); Thread.sleep(1200);
        LinksTest.ui(() -> { c[0].setSize(c[0].getMinimumSize()); c[0].validate(); }); Thread.sleep(200); LinksTest.shot(c[0].getRootPane(), a[1] + "/cutter.png");
        ask(c[0].artistBtn, q -> { q.all.setSelected(true); q.name.setText("Everyone"); }, null, true);
        LinksTest.ui(() -> { check("all, in Listen and cut", c[0].rows.stream().allMatch(r -> r.artist.equals("Everyone")), ""); c[0].accept(); }); Thread.sleep(300);
        check("and kept", got[0].stream().allMatch(m -> m.artist.equals("Everyone")), "");
        app.prefs.removeNode(); System.out.println(wrong == 0 ? "ALL FINE" : wrong + " WRONG"); System.exit(wrong);
    }
}
