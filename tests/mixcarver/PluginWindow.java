package mixcarver;

import com.sun.net.httpserver.HttpServer;
import java.nio.file.*;
import java.util.*;
import javax.swing.*;

/** The windows for plugins and stations, with several stations at once. Arguments: a folder with the sound made by PluginTest in it, and a folder for pictures. */
public final class PluginWindow {
    static void check(String what, boolean ok) { PluginTest.check(what, ok); }
    interface When { boolean now(); }
    static void until(String what, When w) throws Exception {
        boolean[] ok = {false};
        for (int i = 0; i < 100 && !ok[0]; i++) { SwingUtilities.invokeAndWait(() -> ok[0] = w.now()); if (!ok[0]) Thread.sleep(100); }
        check(what, ok[0]);
    }

    public static void main(String[] a) { try { test(a); } catch (Throwable e) { e.printStackTrace(System.out); System.exit(2); } }

    static void test(String[] a) throws Exception {
        HttpServer server = PluginTest.serve();
        System.setProperty("mixcarver.standin", "http://localhost:" + server.getAddress().getPort());
        System.setProperty("mixcarver.plugin.idle", "4");
        PluginTest.sound = Path.of(a[0]);
        Path out = Files.createDirectories(Path.of(a[1])), plugins = out.resolve("plugins");
        Exporter.deleteTree(plugins);
        System.setProperty("mixcarver.plugins", plugins.toString());
        LinksTest.ui(() -> { Theme.start(); LinksTest.app = new App(); LinksTest.app.start(List.of()); });
        App app = LinksTest.app;
        LinksTest.ui(() -> app.frame.setSize(Math.max(App.MIN_W, 1200), 800));
        Thread.sleep(300);
        check("no Stations button without a station", !app.stationsBtn.isVisible() && app.pluginBtn.isShowing());
        LinksTest.shot(app.frame.getContentPane(), out + "/none.png");

        LinksTest.ui(() -> { try {
            Plugins.add(Plugin.read(Path.of("tests/plugins/harbour.mixplug"))); Plugins.add(Plugin.read(Path.of("tests/plugins/lantern.mixplug")));
            Plugins.add(new Plugin(PluginTest.head("hang", "") + "async function shows() { await get('https://hang.example/slow') }"));
        } catch (Exception e) { throw new RuntimeException(e); } app.pluginsChanged(); });
        check("with one it is there", app.stationsBtn.isVisible());
        LinksTest.ui(app::stations);
        StationsBox b = app.stationsBox;
        until("the shows of the good ones are there while another one still hangs: " + b.status.getText(), () -> b.model.size() == 4 && b.status.getText().contains("Asking Hang"));
        LinksTest.ui(() -> b.list.setSelectedIndex(1));
        LinksTest.shot(b.getContentPane(), out + "/stations.png");
        until("then it says which one failed", () -> b.status.getText().contains("Hang: "));
        System.out.println("      " + b.status.getText());
        Plugin same = Plugins.get("harbour");
        LinksTest.ui(() -> { try { Plugins.add(new Plugin(PluginTest.head("more", "") + "function shows() { return [] }")); Plugins.remove("more"); } catch (Exception e) { throw new RuntimeException(e); } app.pluginsChanged(); });
        check("another plugin coming and going leaves the others alone", Plugins.get("harbour") == same && b.model.size() == 4 && !b.status.getText().contains("Asking"));
        LinksTest.ui(() -> b.filter.setText("foghorn"));
        check("found without the dots", b.model.size() == 1 && b.list.getSelectedIndex() == 0);
        LinksTest.ui(() -> { b.filter.setText(""); b.which.setSelectedItem("Lantern Radio"); });
        check("one station alone: " + b.status.getText(), b.model.size() == 2 && !b.status.getText().contains("Hang"));
        LinksTest.ui(() -> { b.which.setSelectedIndex(0); b.filter.setText("tide"); b.open.doClick(); });
        until("the show opens", () -> app.current != null && app.current.items != null && app.current.items.size() == 3);
        check("none is ticked: " + app.itemStatus.getText(), app.ticked().isEmpty() && app.itemStatus.getText().contains("3 episodes"));
        until("the setlists come by themselves", () -> app.current.items.stream().allMatch(i -> i.detailed));
        LinksTest.ui(() -> app.siftBox.setText("same minute"));
        check("and can be searched", app.itemModel.rows.size() == 3);
        LinksTest.ui(() -> { app.siftBox.setText(""); app.items.setRowSelectionInterval(0, 0); });
        until("a short one has its times, but isn't cut by itself: " + app.songHint.getText(), () -> app.cutBox.isEnabled() && !app.cutBox.isSelected() && !app.cutNote.isVisible());
        LinksTest.shot(app.frame.getContentPane(), out + "/show.png");
        LinksTest.ui(() -> { app.cutBox.doClick(); });
        check("cut, with a note: " + app.cutNote.getText(), app.songModel.rows.size() == 4 && app.cutNote.isVisible() && app.cutNote.getText().startsWith("Harbour FM's times"));
        LinksTest.shot(app.frame.getContentPane(), out + "/cut.png");

        LinksTest.ui(() -> { b.filter.setText("night"); b.open.doClick(); });
        until("a second station next to it", () -> app.current.items != null && app.current.site().name().equals("Lantern Radio"));
        LinksTest.ui(() -> { try { Plugins.on(Plugins.get("lantern"), false); } catch (Exception e) { throw new RuntimeException(e); } app.pluginsChanged(); app.current.items = null; app.showSource(app.current); });
        until("switched off, its link says why: ", () -> app.current.error != null && app.current.error.title.equals("Plugin is off"));
        check("and its shows are gone from the list", b.model.size() == 0);
        LinksTest.shot(app.frame.getContentPane(), out + "/off.png");
        LinksTest.ui(() -> { try { Plugins.on(Plugins.get("lantern"), true); } catch (Exception e) { throw new RuntimeException(e); } app.pluginsChanged(); });
        until("switched on, it loads by itself", () -> app.current.items != null);

        JDialog[] d = new JDialog[2];
        LinksTest.ui(() -> { d[0] = new PluginBox(app); d[0].setModal(false); d[0].setVisible(true); });
        LinksTest.shot(d[0].getContentPane(), out + "/plugins.png");
        Plugin p = Plugin.read(Path.of("tests/plugins/harbour.mixplug"));
        LinksTest.ui(() -> { JPanel j = new JPanel(); j.add(PluginBox.text(PluginBox.question(p, null, false, p.sites), 400)); d[1] = new JDialog(app.frame, "x"); d[1].setContentPane(j); d[1].pack(); d[1].setVisible(true); });
        LinksTest.shot(d[1].getContentPane(), out + "/ask.png");
        System.out.println(PluginTest.wrong == 0 ? "ALL OK" : PluginTest.wrong + " WRONG");
        System.exit(0);
    }
}
