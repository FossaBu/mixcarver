package mixcarver;

import mixcarver.Model.*;
import java.util.*;

/** "Find full song", for songs that SoundCloud gives only a part of. Needs the internet. Arguments: a folder for pictures, dark or light. */
public final class FullTest {
    static int wrong;
    static void check(String what, boolean ok) { System.out.println((ok ? "ok    " : "WRONG ") + what); if (!ok) wrong++; }
    static Item item(String page, String artist, String title, double s) { Item i = new Item(); i.id = page; i.page = page; i.rawTitle = title; i.channel = artist; i.duration = s; i.artist = artist; i.title = title; i.preview = true; return i; }
    static String words(Item i, String off) { Search.Query q = Search.of(Search.elsewhere(i, off).url); return q.in() + " " + q.words(); }

    public static void main(String[] a) throws Exception {
        String sc = "https://soundcloud.com/a/b";
        check("a song", words(item(sc, "Wu-Tang Clan", "Protect Ya Neck", 30), "").equals("[YouTube] Wu-Tang Clan Protect Ya Neck"));
        check("its title has the artist", words(item(sc, "label", "SWV - \"Anything\"", 30), "").equals("[YouTube] SWV - Anything"));
        check("a mix, on the sites that are on", words(item(sc, "DJ", "Long one", 4000), "HEARTHIS").equals("[YouTube, Mixcloud] DJ Long one"));
        check("a song of YouTube", words(item("https://www.youtube.com/watch?v=aaaaaaaaaaa", "A", "B", 200), "").startsWith("[SoundCloud]"));
        Item whole = item(sc, "A", "B", 200); whole.preview = false; check("not for a whole song", !Search.partial(whole));

        LinksTest.ui(() -> { Theme.start(); Theme.set(a[1].equals("dark")); LinksTest.app = new App(); LinksTest.app.start(List.of()); LinksTest.app.frame.setSize(1200, 800); LinksTest.app.frame.validate(); }); App app = LinksTest.app;
        LinksTest.ui(() -> { app.link.setText("https://soundcloud.com/wu-tang-clan-official/protect-ya-neck-1"); app.addLink(); });
        LinksTest.until(() -> app.current.items != null || app.current.error != null);
        if (app.current.items == null) { System.out.println("      " + app.current.error.why); check("the preview loads", false); }
        else {
            LinksTest.until(() -> app.item != null && app.item.detailed); Thread.sleep(300);
            check("a preview says so: " + app.fullNote.getText(), app.fullRow.isShowing() && app.fullNote.getPreferredSize().width <= app.fullNote.getWidth());
            LinksTest.shot(app.frame.getContentPane(), a[0] + "/" + a[1] + "-full.png");
            find(app, () -> app.fullBtn.doClick(), "protect ya neck");
            LinksTest.shot(app.frame.getContentPane(), a[0] + "/" + a[1] + "-found.png");
            check("gone for what was found", !app.fullRow.isVisible());
        }
        LinksTest.ui(() -> { app.link.setText("https://soundcloud.com/richarddjames/alberto-balsalm-1"); app.addLink(); });
        LinksTest.until(() -> app.current.items != null || app.current.error != null); Thread.sleep(300);
        check("a locked song says so: " + (app.current.error == null ? "loaded" : app.current.error.title), app.current.error != null && app.current.error.song != null && app.findBtn.isShowing());
        if (app.current.error != null && app.current.error.song != null) { LinksTest.shot(app.frame.getContentPane(), a[0] + "/" + a[1] + "-locked.png"); find(app, () -> app.findBtn.doClick(), "alberto balsalm"); }
        app.prefs.removeNode(); System.out.println(wrong == 0 ? "ALL FINE" : wrong + " WRONG"); System.exit(wrong);
    }

    static void find(App app, Runnable press, String title) throws Exception {
        LinksTest.ui(press); LinksTest.until(() -> app.current.search && (app.current.items != null || app.current.error != null));
        List<Item> l = app.current.items == null ? List.of() : app.current.items;
        l.stream().limit(4).forEach(i -> System.out.println("      " + i.rawTitle + " | " + i.channel + " | " + Exporter.hms(i.duration)));
        check("found in full: " + app.current.title, !l.isEmpty() && l.get(0).rawTitle.toLowerCase(Locale.ROOT).contains(title) && l.get(0).duration > 100 && l.stream().noneMatch(i -> i.checked));
    }
}
