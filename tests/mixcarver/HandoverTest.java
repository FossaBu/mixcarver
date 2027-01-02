package mixcarver;

import java.nio.file.*;
import java.util.*;
import javax.swing.*;

/** Opening files while Mixcarver is open already, with real second launches. Argument: an empty folder. */
public final class HandoverTest {
    static void check(String what, boolean ok) { PluginTest.check(what, ok); }

    /** Starts the app a second time. Returns how long it ran in seconds, or -1 if it opened a window of its own. */
    static double launch(Path dir, String... args) throws Exception {
        List<String> c = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString()));
        for (String k : List.of("mixcarver.settings", "mixcarver.session", "mixcarver.queue", "mixcarver.plugins")) c.add("-D" + k + "=" + System.getProperty(k));
        c.addAll(List.of("-cp", Arrays.stream(System.getProperty("java.class.path").split(java.io.File.pathSeparator)).map(p -> Path.of(p).toAbsolutePath().toString()).collect(java.util.stream.Collectors.joining(java.io.File.pathSeparator)), "mixcarver.App"));
        c.addAll(List.of(args));
        long t = System.nanoTime();
        Process p = new ProcessBuilder(c).directory(dir.toFile()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        try { return p.waitFor(8, java.util.concurrent.TimeUnit.SECONDS) ? (System.nanoTime() - t) / 1e9 : -1; } finally { p.destroyForcibly().waitFor(); }
    }

    static JDialog asked() { for (java.awt.Window w : java.awt.Window.getWindows()) if (w instanceof JDialog d && d.isShowing() && d.getTitle().startsWith("Add ")) return d; return null; }
    static boolean until(PluginWindow.When w) throws Exception {
        boolean[] ok = {false};
        for (int i = 0; i < 60 && !ok[0]; i++) { SwingUtilities.invokeAndWait(() -> ok[0] = w.now()); if (!ok[0]) Thread.sleep(100); }
        return ok[0];
    }

    public static void main(String[] a) { try { test(Path.of(a[0]).toAbsolutePath()); } catch (Throwable e) { e.printStackTrace(System.out); PluginTest.wrong++; } System.out.println(PluginTest.wrong == 0 ? "ALL OK" : PluginTest.wrong + " WRONG"); System.exit(PluginTest.wrong); }

    static void test(Path dir) throws Exception {
        Exporter.deleteTree(dir); Files.createDirectories(dir);
        for (String k : List.of("session", "queue", "plugins")) System.setProperty("mixcarver." + k, dir.resolve(k).toString());
        Files.copy(Path.of("tests/plugins/lantern.mixplug"), dir.resolve("my plugin é.mixplug"));
        Tools.run(List.of(Tools.need("ffmpeg").toString(), "-loglevel", "error", "-f", "lavfi", "-i", "sine=440:d=2", dir.resolve("tone.mp3").toString()), l -> { }, () -> false);
        check("nobody there: it opens itself", !Handover.give(List.of("x"), dir.resolve("session")));
        LinksTest.ui(() -> { Theme.start(); LinksTest.app = new App(); LinksTest.app.start(List.of()); });
        App app = LinksTest.app;

        LinksTest.ui(() -> app.frame.setExtendedState(JFrame.ICONIFIED));
        double t = launch(dir, "my plugin é.mixplug");
        check("the second launch ends by itself: " + t + " s", t > 0);
        check("the open window asks", until(() -> asked() != null));
        check("and is no longer minimised", (app.frame.getExtendedState() & JFrame.ICONIFIED) == 0);
        LinksTest.ui(() -> ((JOptionPane) asked().getContentPane().getComponent(0)).setValue("Add"));
        check("added there", until(() -> Plugins.stations().size() == 1 && app.stationsBtn.isVisible()));

        t = launch(dir, "tone.mp3");
        check("an audio file goes there too: " + t + " s", t > 0 && until(() -> app.files.items.size() == 1));

        LinksTest.ui(() -> { PluginBox b = new PluginBox(app); SwingUtilities.invokeLater(() -> b.setVisible(true)); });
        Files.writeString(dir.resolve("b.mixplug"), PluginTest.head("other", "") + "function list() { }");
        t = launch(dir, "b.mixplug");
        check("also while another window is in front", t > 0 && until(() -> asked() != null));
        LinksTest.ui(() -> ((JOptionPane) asked().getContentPane().getComponent(0)).setValue("Add"));
        check("whose list is brought up to date", until(() -> { for (java.awt.Window w : java.awt.Window.getWindows()) if (w instanceof PluginBox b) return b.list.getComponentCount() == 2; return false; }));
        LinksTest.ui(() -> { for (java.awt.Window w : java.awt.Window.getWindows()) if (w instanceof PluginBox b) b.dispose(); });

        LinksTest.ui(() -> app.frame.setVisible(false));
        check("during the tutorial it opens by itself", launch(dir, "tone.mp3") < 0);
        try (var st = Files.list(dir.resolve("session/in"))) { List<String> l = st.map(p -> p.getFileName().toString()).toList(); check("nothing is left behind: " + l, l.isEmpty()); }
    }
}
