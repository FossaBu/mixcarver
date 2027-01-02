package mixcarver;

import java.awt.*;
import java.awt.event.*;
import java.util.*;
import javax.swing.*;
import javax.swing.text.DefaultEditorKit;

/** What is different on a Mac. Everything else is the same program. */
final class Os {
    private Os() { }

    /** -Dmixcarver.os=mac shows the Mac's look and wording on another computer, for testing. */
    static final boolean MAC = System.getProperty("mixcarver.os", System.getProperty("os.name")).toLowerCase(Locale.ROOT).startsWith("mac");
    static final String PC = MAC ? "Mac" : "PC";
    static final String EXE = MAC ? "" : ".exe";
    static final String CLOCK = MAC ? "Menlo" : "Consolas"; // for times: in the other one a colon looks like a point
    static final String FONT = MAC ? "Helvetica Neue" : "Segoe UI";

    /** What PyTorch calls the graphics chip: Metal on a Mac, else CUDA. */
    static final String GPU = MAC ? "mps" : "cuda";

    /** Before anything of the window system is used. */
    static void start(boolean dark) {
        if (!MAC) return;
        System.setProperty("apple.awt.application.name", "Mixcarver");
        System.setProperty("apple.awt.application.appearance", dark ? "NSAppearanceNameDarkAqua" : "NSAppearanceNameAqua"); // the title bar
    }

    /** Keeps the computer from going to sleep by itself until this is closed, or the app ends. The screen may still go dark. */
    static AutoCloseable awake() {
        String pid = String.valueOf(ProcessHandle.current().pid());
        java.util.List<String> cmd = MAC ? java.util.List.of("caffeinate", "-i", "-w", pid) : java.util.List.of("powershell", "-NoProfile", "-NonInteractive", "-Command",
            "$t = Add-Type -Name P -Namespace W -PassThru -MemberDefinition '[DllImport(\"kernel32.dll\")] public static extern uint SetThreadExecutionState(uint f);'; [void]$t::SetThreadExecutionState([uint32]2147483649); Wait-Process -Id " + pid);
        try {
            Process p = new ProcessBuilder(cmd).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            return p::destroy;
        } catch (java.io.IOException e) { return () -> { }; }
    }

    /** Cmd-Q and Quit in the menu ask the same as closing the window. */
    static void quit(Runnable close) {
        if (!MAC || !Desktop.isDesktopSupported()) return;
        Desktop d = Desktop.getDesktop();
        if (d.isSupported(Desktop.Action.APP_QUIT_HANDLER)) d.setQuitHandler((e, r) -> {
            r.cancelQuit();
            for (Window w : Window.getWindows()) if (w instanceof Dialog x && x.isShowing() && x.isModal()) { x.toFront(); Toolkit.getDefaultToolkit().beep(); return; } // finish that one first
            SwingUtilities.invokeLater(close);
        });
    }

    /** A Mac tells the app that is open already which files were double-clicked, or dropped on its icon. */
    static void files(java.util.function.Consumer<java.util.List<String>> open) {
        if (!MAC || !Desktop.isDesktopSupported()) return;
        Desktop d = Desktop.getDesktop();
        if (d.isSupported(Desktop.Action.APP_OPEN_FILE)) d.setOpenFileHandler(e -> {
            java.util.List<String> l = new ArrayList<>();
            for (java.io.File f : e.getFiles()) l.add(f.getAbsolutePath());
            SwingUtilities.invokeLater(() -> open.accept(l));
        });
    }

    /** Ctrl and a click is a right click on a Mac. */
    static boolean right(MouseEvent e) { return SwingUtilities.isRightMouseButton(e) || MAC && e.isControlDown() && SwingUtilities.isLeftMouseButton(e); }
    /** The key that adds single rows to a selection. */
    static boolean multi(InputEvent e) { return e.isShiftDown() || (MAC ? e.isMetaDown() : e.isControlDown()); }

    /** The Mac's keys in text fields. Java's drawn look only knows those with Ctrl. */
    static void keys(UIDefaults d) {
        if (!MAC) return;
        Object[] k = {"meta C", DefaultEditorKit.copyAction, "meta V", DefaultEditorKit.pasteAction, "meta X", DefaultEditorKit.cutAction, "meta A", DefaultEditorKit.selectAllAction,
            "meta LEFT", DefaultEditorKit.beginLineAction, "meta RIGHT", DefaultEditorKit.endLineAction, "meta shift LEFT", DefaultEditorKit.selectionBeginLineAction, "meta shift RIGHT", DefaultEditorKit.selectionEndLineAction,
            "meta UP", DefaultEditorKit.beginAction, "meta DOWN", DefaultEditorKit.endAction, "meta shift UP", DefaultEditorKit.selectionBeginAction, "meta shift DOWN", DefaultEditorKit.selectionEndAction,
            "alt LEFT", DefaultEditorKit.previousWordAction, "alt RIGHT", DefaultEditorKit.nextWordAction, "alt shift LEFT", DefaultEditorKit.selectionPreviousWordAction, "alt shift RIGHT", DefaultEditorKit.selectionNextWordAction,
            "alt BACK_SPACE", DefaultEditorKit.deletePrevWordAction, "alt DELETE", DefaultEditorKit.deleteNextWordAction};
        for (String f : new String[]{"TextField", "FormattedTextField", "TextArea", "PasswordField", "TextPane", "EditorPane"})
            if (d.get(f + ".focusInputMap") instanceof InputMap m) for (int i = 0; i < k.length; i += 2) m.put(KeyStroke.getKeyStroke((String) k[i]), k[i + 1]);
        if (d.get("Table.ancestorInputMap") instanceof InputMap m) { m.put(KeyStroke.getKeyStroke("meta A"), "selectAll"); m.put(KeyStroke.getKeyStroke("meta C"), "copy"); }
        if (d.get("List.focusInputMap") instanceof InputMap m) m.put(KeyStroke.getKeyStroke("meta A"), "selectAll");
    }
}
