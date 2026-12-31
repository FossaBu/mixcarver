package mixcarver;

import mixcarver.Model.*;
import java.nio.file.*;
import java.util.*;

/** Finding songs in the open list, and the tag for a known tracklist. No connection needed. Argument: a folder for pictures. */
public final class SiftTest {
    static int wrong;
    static void check(String what, boolean ok) { System.out.println((ok ? "ok    " : "WRONG ") + what); if (!ok) wrong++; }

    static Item song(int n, String artist, String title) {
        Item i = new Item(); i.id = "id" + n; i.rawTitle = title; i.duration = 200 + n;
        i.artist = artist; i.title = title; i.detailed = true; i.checked = false; i.index = n;
        return i;
    }

    public static void main(String[] a) throws Exception {
        LinksTest.ui(() -> { Theme.start(); LinksTest.app = new App(); LinksTest.app.start(List.of()); });
        App app = LinksTest.app;
        Source s = new Source("https://www.youtube.com/playlist?list=PLtest", "A list");
        s.items = new ArrayList<>(List.of(song(1, "Björk", "Jóga"), song(2, "Sigur Rós", "Hoppípolla"), song(3, "Host", "Summer mix"), song(4, "Host", "Winter mix"), song(5, "Moby", "Porcelain")));
        Item timed = s.items.get(2), listed = s.items.get(3);
        timed.lists.put("Description", new ArrayList<>(List.of(new Mark(0, "Air", "La Femme d'Argent"), new Mark(100, "Zero 7", "Destiny")))); timed.use = "Description"; timed.cutChoice = false;
        listed.tracklist = new ArrayList<>(List.of("Bonobo - Kiara", "Four Tet - Angel Echoes", "Caribou - Sun"));
        LinksTest.ui(() -> { app.sources.addElement(s); app.sourceList.setSelectedValue(s, true); app.showSource(s); app.items.setRowSelectionInterval(4, 4); });
        check("all are shown", app.itemModel.rows.size() == 5);
        String before = app.itemStatus.getText();

        for (String[] t : new String[][]{{"bjork", "1"}, {"JOGA björk", "1"}, {"host", "2"}, {"zero destiny", "1"}, {"caribou", "1"}, {"porcelain", "1"}, {"nothing like it", "0"}, {"  ", "5"}}) {
            LinksTest.ui(() -> app.siftBox.setText(t[0]));
            check("\"" + t[0] + "\" shows " + app.itemModel.rows.size() + " | " + app.itemStatus.getText(), app.itemModel.rows.size() == Integer.parseInt(t[1]));
        }
        check("the line is back: " + app.itemStatus.getText(), app.itemStatus.getText().equals(before));

        LinksTest.ui(() -> { app.items.setRowSelectionInterval(4, 4); app.siftBox.setText("porcelain"); });
        check("a shown song stays selected", app.chosen.equals(List.of(s.items.get(4))) && app.items.getSelectedRow() == 0);
        LinksTest.ui(() -> app.siftBox.setText(""));
        check("and afterwards", app.items.getSelectedRow() == 4 && app.chosen.equals(List.of(s.items.get(4))));

        LinksTest.ui(() -> { LinksTest.button(app.frame, "None").doClick(); app.items.setRowSelectionInterval(1, 1); LinksTest.button(app.frame, "Selected").doClick(); app.items.setRowSelectionInterval(3, 4); LinksTest.button(app.frame, "Selected").doClick(); });
        check("Selected adds to the ticks", app.ticked().equals(List.of(s.items.get(1), s.items.get(3), s.items.get(4))));
        LinksTest.ui(() -> LinksTest.button(app.frame, "All").doClick()); check("All", app.ticked().size() == 5);
        LinksTest.ui(() -> { LinksTest.button(app.frame, "None").doClick(); app.items.setRowSelectionInterval(4, 4); }); check("None", app.ticked().isEmpty());

        LinksTest.ui(() -> { app.siftBox.setText("host"); app.itemModel.tick(i -> true); });
        check("ticking only what is shown", app.ticked().size() == 2 && !s.items.get(0).checked);
        LinksTest.ui(() -> app.siftBox.setText("moby"));
        check("hidden ones are still saved, and it says so: " + app.itemStatus.getText(), app.ticked().size() == 2 && app.itemStatus.getText().contains("2 ticked ones are hidden"));
        LinksTest.ui(() -> { s.items.get(4).title = "Changed"; s.items.get(4).artist = "Changed"; app.itemModel.refresh(); });
        check("a song stays while it is edited", app.itemModel.rows.size() == 1);
        LinksTest.ui(() -> { s.items.get(0).title = "Moby Dick"; app.itemModel.refresh(); });
        check("a name that comes in later is found", app.itemModel.rows.size() == 2);
        List<Item> more = new ArrayList<>(s.items); more.add(song(6, "Moby", "Honey")); more.add(song(7, "Else", "Else"));
        LinksTest.ui(() -> { s.items = more; app.itemModel.grow(more); });
        check("more results are sifted too", app.itemModel.rows.size() == 3 && app.itemModel.all.size() == 7);

        LinksTest.ui(() -> { app.siftBox.setText(""); app.items.setRowSelectionInterval(2, 2); });
        check("tag for times: " + app.tracksBtn.getText(), app.tracksBtn.isVisible() && app.tracksBtn.getText().equals("Track times: 2"));
        if (a.length > 0) LinksTest.shot(app.frame.getContentPane(), a[0] + "/tag-times.png");
        LinksTest.ui(() -> app.items.setRowSelectionInterval(3, 3));
        check("tag for a list: " + app.tracksBtn.getText(), app.tracksBtn.isVisible() && app.tracksBtn.getText().equals("Tracklist: 3 songs"));
        LinksTest.ui(() -> app.items.setRowSelectionInterval(4, 4));
        check("no tag without one", !app.tracksBtn.isVisible());
        LinksTest.ui(() -> { app.items.setRowSelectionInterval(0, 4); app.siftBox.setText("o"); });
        check("rows are marked", app.songModel.rows.stream().anyMatch(x -> x.item() == listed) && app.songModel.getValueAt(app.songModel.rows.indexOf(new Pictures.Song(listed, null)), 3).equals("Tracklist"));
        if (a.length > 0) LinksTest.shot(app.frame.getContentPane(), a[0] + "/tag-rows.png");

        List<Item> many = new ArrayList<>();
        for (int i = 0; i < 5000; i++) many.add(song(i, "Artist " + i % 97, "Títle " + i));
        LinksTest.ui(() -> { s.items = many; app.itemModel.set(many); });
        long t = System.nanoTime();
        LinksTest.ui(() -> app.siftBox.setText("artist 12"));
        long ms = (System.nanoTime() - t) / 1_000_000;
        check("5000 songs in " + ms + " ms, " + app.itemModel.rows.size() + " shown", ms < 400);
        app.prefs.removeNode();
        System.out.println(wrong == 0 ? "ALL FINE" : wrong + " WRONG");
        System.exit(wrong);
    }
}
