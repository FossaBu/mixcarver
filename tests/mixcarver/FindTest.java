package mixcarver;

import mixcarver.Model.*;
import java.nio.file.*;
import java.util.*;

/** Searches for playlists in the real window, opens one and saves a song from it: FindTest <png prefix> <words>. Run with -Dmixcarver.settings=mixcarver-test */
public final class FindTest {
    static int bad;
    static void ok(String what, boolean yes) { if (!yes) bad++; System.out.println((yes ? "ok    " : "WRONG ") + what); }

    public static void main(String[] a) throws Exception {
        if (System.getProperty("mixcarver.settings") == null) throw new IllegalStateException("use test settings");
        javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName());
        LinksTest.ui(() -> { LinksTest.app = new App(); LinksTest.app.start(java.util.List.of()); });
        App app = LinksTest.app;
        LinksTest.ui(() -> { app.prefs.put("searchOff", ""); app.findBox.setSelectedItem(App.Find.LISTS); app.link.setText(a[1]); app.addLink(); });
        Source s = app.current;
        LinksTest.until(() -> !s.loading);
        ok(s.title + ": " + s.found.size() + " playlists " + (s.error == null ? "" : s.error.why), s.lists() && s.found.size() > 5 && s.items.isEmpty());
        for (Found f : s.found.subList(0, Math.min(4, s.found.size()))) System.out.println("      " + f);
        LinksTest.shot(app.frame, a[0] + "1.png");
        LinksTest.ui(app::openFound);
        Source p = app.current;
        LinksTest.until(() -> !p.loading);
        ok("opened: " + p.title + ", " + (p.items == null ? p.error.why : p.items.size() + " songs"), p != s && p.playlist && !p.items.isEmpty() && app.sources.contains(s));
        LinksTest.shot(app.frame, a[0] + "2.png");
        LinksTest.ui(() -> app.showSource(s));
        ok("back to the results", app.openBtn.isVisible() && app.foundList.getModel().getSize() == s.found.size());
        LinksTest.ui(() -> { app.saveRecent(); app.sources.clear(); app.loadRecent(); });
        Source again = Collections.list(app.sources.elements()).stream().filter(Source::lists).findFirst().orElse(null);
        ok("remembered as a search", again != null && again.search && !again.playlist);
        LinksTest.ui(() -> { app.findBox.setSelectedItem(App.Find.SONGS); app.link.setText(a[1]); app.addLink(); });
        Source songs = app.current;
        LinksTest.until(() -> !songs.loading);
        ok("songs are still found: " + songs.items.size(), !songs.lists() && !songs.items.isEmpty());
        LinksTest.shot(app.frame, a[0] + "3.png");
        ok("a link stays a link", YouTube.source("https://www.youtube.com/playlist?list=PL123", true, Search.all(true)).playlist);

        Path dir = Files.createTempDirectory("mixcarver-find-");
        try {
            Item it = p.items.stream().filter(i -> i.duration > 30 && i.duration < 420).findFirst().orElseThrow();
            Exporter.Options o = new Exporter.Options();
            o.outDir = dir; o.format = Exporter.Format.SAME;
            Path f = Exporter.export(p, it, null, o, new HashSet<>(), x -> { }, (m, d) -> { }, () -> false).get(0).file();
            ok("saved in the playlist's folder: " + dir.relativize(f), Files.size(f) > 100000 && f.getParent().equals(dir.resolve(Exporter.safe(p.title, 90))));
            ok("songs from a search go into Singles", Exporter.folder(o, songs).equals(dir.resolve("Singles")));
            ok("files go straight into the folder", Exporter.folder(o, Source.files()).equals(dir));
        } finally { Exporter.deleteTree(dir); }
        app.prefs.removeNode();
        System.out.println(bad == 0 ? "ALL FINE" : bad + " WRONG");
        System.exit(bad);
    }
}
