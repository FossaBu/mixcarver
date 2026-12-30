package mixcarver;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.List;

/** The normal Windows boxes for choosing files and folders. Swing's own starts renaming a file on the second click. */
final class Picker {
    static { System.setProperty("sun.awt.windows.useCommonItemDialog", "true"); } // the modern box, which can also choose folders

    /** Files of these types, or an empty list if cancelled. */
    static List<Path> files(Component on, String title, String from, boolean several, String kind, Collection<String> types) {
        FileDialog d = dialog(on, title, from);
        d.setMultipleMode(several);
        if (Os.MAC) d.setFilenameFilter((dir, n) -> types.contains(n.substring(n.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT)));
        else if (!hint(d, 1, kind, types)) { // another Java than the bundled one: names with wildcards also filter
            d.setFile(String.join(";", types.stream().map(t -> "*." + t).toList()));
        }
        return show(d);
    }

    /** Folders, or an empty list if cancelled. */
    static List<Path> folders(Component on, String title, String from, boolean several) {
        FileDialog d = dialog(on, title, from);
        d.setMultipleMode(several);
        if (Os.MAC) {
            System.setProperty("apple.awt.fileDialogForDirectories", "true");
            try { return show(d); } finally { System.clearProperty("apple.awt.fileDialogForDirectories"); }
        }
        if (hint(d, 2 | 4, null, null)) return show(d);
        d.dispose();
        JFileChooser fc = new JFileChooser(from);
        fc.setDialogTitle(title);
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        return fc.showOpenDialog(on) == JFileChooser.APPROVE_OPTION ? List.of(fc.getSelectedFile().toPath()) : List.of();
    }

    private static FileDialog dialog(Component on, String title, String from) {
        Window w = on instanceof Window x ? x : SwingUtilities.getWindowAncestor(on);
        FileDialog d = w instanceof Dialog x ? new FileDialog(x, title, FileDialog.LOAD) : new FileDialog((Frame) w, title, FileDialog.LOAD);
        try { // the nearest folder that still exists
            Path p = Paths.get(from).toAbsolutePath();
            while (p != null && !Files.isDirectory(p)) p = p.getParent();
            if (p != null) d.setDirectory(p.toString());
        } catch (InvalidPathException ignored) { }
        return d;
    }

    private static List<Path> show(FileDialog d) {
        d.setVisible(true);
        File[] f = d.getFiles();
        d.dispose();
        return Arrays.stream(f).map(File::toPath).toList();
    }

    /** Extras of the bundled JetBrains Runtime: choosing folders, and a proper list of file types. False on any other Java. */
    private static boolean hint(FileDialog d, int hints, String kind, Collection<String> types) {
        try {
            Class<?> c = Class.forName("com.jetbrains.desktop.JBRFileDialog");
            Object x = c.getMethod("get", FileDialog.class).invoke(null, d);
            c.getMethod("setHints", int.class).invoke(x, hints);
            if (types != null) c.getMethod("setFileFilterExtensions", String.class, String[].class).invoke(x, kind, types.toArray(String[]::new));
            return true;
        } catch (ReflectiveOperationException e) { return false; }
    }
}
