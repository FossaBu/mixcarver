package mixcarver;

import java.io.IOException;
import java.util.regex.Pattern;

/** A link that can't be loaded: what it is, why it didn't work, and what the user can do about it. */
final class Trouble extends IOException {
    final String title, why, fix;
    Model.Item song; // if it is one that other sites may have
    boolean stop; // the site wants us to slow down, so don't go on with the rest of the list

    private Trouble(String title, String why, String fix) { super(why); this.title = title; this.why = why; this.fix = fix; }

    private static final String OWN = "Save its songs to a playlist of your own, set that playlist's privacy to Unlisted, and paste its link here. A song picked from the list can also be added by its own link.";
    private static final String OTHER = "Look for another upload of the same song.";
    private static final String SEARCH = "To look for it on YouTube, type the artist and title into the link box and press Enter.";
    private static final String FIND = "Press Find full song to look for it on another site.";

    static final String SLOW = "The engine didn't answer in time.";

    /** Lists that only their owner can see, whatever YouTube answers. Null for any other. */
    static Trouble personal(String list) {
        if (list == null) return null;
        return switch (list) {
            case "LM" -> new Trouble("Liked Music", "Liked Music is private to your YouTube account. This app doesn't sign in, so YouTube won't show it the list.", OWN);
            case "LL" -> new Trouble("Liked videos", "Liked videos are private to your YouTube account. This app doesn't sign in, so YouTube won't show it the list.", OWN);
            case "WL" -> new Trouble("Watch later", "Watch later is private to your YouTube account. This app doesn't sign in, so YouTube won't show it the list.", OWN);
            default -> null;
        };
    }

    /** For a search. */
    static Trouble silent(String who) { return new Trouble("No answer", who + " didn't answer the search.", "Check the internet connection and press Try again, or search on another site."); }

    static Trouble locked(Site s) {
        return new Trouble("Locked by " + s.name(), s.name() + " locks its music with copy protection (DRM). This app doesn't unlock it.", SEARCH + " If you want to keep a copy, many artists sell theirs on Bandcamp.");
    }
    static Trouble lockedSong(Site s) {
        return new Trouble("Locked song", s.name() + " offers no version of this song that can be saved. It is probably copy-protected or for subscribers only.", FIND);
    }
    static Trouble preview(Site s) {
        return new Trouble("Preview only", s.name() + " only gives out a short preview of this song. The whole song needs a subscription or a purchase.", "To save the preview anyway, tick the song and download again. " + FIND);
    }
    static Trouble live(Site s) {
        return new Trouble("Live stream", "This is a live stream, so it has no end and can't be saved as a song.", "If it's a show, try again after it has finished. For a radio station, look for a page with its past shows.");
    }
    static Trouble upcoming(Site s) { return new Trouble("Not out yet", "This hasn't started yet.", "Try again after it has been shown."); }
    static Trouble artistPage(Site s) {
        return new Trouble("Artist page", "This page lists albums or playlists, not songs.", "Open the album or playlist you want on " + s.name() + ", and paste its link here.");
    }

    // ------------------------------------------------------------------ plugins

    /** A link of a station whose plugin was removed or is switched off. */
    static Trouble noPlugin(String name, boolean off) {
        return new Trouble(off ? "Plugin is off" : "Plugin missing", "Links of " + name + " are read by a plugin, which " + (off ? "is switched off." : "isn't installed any more."),
                off ? "Switch it on under Plugins at the top right, then press Try again." : "Add it again under Plugins at the top right, then press Try again.");
    }

    /** What went wrong while a plugin was at work. It never concerns the other ones. */
    static Trouble station(String name, IOException e) {
        if (e instanceof Trouble t) return t;
        String m = e.getMessage() == null ? "No reason was given." : e.getMessage();
        if (e instanceof Plugin.Busy || e instanceof Plugin.Refused r && r.code == 403) {
            Trouble t = new Trouble(name + " is refusing", name + " is refusing requests from this connection for now.", "Wait a while, then press Try again.");
            t.stop = true;
            return t;
        }
        if (m.equals(SLOW)) return new Trouble("No answer", "The plugin for " + name + " didn't finish in time.", "Press Try again. If it keeps happening, the plugin may need an update.");
        if (has(m, "Cannot run program|CreateProcess error|is not installed")) return new Trouble("Engine blocked", "The engine that runs plugins couldn't be started. " + m, "Press Update engine at the top right, then Try again.");
        if (has(m, "can't be reached|didn't answer in time|stopped sending|connection was lost|Connection (reset|closed)|HTTP/1.1 header parser")) return new Trouble("No connection", m, "Check your internet connection, then press Try again. The station's site may also be down for a while.");
        return new Trouble("Can't read " + name, m, "Press Try again. If it keeps happening, the station may have changed its site, and the plugin needs an update.");
    }
    static Trouble stationEmpty(String name, String why) { return new Trouble("Nothing there", why, "Look for another date or show of " + name + "."); }

    /** For YouTube. list is null for a single song. */
    static Trouble of(String list, String message) { return of(Site.YOUTUBE, list, message); }

    /** Turns the site's or yt-dlp's message into something the user can act on. */
    static Trouble of(Site site, String list, String message) {
        String m = message == null ? "" : message, name = site.name();
        boolean yt = site.youtube();
        if (has(m, "Cannot run program|CreateProcess error")) return new Trouble("Engine blocked", (Os.MAC ? "macOS" : "Windows") + " wouldn't start the engine. " + m, Os.MAC ? "Press Update engine at the top right, then Try again. If it keeps happening, look in System Settings > Privacy & Security for a message about it."
                : "Your antivirus or Windows security has probably blocked it. Allow the folder " + Tools.OWN + " there, then press Update engine at the top right and Try again.");
        if (m.equals(SLOW)) return new Trouble("No answer", "The engine (yt-dlp) didn't finish reading this link.", "Press Try again. If it keeps happening, check whether " + (Os.MAC ? "a firewall" : "your antivirus or firewall") + " is blocking yt-dlp or deno, then press Update engine at the top right.");
        if (has(m, "Failed to resolve|getaddrinfo|timed out|Connection (refused|reset|aborted)|Network is unreachable|Unable to connect"))
            return new Trouble("No connection", cap(name) + " couldn't be reached.", yt ? "Check your internet connection, then press Try again." : "Check your internet connection and the spelling of the link, then press Try again.");
        if (has(m, "not a bot|HTTP Error 429|Too Many Requests") || !yt && has(m, "HTTP Error 403")) {
            Trouble t = new Trouble(cap(name) + " is refusing", cap(name) + " is refusing requests from this connection for now.", "Wait a while, then press Try again. If it keeps happening, press Update engine at the top right.");
            t.stop = !has(m, "HTTP Error 403");
            return t;
        }
        if (list != null) {
            if (list.startsWith("RD") && has(m, "does not exist|unviewable|not available|no songs"))
                return new Trouble("Auto-made playlist", "YouTube Music made this list, and shows it only to people who are signed in. This app doesn't sign in.", OWN);
            if (has(m, "does not exist|private|unviewable|not available|no songs"))
                return new Trouble("Playlist not found", "YouTube won't show this playlist. It is private or deleted, or the link is incomplete.",
                        "If it's yours, open it on YouTube, edit it and set its privacy to Unlisted or Public. Then press Try again. If it isn't private, copy its link again.");
        }
        if (has(m, "DRM")) return site.kind() == Site.Kind.LOCKED ? locked(site) : lockedSong(site);
        if (has(m, "confirm your age|age.restricted")) return new Trouble("Age-restricted", name + " only shows this to signed-in adults. This app doesn't sign in.", OTHER);
        if (has(m, "members.only|Join this channel")) return new Trouble("Members only", "Only paying members of the channel can play this.", OTHER);
        if (has(m, "password")  && has(m, "protected by a password|video-password|wrong password")) return new Trouble("Password needed", "The owner has protected this with a password.", "This app can't enter passwords. Ask the owner for a link without one.");
        if (has(m, "Private video|video is private")) return new Trouble("Private video", "The uploader has made this video private.", "If it's yours, set it to Unlisted. Otherwise look for another upload.");
        if (has(m, "in your country|geo.?restrict|your location|your region|not available from your")) return new Trouble("Not available here", "The uploader or the site has blocked this in your country.", OTHER);
        if (has(m, "logged.in|login required|log in|sign in|registered users|--cookies|HTTP Error 401|subscribers? only")) return new Trouble("Sign-in needed", cap(name) + " only shows this to people who are signed in. This app doesn't sign in.",
                "If it's yours, make it public, or download it from the site itself. Otherwise look for the same song elsewhere.");
        if (has(m, "is live|live event|livestream")) return live(site);
        if (has(m, "Video unavailable|has been removed|no longer available|account.*terminated")) return new Trouble("Video unavailable", "This video was removed, or the link is incomplete.", "Copy the link again, or look for another upload.");
        if (has(m, "Nothing was found|No results")) return new Trouble("Nothing found", "The search gave no results.", "Try fewer or different words.");
        if (has(m, "HTTP Error (404|410)|not found")) return new Trouble("Not found", cap(name) + " has nothing at this link. It was removed or is private, or the link is incomplete.",
                "Copy the link again." + (name.equals("SoundCloud") ? " For a private track, use the whole link from its Share button." : ""));
        if (has(m, "Unsupported URL|There are no songs")) return site.tested()
                ? new Trouble("Not a song page", "There is no song, album or playlist at this link.", "Open the song, album or playlist itself on " + name + ", and copy that page's link.")
                : new Trouble("Nothing to save", "The app found no audio on this page. " + cap(name) + " may not be supported.", "If the page has a player, open the song itself and copy that page's link. Otherwise look for it on another site.");
        if (has(m, "report this issue|Unable to extract|Failed to parse|Unexpected API")) return new Trouble("Can't read " + name, cap(name) + " has changed, and the engine (yt-dlp) can't read it at the moment.",
                "Press Update engine at the top right, then Try again. If that doesn't help, a later update may. Until then, look for the song on another site.");
        return new Trouble("Couldn't load", m.isBlank() ? name + " gave no reason." : m, "Press Update engine at the top right, then Try again. " + (yt ? "YouTube changes often" : "Sites change often") + ", and an old engine is the usual cause.");
    }

    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
    private static boolean has(String m, String re) { return Pattern.compile(re, Pattern.CASE_INSENSITIVE).matcher(m).find(); }
}
