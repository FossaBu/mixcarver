package mixcarver;

import javax.swing.*;

/** Opens the box for files or for folders and prints what was chosen. Usage: PickTest files|folders <start folder> */
public final class PickTest {
    public static void main(String[] a) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JFrame f = new JFrame("Pick test");
            f.setSize(300, 100); f.setVisible(true);
            System.out.println(a[0] + ": " + (a[0].equals("files") ? Picker.files(f, "Pick test files", a[1], true, "Audio files and cue sheets", java.util.List.of("mp3", "cue")) : Picker.folders(f, "Pick test folders", a[1], false)));
        });
        System.exit(0);
    }
}
