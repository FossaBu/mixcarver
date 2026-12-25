package mixcarver;

import java.nio.file.Path;
import java.util.*;

/** Plain data shared by the window, the file reader and the exporter. */
final class Model {
    private Model() { }

    /** One audio file the user added: a single song, or a long mix to cut. */
    static final class Item {
        final Path file;
        final String name;        // file name without its extension
        String codec = "", artist = "", title = "", album = "", year = "", track = "";
        double duration;
        boolean checked = true;

        volatile boolean detailed;
        volatile String error;
        boolean edited;           // user changed something, so never skip it as "already saved"
        Boolean cutChoice;        // null = decide automatically
        byte[] art;               // the cover inside the file, or next to it
        final Cover cover = new Cover();
        String savedLook;         // cover setting of the last save, so a changed one is saved again
        final Map<String, String> tags = new LinkedHashMap<>();      // everything the file had, keys in lower case
        final Map<String, List<Mark>> lists = new LinkedHashMap<>(); // where timestamps came from -> tracks
        String use;               // key into lists
        final Stems.Pick stems = new Stems.Pick(); // for the whole file; a mix that is cut uses the ones of its tracks

        Item(Path file) {
            this.file = file;
            String f = file.getFileName().toString();
            int dot = f.lastIndexOf('.');
            name = dot > 0 ? f.substring(0, dot) : f;
            title = name;
        }

        List<Mark> marks() { return use == null ? List.of() : lists.getOrDefault(use, List.of()); }

        /** Songs can have chapters like "Chorus", so only long files are cut without being asked. */
        boolean cut() {
            if (marks().isEmpty()) return false;
            return cutChoice != null ? cutChoice : marks().size() >= 2 && duration >= LONG;
        }

        /** What a mix is called: its album tag, or else its title. */
        String mix() { return album.isBlank() ? title.isBlank() ? name : title : album; }
    }

    static final double LONG = 600;

    /** Where a track starts inside a mix. It ends where the next one starts. */
    static final class Mark {
        double start;
        String artist, title;
        boolean on = true;
        final Cover cover = new Cover();
        final Stems.Pick stems = new Stems.Pick();
        Mark(double start, String artist, String title) { this.start = start; this.artist = artist; this.title = title; }
    }
}
