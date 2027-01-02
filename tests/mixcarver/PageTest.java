package mixcarver;

import mixcarver.Model.*;
import java.awt.*;
import java.awt.event.*;
import java.util.*;
import java.util.List;
import javax.swing.*;

/** Right-clicking a song offers its page, and opens the right one. Needs a connection. Nothing opens in the real browser. Argument: where to put a picture. */
public final class PageTest {
    static int wrong;
    static void check(String what, boolean ok) { System.out.println((ok ? "ok    " : "WRONG ") + what); if (!ok) wrong++; }

    static List<JMenuItem> click(JTable t, int row, int column) throws Exception {
        LinksTest.ui(() -> {
            Rectangle r = t.getCellRect(row, column, true);
            t.dispatchEvent(new MouseEvent(t, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), InputEvent.BUTTON3_DOWN_MASK, r.x + r.width / 2, r.y + r.height / 2, 1, true, MouseEvent.BUTTON3));
        });
        List<JMenuItem> all = new ArrayList<>();
        LinksTest.ui(() -> { for (MenuElement m : MenuSelectionManager.defaultManager().getSelectedPath()) if (m instanceof JPopupMenu p) for (Component c : p.getComponents()) if (c instanceof JMenuItem i) all.add(i); });
        return all;
    }

    public static void main(String[] a) throws Exception {
        LinksTest.ui(() -> { Theme.start(); LinksTest.app = new App(); LinksTest.app.start(List.of()); });
        App app = LinksTest.app;
        List<String> opened = Collections.synchronizedList(new ArrayList<>());
        app.browser = u -> opened.add(u.toString());
        for (String text : List.of("jazz mix", "https://archive.org/details/JoshWoodward-Ashes")) {
            LinksTest.ui(() -> { app.link.setText(text); app.addLink(); });
            Source s = app.current;
            LinksTest.until(() -> !s.loading);
            check(text + ": " + (s.items == null ? "nothing" : s.items.size() + " songs"), s.items != null && !s.items.isEmpty());
            if (s.items == null) continue;
            Set<Site> seen = new HashSet<>();
            for (int i = 0; i < s.items.size(); i++) {
                Item it = s.items.get(i);
                if (!seen.add(it.site())) continue;
                boolean ticked = it.checked;
                int column = new int[]{0, 2, 4}[seen.size() % 3]; // also on the tick and on the play sign
                List<JMenuItem> m = click(app.items, i, column);
                check("  the menu: " + m.stream().map(JMenuItem::getText).toList(), m.size() == 5 && m.get(0).getText().equals("Open source page"));
                check("  only the menu: no tick, no sound", it.checked == ticked && app.tasting(it) == Grid.Play.READY && app.items.isRowSelected(app.itemModel.rows.indexOf(it)));
                if (a.length > 0 && seen.size() == 1) LinksTest.shot(SwingUtilities.getRootPane(m.get(0).getParent()) == null ? m.get(0).getParent() : (Component) m.get(0).getParent(), a[0]);
                opened.clear();
                if (!m.isEmpty()) LinksTest.ui(() -> m.get(0).doClick());
                check("  " + it.site().name() + ": " + opened, opened.equals(List.of(it.link())));
                LinksTest.ui(() -> MenuSelectionManager.defaultManager().clearSelectedPath());
            }
        }
        JPopupMenu file = app.pictures.menu(new Pictures.Song(new Item(java.nio.file.Path.of("song.mp3")), null), app.frame, null, null);
        check("a file has no page", ((JMenuItem) file.getComponent(0)).getText().equals("View larger"));
        opened.clear();
        app.web("file:///C:/Windows/notepad.exe"); app.web("mailto:a@b.c");
        check("nothing but web pages", opened.isEmpty());
        app.prefs.removeNode();
        System.out.println(wrong == 0 ? "ALL FINE" : wrong + " WRONG");
        System.exit(wrong);
    }
}
