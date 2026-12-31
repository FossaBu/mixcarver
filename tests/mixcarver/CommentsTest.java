package mixcarver;

import mixcarver.Model.*;
import java.awt.event.MouseEvent;
import java.nio.file.*;
import java.util.*;

/** Comments about moments in a song. Arguments: a sound file and a folder for pictures; add "live" to read real pages. */
public final class CommentsTest {
    static int wrong;
    static void check(String what, boolean ok) { System.out.println((ok ? "ok    " : "WRONG ") + what); if (!ok) wrong++; }
    static Map<String, Object> c(String text, Object at) { Map<String, Object> m = new HashMap<>(); m.put("text", text); m.put("author", "Somebody"); if (at != null) m.put("start_time", at); return m; }

    static void at(java.awt.Component c, int x, int what) { c.dispatchEvent(new MouseEvent(c, what, System.currentTimeMillis(), 0, x, 40, 0, false)); }

    public static void main(String[] a) throws Exception {
        List<Comments.Note> l = Comments.from(List.of(c("What a drop", 481.015), c("@someone: track id?", 12.5), c("What a drop", 481.4), c("23:39 when he bumps the set", null), c("1:02:03 wow", null),
                c("1:10 A\n1:30 B\n6:15 C", null), c("no time here", null), c("from 0:00 on", null), c("late", 9999.0), c("23:30-23:50 legendary", null), c("  ", 3.0), c("<b>x</b> & " + "y".repeat(400), 5.0)), 4000);
        l.forEach(n -> System.out.println("      " + n));
        check("times", l.stream().map(n -> (int) n.at()).toList().equals(List.of(5, 12, 481, 1410, 1419, 3723)));
        check("no names", l.get(1).text().equals("track id?") && l.toString().indexOf("Somebody") < 0);
        check("long ones are shortened", l.get(0).text().length() <= Comments.LONG + 1);
        check("closest first", Comments.near(l, 1418, 20).get(0).at() == 1419 && Comments.near(l, 1418, 20).size() == 2 && Comments.near(l, 2500, 20).isEmpty());

        Item it = new Item(Path.of(a[0])); it.duration = 1391; it.artist = "Host"; it.detailed = true;
        check("a file has none", !Comments.can(it));
        List<Mark> marks = List.of(new Mark(0, "A", "One"), new Mark(481, "B", "Two"));
        LinksTest.ui(() -> { Theme.start(); LinksTest.app = new App(); LinksTest.app.start(List.of()); });
        for (boolean dark : new boolean[]{true, false}) {
            Cutter[] c = {null};
            LinksTest.ui(() -> { Theme.set(dark); c[0] = new Cutter(LinksTest.app.frame, it, it.file, marks); });
            javax.swing.SwingUtilities.invokeLater(() -> c[0].ask()); Thread.sleep(1500);
            LinksTest.ui(() -> {
                check("hidden without any", !c[0].chatBox.isVisible());
                List<Comments.Note> x = new ArrayList<>(l); Random r = new Random(3); for (int i = 0; i < 60; i++) x.add(new Comments.Note(r.nextDouble() * 1391, i % 2 == 0 ? "Nice " + i : "This is the part where the crowd goes completely wild, and it still gives me chills every single time " + i)); x.sort(Comparator.comparingDouble(Comments.Note::at)); x.removeIf(n -> n.at() > 1391);
                c[0].chat(x);
                int at = c[0].whole.x(481.015);
                at(c[0].whole, at + 8, MouseEvent.MOUSE_MOVED);
                String tip = c[0].said();
                check("at once, and near the dot: " + tip, tip != null && tip.contains("What a drop") && tip.contains("8:01") && c[0].whole.getToolTipText(new MouseEvent(c[0].whole, 0, 0, 0, at, 40, 0, false)) == null);
                at(c[0].whole, at, MouseEvent.MOUSE_EXITED); check("gone again", c[0].said() == null);
                at(c[0].close, at, MouseEvent.MOUSE_MOVED); check("not on the lower picture", c[0].said() == null);
                at(c[0].whole, at, MouseEvent.MOUSE_MOVED);
                check("never a cut", c[0].rows.size() == 2);
            });
            Thread.sleep(200);
            LinksTest.shot(c[0].getRootPane(), a[1] + "/chat-" + dark + ".png");
            LinksTest.ui(() -> { at(c[0].whole, c[0].whole.x(481), MouseEvent.MOUSE_MOVED); c[0].chatBox.doClick(); check("can be hidden", c[0].said() == null);
                at(c[0].whole, c[0].whole.x(481), MouseEvent.MOUSE_MOVED); check("and stay hidden", c[0].said() == null); c[0].chatBox.doClick();c[0].cancel(); });
        }
        if (a.length > 2) for (String u : List.of("https://soundcloud.com/kerri-chandler/boiler-room-mix")) {
            Source s = YouTube.source(u); YouTube.load(s); Item i = s.items.get(0);
            long t = System.nanoTime();
            List<Comments.Note> got = Comments.read(i, () -> false);
            System.out.println("      " + i.rawTitle + ": " + got.size() + " in " + (System.nanoTime() - t) / 1_000_000 + " ms"); got.stream().limit(6).forEach(n -> System.out.println("        " + n));
            check("live, in order, within the song", got.size() > 5 && got.get(0).at() <= got.get(got.size() - 1).at() && got.get(got.size() - 1).at() <= i.duration && Comments.read(i, () -> true) == got);
        }
        if (a.length > 2) {
            Source s = YouTube.source("boiler room dj set 1 hour", false, List.of(Search.In.YOUTUBE)); YouTube.load(s);
            Item i = s.items.get(0); List<Comments.Note> got = Comments.read(i, () -> false);
            System.out.println("      " + i.rawTitle + ": " + got.size()); got.stream().limit(6).forEach(n -> System.out.println("        " + n));
            check("live, YouTube", !got.isEmpty());
        }
        LinksTest.app.prefs.removeNode();
        System.out.println(wrong == 0 ? "ALL FINE" : wrong + " WRONG");
        System.exit(wrong);
    }
}
