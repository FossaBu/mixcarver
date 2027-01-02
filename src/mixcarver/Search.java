package mixcarver;

import mixcarver.Model.*;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Searching for words, on one site or several at once. YouTube and SoundCloud are asked through yt-dlp, the others have a public search of their own. */
final class Search {
    private Search() { }

    /** Where to look. Lists are playlists, or recordings with several tracks. */
    enum In {
        YOUTUBE("YouTube", true, true), SOUNDCLOUD("SoundCloud", true, false), MIXCLOUD("Mixcloud", true, false), HEARTHIS("HearThis.at", true, false), ARCHIVE("Internet Archive", false, true);
        final String label;
        private final boolean songs, lists;
        In(String l, boolean s, boolean p) { label = l; songs = s; lists = p; }
        boolean has(boolean lists) { return lists ? this.lists : songs; }
        /** For the list of sites, which always shows all of them. */
        String title(boolean lists) { return has(lists) ? label : label + (lists ? " (songs only)" : " (playlists only)"); }
        @Override public String toString() { return label; }
    }

    /** What is looked for. It is kept as the address of a Source: "search:songs:YOUTUBE,MIXCLOUD:the words". */
    record Query(boolean lists, List<In> in, String words) {
        String url() { return "search:" + (lists ? "lists:" : "songs:") + names(in) + ":" + words; }
        String title() { return (lists ? "Playlists: " : "Search: ") + words; }
    }

    static final int ALONE = 20, EACH = 10; // results in one batch, from one site and from each of several
    static final int END = -1; // instead of a number of batches: the site has no more
    private static final int PATIENCE = Integer.getInteger("mixcarver.search", 15), ENGINE = 45; // seconds for a site, and for yt-dlp, which has to start first

    /** Null if it is a link. */
    static Query of(String url) {
        if (url.startsWith("ytsearch")) return new Query(false, List.of(In.YOUTUBE), url.substring(url.indexOf(':') + 1)); // from versions before 2.5
        String[] p = url.split(":", 4);
        if (p.length < 4 || !p[0].equals("search")) return null;
        List<In> in = new ArrayList<>();
        for (In i : In.values()) if (Arrays.asList(p[2].split(",")).contains(i.name())) in.add(i);
        return new Query(p[1].equals("lists"), in, p[3]);
    }

    private static String names(Collection<In> l) { StringJoiner j = new StringJoiner(","); for (In i : l) j.add(i.name()); return j.toString(); }

    // ------------------------------------------------------------------ the sites that are switched on; off is how the settings keep it

    static List<In> all(boolean lists) { List<In> l = new ArrayList<>(); for (In i : In.values()) if (i.has(lists)) l.add(i); return l; }

    static List<In> on(boolean lists, String off) {
        List<In> l = all(lists);
        l.removeIf(i -> Arrays.asList(off.split(",")).contains(i.name()));
        return l.isEmpty() ? all(lists) : l;
    }

    /** Switches a site on or off. The last one stays on. */
    static String flip(In site, boolean lists, String off) {
        Set<In> x = EnumSet.noneOf(In.class);
        for (In i : In.values()) if (Arrays.asList(off.split(",")).contains(i.name())) x.add(i);
        if (!x.remove(site) && on(lists, off).size() > 1) x.add(site);
        return names(x);
    }

    static String label(boolean lists, String off) {
        List<In> l = on(lists, off);
        return l.size() == all(lists).size() ? "All sites" : l.size() == 1 ? l.get(0).label : l.size() + " sites";
    }

    // ------------------------------------------------------------------ the whole song, if its own site only has a part of it

    /** Whether its site gives out a preview or nothing, so that it may be worth looking elsewhere. */
    static boolean partial(Item i) { return i.file == null && (i.preview || i.locked) && !i.site().station(); }

    /** A search for the same song on other sites. A song is looked for on YouTube, a long mix on every site that is switched on. */
    static Source elsewhere(Item i, String off) {
        String title = i.title == null || i.title.isBlank() ? i.rawTitle : i.title, artist = i.artist == null || i.artist.isBlank() ? i.by() : i.artist;
        title = title == null ? "" : title; artist = artist == null ? "" : artist;
        String words = Timestamps.splitArtist(title) != null || title.toLowerCase(Locale.ROOT).contains(artist.toLowerCase(Locale.ROOT)) ? title : artist + " " + title;
        List<In> in = new ArrayList<>(i.duration >= Model.LONG ? on(false, off) : List.of(In.YOUTUBE));
        in.removeIf(x -> x.label.equals(i.site().name()) || x == In.YOUTUBE && i.site().youtube());
        if (in.isEmpty()) in.add(i.site().youtube() ? In.SOUNDCLOUD : In.YOUTUBE);
        Query q = new Query(false, in, words.replaceAll("[\\p{Cntrl}\"\\s]+", " ").trim());
        Source s = new Source(q.url(), q.title());
        s.search = true;
        return s;
    }

    // ------------------------------------------------------------------ looking

    /** What came back, not yet on the list. */
    static final class Batch {
        final List<Item> items = new ArrayList<>();
        final List<Found> found = new ArrayList<>();
        final Map<In, Integer> asked = new EnumMap<>(In.class);
        String missed;
    }
    private record Got(List<Object> list, int raw) { } // raw: before leaving out what can't be saved

    /** The first batch. */
    static void run(Source s) throws IOException, InterruptedException {
        s.asked.clear();
        Batch b = look(s);
        if (b.items.isEmpty() && b.found.isEmpty()) throw Trouble.of(Site.YOUTUBE, null, "No results");
        s.found = new ArrayList<>();
        s.items = new ArrayList<>();
        add(s, b);
    }

    /** Whether there may be more to show. */
    static boolean goesOn(Source s) {
        Query q = of(s.url);
        if (q == null || s.items == null) return false;
        for (In i : q.in) if (batches(s, i) != END) return true;
        return false;
    }

    /** Lists kept by an earlier version don't say how far they go. They have one batch. */
    private static int batches(Source s, In i) { Integer n = s.asked.get(i); return n != null ? n : s.asked.isEmpty() && s.items != null && !s.items.isEmpty() ? 1 : 0; }

    /** Puts a batch at the end of the list, without what is there already, and says how many were new. The lists are replaced, because others may be going through the old ones. */
    static int add(Source s, Batch b) {
        Set<String> have = new HashSet<>();
        for (Item i : s.items) have.add(i.page + " " + i.id);
        for (Found f : s.found) have.add(f.url());
        List<Item> items = new ArrayList<>(s.items);
        List<Found> found = new ArrayList<>(s.found);
        for (Item i : b.items) if (have.add(i.page + " " + i.id)) { items.add(i); i.index = items.size(); }
        for (Found f : b.found) if (have.add(f.url())) found.add(f);
        int fresh = items.size() - s.items.size() + found.size() - s.found.size();
        if (fresh == 0) b.asked.replaceAll((k, v) -> END); // the same ones over and over
        s.asked.putAll(b.asked);
        s.missed = b.missed;
        s.items = items;
        s.found = found;
        return fresh;
    }

    /** The next batch of every site that has more. All are asked at the same time. One that fails or takes too long is named in the batch and asked for the same results next time; it only counts as an error if no other site answered. */
    static Batch look(Source s) throws IOException, InterruptedException {
        Query q = of(s.url);
        int most = q.in.size() > 1 ? EACH : ALONE;
        Map<In, Integer> at = new EnumMap<>(In.class);
        for (In i : q.in) if (batches(s, i) != END) at.put(i, batches(s, i));
        List<In> in = new ArrayList<>(at.keySet());
        Batch b = new Batch();
        ExecutorService ask = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "search"); t.setDaemon(true); return t; });
        List<Got> got = new ArrayList<>();
        List<String> missed = new ArrayList<>();
        try {
            long end = System.nanoTime() + ENGINE * 1_000_000_000L, soon = System.nanoTime() + (PATIENCE + 2) * 1_000_000_000L;
            List<Future<Got>> asked = new ArrayList<>();
            for (In i : in) asked.add(ask.submit(() -> ask(i, q, most, at.get(i), end)));
            for (int n = 0; n < asked.size(); n++) {
                In i = in.get(n);
                boolean engine = i == In.YOUTUBE || i == In.SOUNDCLOUD;
                try {
                    Got g = asked.get(n).get(Math.max(1, (engine ? end + 2_000_000_000L : soon) - System.nanoTime()), TimeUnit.NANOSECONDS);
                    got.add(g);
                    b.asked.put(i, g.raw == 0 ? END : at.get(i) + 1);
                }
                catch (TimeoutException e) { missed.add(i.label); }
                catch (ExecutionException e) {
                    if (q.in.size() == 1 && e.getCause() instanceof IOException x) throw x;
                    missed.add(i.label);
                }
            }
        } finally { ask.shutdownNow(); }

        // The best of each site first, then the second best, and so on
        for (int n = 0; n < most; n++) for (Got g : got) if (n < g.list.size()) { if (g.list.get(n) instanceof Item i) b.items.add(i); else b.found.add((Found) g.list.get(n)); }
        String who = String.join(" and ", missed);
        if (b.items.isEmpty() && b.found.isEmpty() && !missed.isEmpty()) throw Trouble.silent(who);
        b.missed = missed.isEmpty() ? null : who + " didn't answer.";
        return b;
    }

    /** batch: how many the site has given before. */
    private static Got ask(In in, Query q, int most, int batch, long end) throws IOException, InterruptedException {
        List<Object> out = new ArrayList<>(), all = List.of();
        int last = most * (batch + 1);
        String part = (last - most + 1) + ":" + last;
        switch (in) {
            case YOUTUBE: {
                List<String> args = new ArrayList<>(List.of("-J", "--flat-playlist", "--ignore-no-formats-error", "-I", part));
                // The code is what the site's own filter for playlists puts there
                if (q.lists) args.addAll(List.of("--", "https://www.youtube.com/results?sp=EgIQAw%253D%253D&search_query=" + enc(q.words)));
                else args.addAll(List.of("--", "ytsearch" + last + ":" + q.words));
                Object o = YouTube.json(args, () -> System.nanoTime() > end);
                all = entries(o, "entries");
                if (!q.lists) { List<Item> l = new ArrayList<>(); if (YouTube.list(o, "entries") != null) YouTube.collect(o, l, true, new int[1]); l.removeIf(i -> i.duration <= 0); out.addAll(l); break; } // live streams have no length and can't be saved
                for (Object e : all) {
                    String id = Json.str(e, "id"), title = Json.str(e, "title");
                    if (id != null && title != null && id.matches("(PL|OLAK5uy_|UU|FL)[A-Za-z0-9_-]+")) out.add(new Found(title, YouTube.who(e, ""), "https://www.youtube.com/playlist?list=" + id));
                }
                break;
            }
            case SOUNDCLOUD:
                all = entries(YouTube.json(List.of("-J", "--flat-playlist", "--ignore-no-formats-error", "-I", part, "--", "scsearch" + last + ":" + q.words), () -> System.nanoTime() > end), "entries");
                for (Object e : all) {
                    Item i = item(Json.str(e, "id"), Json.str(e, "title"), YouTube.who(e, ""), YouTube.num(e, "duration"), YouTube.nz(Json.str(e, "webpage_url"), Json.str(e, "url")));
                    if (i == null) continue;
                    for (Object p : entries(e, "thumbnails")) { String n = String.valueOf(Json.str(p, "id")); if (n.equals("t300x300")) i.thumbUrl = Json.str(p, "url"); if (n.equals("t500x500")) i.artUrl = Json.str(p, "url"); }
                    i.preview = i.duration == 30; // what it gives of songs that need a subscription; reading the song settles it
                    out.add(i);
                }
                break;
            case MIXCLOUD:
                all = entries(get("https://api.mixcloud.com/search/?type=cloudcast&limit=" + most + "&offset=" + (last - most) + "&q=" + enc(q.words)), "data");
                for (Object e : all) {
                    Object by = in(e, "user"), pics = in(e, "pictures");
                    Item i = item(Json.str(e, "key"), Json.str(e, "name"), Json.str(by, "name"), YouTube.num(e, "audio_length"), Json.str(e, "url"));
                    if (i == null) continue;
                    i.thumbUrl = Json.str(pics, "medium"); i.artUrl = YouTube.nz(Json.str(pics, "extra_large"), Json.str(pics, "large"));
                    out.add(i);
                }
                break;
            case HEARTHIS:
                if (get("https://api-v2.hearthis.at/search?page=" + (batch + 1) + "&count=" + most + "&t=" + enc(q.words)) instanceof List<?> l) all = new ArrayList<>(l);
                for (Object e : all) {
                    double sec = 0;
                    try { sec = Double.parseDouble(YouTube.nz(Json.str(e, "duration"), "0")); } catch (NumberFormatException x) { /* shown without a length */ }
                    Item i = item(Json.str(e, "id"), Json.str(e, "title"), Json.str(in(e, "user"), "username"), sec, Json.str(e, "permalink_url"));
                    if (i == null || "1".equals(Json.str(e, "private"))) continue;
                    i.thumbUrl = Json.str(e, "thumb"); i.artUrl = YouTube.nz(Json.str(e, "artwork_url"), i.thumbUrl);
                    out.add(i);
                }
                break;
            case ARCHIVE: {
                String words = q.words.replaceAll("[^\\p{L}\\p{N}]+", " ").trim(); // other signs have a meaning there
                if (words.isEmpty()) break;
                StringBuilder ask = new StringBuilder("mediatype:(audio OR etree) AND NOT access-restricted-item:true AND NOT collection:librivoxaudio"); // etree is where the concerts are; what is only lent out can't be opened
                for (String w : words.toLowerCase(Locale.ROOT).split(" ")) ask.append(" AND (title:").append(w).append(" OR creator:").append(w).append(")");
                Object o = get("https://archive.org/advancedsearch.php?output=json&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&sort%5B%5D=downloads%20desc&rows=" + most + "&page=" + (batch + 1) + "&q=" + enc(ask.toString()));
                all = entries(in(o, "response"), "docs");
                for (Object e : all) {
                    String id = Json.str(e, "identifier");
                    if (id != null && id.matches("[A-Za-z0-9._-]+")) out.add(new Found(YouTube.nz(first(e, "title"), id), YouTube.nz(first(e, "creator"), ""), "https://archive.org/details/" + id));
                }
                break;
            }
        }
        return new Got(out.size() > most ? out.subList(0, most) : out, all.size());
    }

    /** Null if something that matters is missing. */
    private static Item item(String id, String title, String by, double length, String page) {
        if (id == null || title == null || title.isBlank() || page == null || !page.matches("https?://\\S+")) return null;
        Item i = new Item();
        i.id = id; i.rawTitle = title.trim(); i.channel = YouTube.nz(by, ""); i.duration = length; i.page = page;
        YouTube.guessNames(i);
        return i;
    }

    private static Object in(Object o, String k) { return o instanceof Map<?, ?> m ? m.get(k) : null; }
    private static List<Object> entries(Object o, String k) { List<Object> l = YouTube.list(o, k); if (l == null) return List.of(); l = new ArrayList<>(l); l.removeIf(Objects::isNull); return l; }
    private static String first(Object o, String k) { List<Object> l = YouTube.list(o, k); return l == null ? Json.str(o, k) : l.isEmpty() ? null : String.valueOf(l.get(0)); }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    private static Object get(String url) throws IOException, InterruptedException {
        var r = YouTube.HTTP.send(java.net.http.HttpRequest.newBuilder(URI.create(url)).timeout(java.time.Duration.ofSeconds(PATIENCE)).header("User-Agent", "Mixcarver").build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) throw new IOException(URI.create(url).getHost() + " answered " + r.statusCode());
        try { return Json.parse(r.body()); } catch (RuntimeException e) { throw new IOException("Couldn't understand the site's answer."); }
    }
}
