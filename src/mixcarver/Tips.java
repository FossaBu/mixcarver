package mixcarver;

import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.util.*;
import java.util.List;

/** What the buttons do, for those that don't say so themselves, and now and then a tip above the lists, until the user has had enough of them. */
final class Tips {
    /** Short enough for one line in the smallest window. */
    static final List<String> ALL = List.of(
            "Press the play sign next to a song to hear how it starts, before you download it.",
            "In Listen and cut, M cuts at the line, Space plays, and the arrow keys move 5 seconds, or 1 with Shift.",
            "Point at a button and wait a moment to read what it does. The blue i next to some of them explains more.",
            "Making a beat? Split a song into stems, then cut loops from the drums alone. The Tutorial shows how.",
            "Add to queue keeps songs for later, each with its own choices. Start them all at once, for example at night.",
            "Snap line to hit puts the line exactly on a drum hit, which makes loops tight. You can also press S.",
            "Tell Listen and cut how many bars a loop has, and its tempo goes into the file name.",
            "Sample pack collects sounds from many songs in one folder. Use the same name again to add more later.",
            "Add to list when saved brings your finished tracks back into Files, ready to cut or split again.",
            "Right-click a song to open its page, or a track to set its artist.",
            "Does a mix have no times? Look for a tracklist sign, paste times from a comment, or cut it by ear.",
            "Select many songs with " + (Os.MAC ? "Cmd" : "Ctrl") + " or Shift, then press Selected to tick them all.",
            "Sorting a pack into folders puts drums, bass and vocals apart, and loops apart from single sounds.",
            "Drag in the lower picture of Listen and cut to hear where you are. The mouse wheel zooms.");

    /** By the words on them. */
    private static final Map<String, String> WHAT = new HashMap<>();
    private static void what(String button, String does) { WHAT.put(button, does); }
    static {
        what("Add", "Opens the link, or searches for the words you typed");
        what("Add files…", "Cut, tag or split music that is already on your " + Os.PC + ". The originals are never changed");
        what("Add folder…", "Adds all the music in a folder and the folders inside it");
        what("All", "Ticks every song in this list, so that all of them are saved"); what("None", "Takes all ticks away. The songs stay in the list");
        what("Selected", "Ticks the songs you selected. What was ticked already stays ticked");
        what("Remove", "Takes the selected files out of this list. The files themselves stay where they are");
        what("Select all", "Selects all of them, to change them together. That is not the same as ticking, which decides what is saved");
        what("Update engine", "Gets the newest yt-dlp, which reads the music sites. Do this when downloads begin to fail"); what("Download engine", "Gets the tools that read music sites and write audio files");
        what("Try again", "Loads this link once more"); what("Open in browser", "Shows the page of this link in your browser"); what("Open playlist", "Shows the songs of the selected playlist");
        what("Why?", "Explains why only one song was loaded");
        what("Paste timestamps…", "Cuts a mix by a list of times and titles, such as one from a comment or a description");
        what("Cut into tracks", "Saves each track of this mix as a file of its own. Without the tick it stays one file");
        what("More ▾", "More ways to fill in or change the tracks"); what("Find art for all songs…", "Looks up a cover picture for every song and track at deezer.com. That sends artist names and titles there");
        what("Browse…", "Choose the folder that files are saved to"); what("Open folder", "Shows the folder with your saved files");
        what("Cut mixes at their timestamps", "<html>Saves every track of a mix as a file of its own, where the mix has times.<br>Without the tick, mixes stay in one piece.</html>");
        what("Also keep the uncut mix", "<html>Saves the whole mix in one file as well, next to its tracks. The times go inside it as chapters,<br>and into a <b>.cue</b> file, so that players can jump from song to song.</html>");
        what("Skip files already saved", "<html>A song that is in the folder already isn't saved again, so you can press the button twice without harm.<br>Songs you changed in between are saved again.</html>");
        what("Cancel", "Stops the work. Files that are finished stay"); what("Show log", "Shows line by line what the app does, and why something failed");
        what("Light theme", "Changes the colours of the app"); what("Dark theme", "Changes the colours of the app");
        what("Download", "Saves all ticked songs, cut and split as you chose");
        what("Split into stems", "Takes the selected song apart into vocals, drums and so on, when it is saved");
        what("Play", "Plays from the line, and pauses. You can also press Space"); what("Cut here", "Starts a new track at the line. You can also press M");
        what("− 5 s", "Goes back 5 seconds. You can also press the left arrow key"); what("+ 5 s", "Goes on 5 seconds. You can also press the right arrow key");
        what("− 0.1 s", "Moves the selected cut a tenth of a second earlier"); what("+ 0.1 s", "Moves the selected cut a tenth of a second later");
        what("Use these cuts", "Goes back to the songs with these cuts. Nothing is saved until you press Save");
        what("Fade in", "The track starts silent and gets louder, over the time next to it. Loops need only 2 ms or so, against clicks");
        what("Fade out", "The track gets quieter towards its end, over the time next to it. Loops need only 5 ms or so, against clicks");
        what("Start queue", "Saves and splits everything that waits, one song after the other"); what("Try failed again", "Puts songs that failed back in line"); what("Clear finished", "Takes finished songs off this list. Their files stay");
        what("Vocals", "Singing and speech"); what("Instrumental", "Everything but the voice"); what("Drums", "Drums and other percussion. Good for loops and single hits"); what("Bass", "Bass guitar and low synths");
        what("Other", "What is left: keys, guitars, horns, strings and so on"); what("Guitar", "Guitars, as far as the model can tell them apart"); what("Piano", "Pianos, as far as the model can tell them apart");
    }

    /** Gives a tooltip to each button in here that has none yet. */
    static void explain(Container in) {
        for (Component c : in.getComponents()) {
            if (c instanceof AbstractButton b && b.getToolTipText() == null && b.getText() != null && WHAT.get(b.getText()) != null) b.setToolTipText(WHAT.get(b.getText()));
            if (c instanceof Container k) explain(k);
        }
    }

    static final String PACK = "<html><body style='width:400px;padding:4px'><b>What is a sample pack?</b><br>One folder of loops and single sounds from as many songs as you like, ready for a sampler or a music program.<br><br>"
            + "<b>How to make one</b><br>1. Cut out the sounds you want in <i>Listen and cut</i>. Splitting into stems first gives clean drums, bass and so on.<br>2. Tick <b>Sample pack</b> and give it a name.<br>3. Choose <b>WAV</b> under Format, and save.<br>"
            + "Use the same name next time, and the new sounds join the others. <b>Sources.txt</b> in the pack lists which song each sound is from.<br><br>"
            + "<b>Sort into folders</b><br>Without it, all sounds are side by side. With it, they are sorted by kind, for example:<br><br>"
            + "<b>My pack</b><br>&nbsp;&nbsp;&nbsp;<b>Drums</b><br>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;<b>Loops</b>: Dusty break 86 BPM 4 bars.wav<br>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;<b>One-shots</b>: Snare.wav<br>&nbsp;&nbsp;&nbsp;<b>Bass</b><br>&nbsp;&nbsp;&nbsp;<b>Mixed</b>: sounds from songs that weren't split<br>&nbsp;&nbsp;&nbsp;Sources.txt<br><br>"
            + "A sound counts as a loop when you chose its number of bars in <i>Listen and cut</i>. All others are one-shots, which means single sounds.</body></html>";

    // =========================================================================== now and then

    private final App app;
    final javax.swing.Timer clock;

    Tips(App app) {
        this.app = app;
        clock = new javax.swing.Timer(20 * 60_000, e -> show());
        clock.setInitialDelay(60_000);
        if (on()) clock.start();
    }

    boolean on() { return app.prefs.getBoolean("tips", true) && app.prefs.getInt("tipNext", 0) < ALL.size(); }

    void set(boolean on) {
        app.prefs.putBoolean("tips", on);
        if (!on) { clock.stop(); app.tour.hide(); return; }
        if (app.prefs.getInt("tipNext", 0) >= ALL.size()) app.prefs.putInt("tipNext", 0); // all over again
        clock.start();
    }

    /** Only when nothing else wants attention. */
    void show() {
        if (!on()) { clock.stop(); return; }
        if (app.busy() || app.tour.bar.isVisible() || !app.frame.isActive() && System.getProperty("mixcarver.settings") == null) return;
        next();
    }

    void next() {
        int n = app.prefs.getInt("tipNext", 0);
        if (n >= ALL.size()) { app.tour.hide(); return; }
        app.prefs.putInt("tipNext", n + 1);
        JButton more = Ui.small("Next tip", null, e -> next()), close = Ui.quiet("Close", Glyph.CROSS, e -> app.tour.hide()), never = Ui.quiet("Stop showing tips", null, e -> set(false));
        never.setToolTipText("The Tutorial button has a tick box that brings them back");
        more.setVisible(n + 1 < ALL.size());
        JLabel text = Ui.plain(ALL.get(n)); text.setForeground(Ui.NAVY); text.setFont(Ui.font(Font.PLAIN, 12)); text.setMinimumSize(new Dimension(10, 16));
        JLabel tip = Ui.label("Tip"); tip.setForeground(Ring.MARK);
        app.tour.card(Ui.row(tip, text, Box.createHorizontalGlue(), more, never, close));
    }
}
