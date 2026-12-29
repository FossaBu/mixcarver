package mixcarver;

import java.util.List;
import java.util.prefs.*;

/** Brings over the settings of Playlist Archiver, which became part of Mixcarver in version 2. Its own settings are left as they are. */
final class Old {
    private Old() { }

    static void bring(Preferences to) {
        // tests use settings of their own, and name the old ones only when that is what they test
        String name = System.getProperty("mixcarver.old", System.getProperty("mixcarver.settings") == null ? "ytm" : "");
        if (to.getBoolean("broughtOver", false)) return;
        to.putBoolean("broughtOver", true);
        try {
            if (name.isEmpty() || !Preferences.userRoot().nodeExists(name)) return;
            Preferences from = Preferences.userRoot().node(name);
            for (String k : from.keys()) if (k.matches("recent\\d+")) to.put(k, from.get(k, ""));
            copy(from, "outDir", to, "linkDir");
            copy(from, "format", to, "linkFormat");
            if (to.get("linkFormat", "").equals("M4A")) to.put("linkFormat", "SAME");
            String art = from.get("art", "SQUARE");
            to.putBoolean("linkSquare", !art.equals("WIDE"));
            if (List.of("ARTIST", "RELEASE", "NONE").contains(art)) copy(from, "art", to, "art");
            // The stem options and the look are the same in both apps. What was already chosen in Mixcarver stays.
            for (String k : from.keys()) if (k.startsWith("stem") || List.of("pattern", "split", "full", "skip", "dark", "cueDir", "processorOnly").contains(k)) copy(from, k, to, k);
        } catch (BackingStoreException | IllegalStateException ignored) { /* starts with the usual settings */ }
    }

    private static void copy(Preferences from, String k, Preferences to, String as) {
        String v = from.get(k, null);
        if (v != null && to.get(as, null) == null) to.put(as, v);
    }
}
