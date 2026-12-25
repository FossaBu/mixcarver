package mixcarver;

import mixcarver.Model.*;

/** The picture of one song or track: which one the user wants, and what Deezer found for it. */
final class Cover {
    /** Where pictures come from unless the user picks one for a song. */
    enum Mode {
        OWN("The file's own cover"), ARTIST("Artist photo (Deezer)"), RELEASE("Release cover (Deezer)"), NONE("No cover art");
        final String label;
        Mode(String l) { label = l; }
        boolean online() { return this == ARTIST || this == RELEASE; }
        @Override public String toString() { return label; }
    }

    enum Pick { AUTO, CUSTOM, DEEZER, FILE }

    Pick pick = Pick.AUTO;
    byte[] custom;
    private volatile byte[] found;
    private volatile String asked = ""; // what the finished search was for
    volatile boolean searching;

    private static String key(String artist, String title, Mode m) { return (m == Mode.ARTIST ? "a|" : "r|") + artist + "|" + title; }

    /** Whole files keep the cover they came with. Tracks cut from a mix have none of their own, so those are looked up. */
    boolean online(Item it, Mark m, Mode mode) {
        return mode != Mode.NONE && (pick == Pick.DEEZER || pick == Pick.AUTO && mode.online() && (m != null || it.art == null));
    }

    boolean missing(Item it, Mark m, Mode mode) { return online(it, m, mode) && !asked.equals(key(artist(it, m), title(it, m), mode)); }

    /** Searches Deezer if that is needed and not done yet. Takes a moment, so never call it from the window's own thread. */
    void find(Item it, Mark m, Mode mode) {
        if (!missing(it, m, mode)) return;
        String k = key(artist(it, m), title(it, m), mode);
        byte[] b = Deezer.find(artist(it, m), title(it, m), mode != Mode.ARTIST);
        found = b;
        asked = k;
    }

    void again(Item it, Mark m) { Deezer.forget(artist(it, m), title(it, m)); asked = ""; found = null; pick = Pick.DEEZER; }

    boolean found() { return found != null; }

    /** The picture to show and save, or null. */
    byte[] image(Item it, Mark m, Mode mode) {
        if (mode == Mode.NONE) return null;
        if (pick == Pick.CUSTOM) return custom;
        if (online(it, m, mode) && found != null && !missing(it, m, mode)) return found;
        return m == null ? it.art : it.cover.pick == Pick.CUSTOM ? it.cover.custom : it.art;
    }

    /** One line about where the picture comes from. */
    String source(Item it, Mark m, Mode mode) {
        if (mode == Mode.NONE) return "Cover is set to \"No cover art\", so nothing will be saved.";
        if (pick == Pick.CUSTOM) return "The picture you chose.";
        if (online(it, m, mode)) {
            if (missing(it, m, mode)) return "Searching Deezer…";
            if (found != null) return "Found on Deezer. If it's the wrong one, choose your own or search again after fixing the artist or title.";
            return "Deezer has nothing for this" + (image(it, m, mode) == null ? "." : ", so " + (m == null ? "the file's own cover" : "the cover of the mix") + " is used.");
        }
        return image(it, m, mode) == null ? "This file has no cover." : m == null ? "The file's own cover." : "The cover of the mix.";
    }

    static String artist(Item it, Mark m) { return m == null ? it.artist : m.artist; }
    static String title(Item it, Mark m) { return m == null ? it.title : m.title; }
}
