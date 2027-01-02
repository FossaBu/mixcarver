package mixcarver;

import mixcarver.Model.*;

import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** What is played in a mix, according to its page: the list Mixcloud or HearThis.at has for it, or one without times in a description. */
final class Tracklist {
    private Tracklist() { }

    /** The names of these sites' times under "using". They are often a few seconds off, so the app says to check them. */
    static final String MIXCLOUD = "Mixcloud", HEARTHIS = "HearThis.at";
    /** The end of the name of a station's setlist that only says the minute. It is treated the same way. */
    static final String ROUGH = " (to the minute)";
    static boolean rough(String use) { return use != null && (use.equals(MIXCLOUD) || use.equals(HEARTHIS) || use.endsWith(ROUGH)); }
    /** What to say about such times: how far off they can be. */
    static String off(String use) { return use.endsWith(ROUGH) ? "up to a minute" : "a few seconds"; }
    static String whose(String use) { return use.endsWith(ROUGH) ? use.substring(0, use.length() - ROUGH.length()) : use; }
    private static final int MANY = 500, LONGEST = 160;
    /** The end of the names of lists whose times are made up, for songs that have none. */
    private static final String EVEN = " evenly spaced)", ALL = "Tracklist (" + EVEN.trim(), REST = " (rest" + EVEN;
    static boolean even(String use) { return use != null && use.endsWith(EVEN.trim()); }
    static boolean all(String use) { return ALL.equals(use); }


    /** Adds what can be found out about a mix that has just been read. */
    static void read(Item it, String description) throws InterruptedException {
        it.tracklist = new ArrayList<>();
        if (it.duration < Model.LONG) return;
        if (it.page != null && it.site().name().equals("Mixcloud")) try { mixcloud(it, ask(it.page)); } catch (IOException | RuntimeException ignored) { /* a bonus: the mix itself can be used without it */ }
        if (it.page != null && it.site().name().equals(HEARTHIS) && it.lists.isEmpty()) try { String url = it.page; take(it, HEARTHIS, hearthis(get(url))); } catch (IOException | RuntimeException ignored) { /* the same here */ }
        if (it.tracklist.isEmpty() && it.lists.isEmpty()) it.tracklist = untimed(description);
    }

    // ------------------------------------------------------------------ songs without a time

    /** Gives a mix whose songs have no times cuts to start from. Only done once the user looks at it, so nothing is cut at guesses unseen. True if it has them now. */
    static boolean spread(Item it) {
        if (!it.detailed || it.locked || it.cutChoice != null || !it.lists.isEmpty() || it.duration < Model.LONG || it.tracklist.size() < 2) return false;
        List<Mark> l = new ArrayList<>();
        for (String s : it.tracklist) { String[] at = Timestamps.splitArtist(s); l.add(new Mark(Double.NaN, at == null ? it.by() : at[0], at == null ? s : at[1])); }
        if (!fill(l, it.duration)) return false;
        it.lists.put(ALL, l); it.use = ALL;
        return true;
    }

    /** Offers a second list for a mix where only some songs have a time: the others, NaN here, go evenly in between. */
    static void rest(Item it, String whose, List<Mark> every) {
        if (every.stream().noneMatch(m -> Double.isNaN(m.start))) return;
        List<Mark> l = new ArrayList<>();
        for (Mark m : every) { Mark c = new Mark(m.start, m.artist, m.title); c.label = m.label; l.add(c); }
        if (fill(l, it.duration)) it.lists.put(whose + REST, l);
    }

    /** False if the songs would be less than 20 seconds apart, or the known ones aren't in order. */
    private static boolean fill(List<Mark> l, double end) {
        double from = 0;
        for (int i = 0; i < l.size(); ) {
            int j = i;
            while (j < l.size() && Double.isNaN(l.get(j).start)) j++;
            double to = j < l.size() ? l.get(j).start : end;
            if (to < from) return false;
            if (j > i) {
                int first = i == 0 ? 0 : 1; // the first song starts the mix, the others come after the known one before them
                double step = (to - from) / (j - i + first);
                if (step < 20) return false;
                for (int k = i; k < j; k++) l.get(k).start = Math.floor(from + step * (k - i + first));
            }
            from = to; i = j + 1;
        }
        return true;
    }

    // ------------------------------------------------------------------ Mixcloud

    /** The parts of a mix as the uploader named them, or as Mixcloud recognised them. */
    private static List<Object> ask(String page) throws IOException, InterruptedException {
        String[] p = URI.create(page).getPath().split("/");
        if (p.length < 3) return null;
        String q = "{ cloudcastLookup(lookup: {username: " + Json.write(p[1]) + ", slug: " + Json.write(p[2]) + "}) { sections { ... on TrackSection { artistName songName startSeconds } ... on ChapterSection { chapter startSeconds } } } }";
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("query", q);
        Object o = Json.parse(post("https://app.mixcloud.com/graphql", Json.write(m)));
        return YouTube.list(Json.obj(Json.obj(o, "data"), "cloudcastLookup"), "sections");
    }

    static void mixcloud(Item it, List<Object> parts) { take(it, MIXCLOUD, parts); }

    private static final Pattern ROW = Pattern.compile("<li\\b([^>]*)>(.*?)</li>", Pattern.DOTALL), AT = Pattern.compile("data-time=\"(\\d{1,6})\""), SONG = Pattern.compile("<span[^>]*\\btitle=\"[^\"]*\"[^>]*>(?:\\s*<span[^>]*>(.*?)</span>)?(.*?)</span>", Pattern.DOTALL);
    private static final int GAP = 180;

    /** The list on a page of HearThis.at, in the same form. Its song recognition leaves gaps: a short one belongs to the song before it, a long one is a song it didn't know. */
    static List<Object> hearthis(String html) {
        List<Object> parts = new ArrayList<>();
        int from = html.indexOf(" data-detail-tracklist"), to = from < 0 ? -1 : html.indexOf("</ol>", from);
        if (to < 0) return parts;
        List<String[]> rows = new ArrayList<>(); // time or null, artist, song or null for a gap
        for (Matcher m = ROW.matcher(html.substring(from, to)); m.find() && rows.size() < 2 * MANY; ) {
            Matcher t = AT.matcher(m.group(1)), s = SONG.matcher(m.group(2));
            boolean gap = m.group(1).contains("data-gap") || !s.find();
            rows.add(new String[]{t.find() ? t.group(1) : null, gap || s.group(1) == null ? "" : text(s.group(1)), gap ? null : text(s.group(2)).replaceFirst("^[\\s\\u2013-]+", "")});
        }
        for (int i = 0; i < rows.size(); i++) {
            String[] r = rows.get(i), next = i + 1 < rows.size() ? rows.get(i + 1) : null;
            if (r[2] == null && i > 0 && (r[0] == null || next != null && next[0] != null && Integer.parseInt(next[0]) - Integer.parseInt(r[0]) < GAP)) continue;
            Map<String, Object> m = new HashMap<>();
            if (r[2] == null) m.put("chapter", "UNKNOWN"); else { m.put("artistName", r[1]); m.put("songName", r[2]); }
            if (r[0] != null) m.put("startSeconds", Double.valueOf(r[0]));
            parts.add(m);
        }
        return parts;
    }

    private static String text(String html) { return html.replaceAll("<[^>]*>", "").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'").replace("&nbsp;", " ").replace("&amp;", "&").trim(); }

    /** Takes over a site's list: the times if it has them, and the names without one. */
    private static void take(Item it, String whose, List<Object> parts) {
        if (parts == null) return;
        List<Mark> marks = new ArrayList<>();
        List<Mark> every = new ArrayList<>();
        List<String> names = new ArrayList<>();
        boolean all = true, known = false;
        for (Object o : parts) {
            if (!(o instanceof Map<?, ?> m) || names.size() >= MANY) continue;
            String artist = tidy(Json.str(o, "artistName")), song = tidy(Json.str(o, "songName"));
            if (song.isEmpty()) song = tidy(Json.str(o, "chapter"));
            boolean none = song.isEmpty() || song.equals("UNKNOWN");
            known |= !none;
            Mark k = new Mark(0, none || artist.isEmpty() ? it.by() : artist, none ? "Unknown" : song);
            names.add(none ? "Unknown" : artist.isEmpty() ? song : artist + " - " + song);
            Mark open = new Mark(Double.NaN, k.artist, k.title); every.add(open);
            if (m.get("startSeconds") instanceof Number s) k.start = s.doubleValue();
            else if (names.size() > 1) { all = false; continue; } // the first one starts the mix, also if nobody wrote that down
            if (k.start < 0 || it.duration > 0 && k.start >= it.duration - 1 || !marks.isEmpty() && k.start < marks.get(marks.size() - 1).start + 1) { all = false; continue; }
            marks.add(k); open.start = k.start;
        }
        if (!known) return; // a list of nothing but "Unknown" is no help
        if (marks.size() >= 2) {
            it.lists.put(whose, marks);
            if (it.use == null) { it.use = whose; if (it.cutChoice == null && mostlyUnknown(marks, it.duration)) it.cutChoice = false; }
            rest(it, whose, every);
        }
        if (names.size() >= 2 && (!all || marks.size() < 2)) it.tracklist = names;
    }

    /** Cutting such a mix would mostly give files without a name, so that is left to the user. */
    static boolean mostlyUnknown(List<Mark> l, double end) {
        double lost = 0;
        for (int i = 0; i < l.size(); i++) if (l.get(i).title.equals("Unknown")) lost += (i + 1 < l.size() ? l.get(i + 1).start : end) - l.get(i).start;
        return lost > end / 2;
    }

    private static String tidy(String s) { return s == null ? "" : cut(s.replaceAll("[\\p{Cntrl}\\s]+", " ").trim()); }
    private static String cut(String s) { return s.length() > LONGEST ? s.substring(0, LONGEST).trim() : s; }

    // ------------------------------------------------------------------ descriptions

    private static final Pattern HEAD = Pattern.compile("^\\W*(?:full\\s+)?(?:track\\s*-?\\s*list(?:ing)?|set\\s*-?\\s*list|track\\s*id'?s|tracks(?:\\s+played)?)\\b.{0,40}$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern NUMBER = Pattern.compile("^\\W{0,3}(\\d{1,3})\\s*[.):\\]\\-–—|]?\\s+\\S.*");
    private static final Pattern NOT = Pattern.compile("https?:|www\\.|\\w@\\w|\\.(?:com|net|org|co|fm|tv|ly)\\b", Pattern.CASE_INSENSITIVE);

    /** The songs listed in a text that has no times, or an empty list. Only lines that belong together count, and they have to look like songs: numbered, "Artist - Title", or under a heading. */
    static List<String> untimed(String text) {
        List<String> best = new ArrayList<>();
        if (text == null) return best;
        List<String> run = new ArrayList<>();
        boolean head = false;
        int blank = 0, number = 0;
        for (String line : (text + "\n\n\n").split("\\R", -1)) {
            String s = line.trim();
            if (s.isEmpty()) {
                blank++;
                if (blank > 1 || head && !run.isEmpty()) { best = longer(best, run, head); if (!run.isEmpty()) head = false; run = new ArrayList<>(); number = 0; }
                continue;
            }
            blank = 0;
            if (s.length() < 60 && HEAD.matcher(s).matches() && Timestamps.splitArtist(s) == null) { best = longer(best, run, head); run = new ArrayList<>(); number = 0; head = true; continue; }
            Matcher m = NUMBER.matcher(s);
            int n = m.matches() ? Integer.parseInt(m.group(1)) : 0;
            boolean next = n > 0 && (n == number + 1 || run.isEmpty() && n <= 1);
            String name = Timestamps.clean(s);
            boolean song = s.length() <= LONGEST && !name.isEmpty() && !NOT.matcher(s).find() && (next || head || Timestamps.splitArtist(name) != null);
            if (!song) { best = longer(best, run, head); run = new ArrayList<>(); number = 0; head = false; continue; }
            if (next) number = n;
            if (run.size() < MANY) run.add(name);
        }
        return best;
    }

    private static List<String> longer(List<String> best, List<String> run, boolean head) { return run.size() >= (head ? 3 : 5) && run.size() > best.size() ? run : best; }

    // ------------------------------------------------------------------ naming cuts

    /** Finds the names that are in use, for cuts made earlier. */
    static void match(List<Cutter.Row> rows, List<String> names) {
        int from = 0;
        for (Cutter.Row r : rows) for (int i = from; i < names.size(); i++) if (same(r, names.get(i))) { r.listed = i; from = i + 1; break; }
    }
    private static boolean same(Cutter.Row r, String name) { return name.equalsIgnoreCase(r.title) || name.equalsIgnoreCase(r.artist + " - " + r.title); }

    /** Gives a new cut the song that comes after the one before it, unless that is already further on. False if there is none left for it. */
    static boolean next(List<Cutter.Row> rows, Cutter.Row n, List<String> names, String by) {
        int before = -1;
        for (Cutter.Row r : rows) if (r != n && r.start < n.start) before = Math.max(before, r.listed);
        int i = before + 1;
        if (i >= names.size() || rows.stream().anyMatch(r -> r.listed == i)) return false;
        name(n, i, names, by);
        return true;
    }

    /** Names a cut after a song on the list. If another cut had it, that one goes without, unless its name was changed by hand. */
    static void give(List<Cutter.Row> rows, Cutter.Row r, int i, List<String> names, String by) {
        for (Cutter.Row x : rows) if (x != r && x.listed == i) {
            x.listed = -1;
            if (same(x, names.get(i))) { x.artist = by; x.title = "Track"; }
        }
        name(r, i, names, by);
    }

    private static void name(Cutter.Row r, int i, List<String> names, String by) {
        String[] at = Timestamps.splitArtist(names.get(i));
        r.listed = i; r.artist = at == null ? by : at[0]; r.title = at == null ? names.get(i) : at[1];
    }

    /** A few words that say what is known about the songs in it, or "" if that is nothing. */
    static String tag(Item it) {
        if (even(it.use) && it.marks().size() >= 2) return "Tracklist: " + it.marks().size() + " songs";
        if (!it.tracklist.isEmpty() && it.marks().size() < 2) return "Tracklist: " + it.tracklist.size() + " songs";
        return it.marks().size() >= 2 ? "Track times: " + it.marks().size() : it.notes.isEmpty() ? "" : "Show notes";
    }

    /** The list as text, for showing and copying: with times if there are any. */
    static String text(Item it) {
        StringBuilder b = new StringBuilder();
        List<Mark> timed = it.marks().size() >= 2 ? it.marks() : null;
        if (timed != null && even(it.use)) for (int i = 0; i < timed.size(); i++) b.append(i + 1).append(". ").append(timed.get(i).display()).append('\n');
        else if (timed == null) for (int i = 0; i < it.tracklist.size(); i++) b.append(i + 1).append(". ").append(it.tracklist.get(i)).append('\n');
        else {
            Set<String> shown = new HashSet<>(List.of("Unknown"));
            for (Mark m : timed) { shown.add(m.display()); shown.add(m.title); b.append(Timestamps.show(m.start)).append(' ').append(m.title.equals("Unknown") ? m.title : m.display()).append('\n'); }
            StringBuilder rest = new StringBuilder();
            for (String s : it.tracklist) if (!shown.contains(s)) rest.append(s).append('\n');
            if (rest.length() > 0) b.append("\nWithout a time:\n").append(rest);
        }
        if (!it.notes.isEmpty()) b.insert(0, it.notes + "\n\n");
        return b.toString().trim();
    }

    private static String get(String url) throws IOException, InterruptedException {
        HttpResponse<String> r = YouTube.HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(java.time.Duration.ofSeconds(10)).header("User-Agent", "Mixcarver").build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (r.statusCode() != 200) throw new IOException("The page answered " + r.statusCode());
        return r.body();
    }
    private static String post(String url, String json) throws IOException, InterruptedException {
        HttpResponse<String> r = YouTube.HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(java.time.Duration.ofSeconds(10)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (r.statusCode() != 200) throw new IOException("Mixcloud answered " + r.statusCode());
        return r.body();
    }
}
