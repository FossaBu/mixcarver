package mixcarver;

import mixcarver.Model.*;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/**
 * The plugins the user added, and everything that is asked of them. Each call runs by itself, so one that is slow or broken
 * doesn't hold up the others.
 */
final class Plugins {
    private Plugins() { }

    /** A show of a station. */
    record Show(String name, String link, String about) { }
    /** All shows that are known, and when they were read. */
    record Shows(List<Show> list, long when) { }

    /** What is remembered of a plugin, also of one that was removed, so its links can still say whose they are. */
    private record Known(String name, List<String> opens, List<String> agreed, boolean on, boolean there) { }

    /** For links of stations, so that slow ones don't use up the threads of everything else. */
    static final ExecutorService POOL = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "station"); t.setDaemon(true); return t; });
    static volatile Consumer<String> log = s -> { };

    private static volatile Path dir;
    private static volatile Map<String, Plugin> all = Map.of();    // by id, in order of their names
    private static volatile Map<String, Known> known = Map.of();
    private static volatile Map<String, String> broken = Map.of(); // file name -> why it can't be used
    private static volatile String stamp = "";

    /** Tests have none, unless they name a folder. */
    static void open() {
        String test = System.getProperty("mixcarver.plugins");
        if (test == null && System.getProperty("mixcarver.settings") != null) return;
        open(test != null ? Paths.get(test) : Tools.HOME.resolve("plugins"));
    }
    static void open(Path d) { dir = d; stamp = ""; refresh(); }

    // ------------------------------------------------------------------ the files

    private static Path file(String id) { return dir.resolve(id + Plugin.ENDING); }
    private static Path state() { return dir.resolve("plugins.json"); }

    private static String stamp() {
        StringBuilder b = new StringBuilder();
        if (dir != null && Files.isDirectory(dir)) try (var st = Files.newDirectoryStream(dir)) {
            List<String> l = new ArrayList<>();
            for (Path p : st) if (p.toString().endsWith(Plugin.ENDING) || p.equals(state())) l.add(p.getFileName() + " " + Files.size(p) + " " + Files.getLastModifiedTime(p).toMillis());
            Collections.sort(l);
            for (String s : l) b.append(s).append('\n');
        } catch (IOException | DirectoryIteratorException ignored) { }
        return b.toString();
    }

    /** Reads them again if something changed, for example in another window. True if it did. */
    static synchronized boolean refresh() {
        if (dir == null) return false;
        String now = stamp();
        if (now.equals(stamp)) return false;
        Map<String, Known> k = new LinkedHashMap<>();
        if (Files.exists(state())) try {
            Object o = Json.parse(new String(Files.readAllBytes(state()), StandardCharsets.UTF_8));
            for (String id : Json.obj(o, "plugins").keySet()) {
                Object p = Json.obj(o, "plugins").get(id);
                k.put(id, new Known(YouTube.nz(Json.str(p, "name"), id), strings(p, "opens"), strings(p, "sites"), Json.bool(p, "on"), false));
            }
        } catch (IOException | RuntimeException e) { log.accept("The list of plugins can't be read: " + e.getMessage()); }
        List<Plugin> found = new ArrayList<>();
        Map<String, String> bad = new LinkedHashMap<>();
        if (Files.isDirectory(dir)) try (var st = Files.newDirectoryStream(dir, "*" + Plugin.ENDING)) {
            for (Path p : st) try {
                Plugin x = Plugin.read(p);
                if (!p.equals(file(x.id))) throw new IOException("This file was put here by hand. Add it with Add plugin instead.");
                Plugin had = all.get(x.id); // unchanged ones stay the same, so what they are doing goes on
                found.add(had != null && had.code.equals(x.code) ? had : x);
            } catch (IOException | RuntimeException e) { bad.put(p.getFileName().toString(), e.getMessage()); }
        } catch (IOException | DirectoryIteratorException e) { log.accept("The plugins can't be read: " + e.getMessage()); }
        found.sort(Comparator.comparing((Plugin p) -> p.name, String.CASE_INSENSITIVE_ORDER).thenComparing(p -> p.id));
        Map<String, Plugin> m = new LinkedHashMap<>();
        for (Plugin p : found) {
            m.put(p.id, p);
            Known was = k.get(p.id);
            List<String> agreed = was == null ? List.of() : was.agreed;
            k.put(p.id, new Known(p.name, p.opens, agreed, was != null && was.on && p.beyond(agreed).isEmpty(), true)); // changed by hand: off until the user agrees to its sites
        }
        known = k; all = m; broken = bad; stamp = now;
        return true;
    }

    private static List<String> strings(Object o, String k) { List<Object> l = YouTube.list(o, k); return l == null ? List.of() : l.stream().map(String::valueOf).collect(java.util.stream.Collectors.toList()); }

    private static void keep() throws IOException {
        Map<String, Object> m = new LinkedHashMap<>();
        known.forEach((id, k) -> {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("name", k.name); x.put("opens", k.opens); x.put("sites", k.agreed); x.put("on", k.on);
            m.put(id, x);
        });
        write(state(), Json.write(Map.of("plugins", m)));
        stamp = stamp();
    }

    private static void write(Path to, String s) throws IOException {
        Files.createDirectories(dir);
        Path t = Files.createTempFile(dir, "new", ".tmp");
        try { Files.write(t, s.getBytes(StandardCharsets.UTF_8)); Files.move(t, to, StandardCopyOption.REPLACE_EXISTING); } finally { Files.deleteIfExists(t); }
    }

    static List<Plugin> all() { return List.copyOf(all.values()); }
    static Map<String, String> broken() { return broken; }
    static Plugin get(String id) { return all.get(id); }
    static boolean on(Plugin p) { Known k = known.get(p.id); return k != null && k.on; }
    static List<String> agreed(String id) { Known k = known.get(id); return k == null ? List.of() : k.agreed; }
    static boolean usable() { return dir != null; }
    /** Those that can list their shows. */
    static List<Plugin> stations() { return all().stream().filter(p -> p.shows && on(p)).toList(); }

    /** The user has agreed to what it may reach. */
    static synchronized void add(Plugin p) throws IOException {
        Files.createDirectories(dir);
        write(file(p.id), p.code);
        Files.deleteIfExists(cache(p.id));
        Map<String, Known> k = new LinkedHashMap<>(known);
        k.put(p.id, new Known(p.name, p.opens, p.sites, true, true));
        known = k;
        keep();
        stamp = ""; refresh();
    }

    static synchronized void on(Plugin p, boolean on) throws IOException {
        Map<String, Known> k = new LinkedHashMap<>(known);
        Known was = k.get(p.id);
        k.put(p.id, new Known(p.name, p.opens, was == null ? List.of() : was.agreed, on && p.beyond(was == null ? List.of() : was.agreed).isEmpty(), true));
        known = k;
        keep();
    }

    /** Its name and links are remembered, so what is left of it on the lists can say what it needs. */
    static synchronized void remove(String id) throws IOException {
        Files.deleteIfExists(file(id)); Files.deleteIfExists(cache(id));
        Map<String, Known> k = new LinkedHashMap<>(known);
        Known was = k.get(id);
        if (was != null) k.put(id, new Known(was.name, was.opens, List.of(), false, false));
        known = k;
        keep();
        stamp = ""; refresh();
    }
    static synchronized void removeBroken(String file) throws IOException { Files.deleteIfExists(dir.resolve(file)); stamp = ""; refresh(); }

    // ------------------------------------------------------------------ whose link it is

    /** The one whose links fit best: one that is on before one that is off, and that before one that is gone. */
    private static String whose(String url) {
        String best = null;
        int most = 0;
        for (var e : known.entrySet()) {
            int fits = Plugin.fits(url, e.getValue().opens);
            if (fits > 0) fits += e.getValue().on ? 20000 : e.getValue().there ? 10000 : 0;
            if (fits > most) { most = fits; best = e.getKey(); }
        }
        return best;
    }

    /** What the station behind a link is called, or null if no plugin has to do with it. */
    static String name(String url) {
        if (known.isEmpty()) return null;
        String id = whose(url);
        return id == null ? null : known.get(id).name;
    }

    /** The plugin for a link. */
    static Plugin of(String url) throws Trouble {
        String id = whose(url);
        if (id == null) throw Trouble.noPlugin("this site", false);
        Known k = known.get(id);
        Plugin p = all.get(id);
        if (p == null || !k.on) throw Trouble.noPlugin(k.name, p != null);
        return p;
    }

    /** Plugins that open the same links as this one. Only one of them can have each link. */
    static List<Plugin> rivals(Plugin p) {
        return all().stream().filter(x -> !x.id.equals(p.id) && on(x) && p.opens.stream().anyMatch(o -> x.fits("https://" + o + "/") > 0 || x.opens.stream().anyMatch(y -> p.fits("https://" + y + "/") > 0))).toList();
    }

    // ------------------------------------------------------------------ shows

    private static Path cache(String id) { return dir.resolve(id + ".shows.json"); }

    /** The shows as they were read last time, or null. */
    static Shows kept(Plugin p) {
        try {
            Object o = Json.parse(new String(Files.readAllBytes(cache(p.id)), StandardCharsets.UTF_8));
            List<Show> l = showList(p, Map.of("shows", Objects.requireNonNull(YouTube.list(o, "shows"))));
            return l.isEmpty() ? null : new Shows(l, (long) YouTube.num(o, "when"));
        } catch (IOException | RuntimeException e) { return null; }
    }

    /** Asks the station. soon is called with what is known so far. */
    static Shows shows(Plugin p, Consumer<List<Show>> soon, BooleanSupplier cancel) throws IOException, InterruptedException {
        try {
            List<Show> l = showList(p, p.call("shows", null, x -> { List<Show> s = showList(p, x); if (!s.isEmpty()) soon.accept(s); }, log, cancel));
            if (l.isEmpty()) throw new IOException("The plugin found no shows.");
            long now = System.currentTimeMillis();
            List<Object> out = new ArrayList<>();
            for (Show s : l) { Map<String, Object> m = new LinkedHashMap<>(); m.put("name", s.name); m.put("link", s.link); if (!s.about.isEmpty()) m.put("about", s.about); out.add(m); }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("when", (double) now); m.put("shows", out);
            if (all.get(p.id) == p) try { write(cache(p.id), Json.write(m)); } catch (IOException ignored) { /* then it is read again next time */ }
            return new Shows(l, now);
        } catch (IOException e) { throw Trouble.station(p.name, e); }
    }

    private static List<Show> showList(Plugin p, Object o) {
        List<Show> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Object x : rows(o, "shows", 3000)) {
            String link = link(p, Json.str(x, "link")), name = text(x, "name", 200);
            if (link != null && !name.isEmpty() && seen.add(link)) out.add(new Show(name, link, text(x, "about", 300)));
        }
        out.sort(Comparator.comparing(Show::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    /** A list, either as it is or under a name. */
    private static List<Object> rows(Object o, String k, int most) {
        @SuppressWarnings("unchecked") List<Object> l = o instanceof List<?> x ? (List<Object>) x : YouTube.list(o, k);
        return l == null ? List.of() : l.size() > most ? l.subList(0, most) : l;
    }
    private static String text(Object o, String k, int most) {
        String s = Json.str(o, k);
        s = s == null ? "" : s.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        return s.length() > most ? s.substring(0, most).trim() : s;
    }
    /** A link of this plugin, or null. Anything else would be read by another one, or not at all. */
    private static String link(Plugin p, String s) { return s != null && s.length() < 1000 && p.fits(s = s.trim()) > 0 && s.startsWith("https://") ? s : null; }
    private static String picture(Plugin p, Object o) {
        String s = Json.str(o, "picture");
        try { return s != null && s.startsWith("https://") && Plugin.within(URI.create(s.trim()).getHost(), p.sites) ? s.trim() : null; } catch (IllegalArgumentException e) { return null; }
    }

    // ------------------------------------------------------------------ a show, or one episode

    static void load(Source s) throws IOException, InterruptedException {
        Plugin p = of(s.url);
        Object o;
        try { o = p.call("list", s.url, x -> { }, log, () -> false); } catch (IOException e) { throw Trouble.station(p.name, e); }
        List<Item> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Object x : rows(o, "episodes", 1000)) {
            String link = link(p, Json.str(x, "link"));
            if (link == null || !seen.add(link)) continue;
            Item it = new Item();
            it.page = it.id = link;
            it.channel = p.name;
            read(p, it, x);
            it.index = items.size() + 1;
            items.add(it);
        }
        String title = text(o, "title", 200), note = text(o, "note", 400);
        if (items.isEmpty()) throw Trouble.stationEmpty(p.name, note.isEmpty() ? (title.isEmpty() ? "This show" : title) + " has no episodes that can be downloaded at the moment." : note);
        String want = link(p, Json.str(o, "wanted"));
        if (items.stream().anyMatch(i -> i.id.equals(want))) s.wantedId = want;
        // Episodes are long, so none is ticked but the one that was asked for
        for (Item it : items) it.checked = items.size() == 1 || it.id.equals(s.wantedId);
        s.single = items.size() == 1 && !Json.bool(o, "show");
        s.playlist = !s.single;
        s.title = !title.isEmpty() ? title : s.single ? items.get(0).rawTitle : YouTube.nz(Site.slug(s.url), p.name);
        s.missed = note.isEmpty() ? null : note;
        s.items = items;
    }

    /** What the list or the episode says about it. */
    private static void read(Plugin p, Item it, Object o) {
        String title = text(o, "title", 300), artist = text(o, "artist", 300), date = text(o, "date", 10);
        if (!title.isEmpty()) it.rawTitle = title;
        if (it.rawTitle.isEmpty()) it.rawTitle = YouTube.nz(Site.slug(it.page), "Episode");
        double d = YouTube.num(o, "duration");
        if (d > 0 && d < 7 * 86400) it.duration = d;
        String pic = picture(p, o);
        if (pic != null && !pic.equals(it.artUrl)) { it.artUrl = it.thumbUrl = pic; it.thumbAsked = it.artAsked = false; }
        if (!it.edited) {
            it.title = it.rawTitle;
            it.artist = artist.isEmpty() ? it.artist.isEmpty() ? p.name : it.artist : artist;
            if (!text(o, "show", 200).isEmpty()) it.album = text(o, "show", 200);
            if (date.matches("\\d{4}(-\\d\\d){0,2}")) it.year = date.substring(0, 4);
        }
        String notes = Json.str(o, "notes");
        if (notes != null && !notes.isBlank()) { notes = notes.replaceAll("[\\p{Cntrl}&&[^\n]]", "").replaceAll("\n{3,}", "\n\n").trim(); it.notes = notes.length() > 4000 ? notes.substring(0, 4000) + "…" : notes; }
    }

    private record Sound(String url, long when) { }
    private static final Map<String, Sound> sounds = new ConcurrentHashMap<>(); // such addresses often stop working after a while
    private static final long FRESH = 5 * 60_000;

    private static Object ask(Plugin p, Item it, BooleanSupplier cancel) throws IOException, InterruptedException {
        Object o = p.call("episode", it.page, x -> { }, log, cancel);
        if (!(o instanceof Map)) throw new IOException("The plugin knows nothing about this episode.");
        String a = Json.str(o, "audio");
        if (a != null) sounds.put(it.page, new Sound(a, System.currentTimeMillis())); else sounds.remove(it.page);
        return o;
    }

    /** Reads the setlist and everything else about one episode. The caller holds its lock. */
    static void details(Item it, BooleanSupplier cancel) throws IOException, InterruptedException {
        Plugin p = of(it.page);
        Object o;
        try { o = ask(p, it, cancel); } catch (IOException e) { throw Trouble.station(p.name, e); }
        read(p, it, o);
        setlist(p, it, o);
        it.locked = Json.str(o, "audio") == null;
        if (it.locked) it.checked = false;
        it.detailed = true;
    }

    private static void setlist(Plugin p, Item it, Object o) {
        boolean rough = "minute".equals(Json.str(o, "times"));
        List<Mark> marks = new ArrayList<>();
        List<String> without = new ArrayList<>();
        List<Mark> every = new ArrayList<>();
        for (Object x : rows(o, "setlist", 2000)) {
            String artist = text(x, "artist", 300), title = text(x, "title", 300);
            if (title.isEmpty() && artist.isEmpty()) continue;
            boolean timed = x instanceof Map<?, ?> m && m.get("at") instanceof Double;
            double at = YouTube.num(x, "at");
            if (!timed || at < 0 || it.duration > 0 && at >= it.duration) { without.add(artist.isEmpty() ? title : title.isEmpty() ? artist : artist + " - " + title); at = Double.NaN; }
            Mark m = new Mark(at, artist.isEmpty() ? it.by() : artist, title.isEmpty() ? "Unknown" : title);
            m.label = text(x, "label", 200);
            every.add(m);
            if (!Double.isNaN(at)) marks.add(m);
        }
        marks.sort(Comparator.comparingDouble(m -> m.start));
        apart(marks, it.duration);
        it.lists.clear(); it.use = null;
        if (marks.size() >= 2) { it.use = p.name + (rough ? Tracklist.ROUGH : " setlist"); it.lists.put(it.use, marks); Tracklist.rest(it, p.name, every); }
        else for (Mark m : marks) without.add(0, m.display());
        it.tracklist = without;
    }

    /** Songs noted in the same minute would have no length, so they share the time until the next one. */
    private static void apart(List<Mark> l, double end) {
        for (int i = 0; i < l.size(); ) {
            int j = i + 1;
            while (j < l.size() && l.get(j).start - l.get(i).start < 1) j++;
            double next = j < l.size() ? l.get(j).start : end > l.get(i).start ? end : l.get(i).start + 60 * (j - i), step = Math.min(60, (next - l.get(i).start) / (j - i));
            for (int k = i + 1; k < j; k++) l.get(k).start = Math.floor(l.get(i).start + step * (k - i));
            i = j;
        }
    }

    /** The address of its sound right now. */
    private static String sound(Plugin p, Item it, boolean again, BooleanSupplier cancel) throws IOException, InterruptedException {
        Sound s = sounds.get(it.page);
        if (s == null || again || System.currentTimeMillis() - s.when > FRESH) { ask(p, it, cancel); s = sounds.get(it.page); }
        if (s == null) throw Trouble.stationEmpty(p.name, "The station doesn't offer this episode for listening, or not any more.");
        return s.url;
    }

    static Path download(Item it, Path dir, BiConsumer<String, Double> status, BooleanSupplier cancel) throws IOException, InterruptedException {
        Plugin p = of(it.page);
        status.accept("Starting the download…", -1.0);
        try {
            for (boolean again = false; ; again = true) {
                String url = sound(p, it, again, cancel);
                if (Plugin.pieces(url)) return pieces(p, url, dir, 0, status, cancel);
                try { return p.fetch(url, dir, 0, status, cancel); }
                catch (Plugin.Refused e) { if (again) throw e; } // its address may have been too old
            }
        } catch (IOException e) { throw Trouble.station(p.name, e); }
    }

    /** The beginning, to hear what it is. */
    static Path start(Item it, Path dir, int seconds, BooleanSupplier cancel) throws IOException, InterruptedException {
        Plugin p = of(it.page);
        try {
            String url = sound(p, it, false, cancel);
            return Plugin.pieces(url) ? pieces(p, url, dir, seconds, (s, d) -> { }, cancel) : p.fetch(url, dir, 320 * 125L * (seconds + 2) + 300_000, (s, d) -> { }, cancel);
        } catch (IOException e) { throw Trouble.station(p.name, e); }
    }

    /** ffmpeg puts the pieces together. seconds is 0 for all of it. */
    private static Path pieces(Plugin p, String url, Path dir, int seconds, BiConsumer<String, Double> status, BooleanSupplier cancel) throws IOException, InterruptedException {
        Path out = dir.resolve("audio.mka");
        List<String> c = new ArrayList<>(List.of(Tools.need("ffmpeg").toString(), "-hide_banner", "-loglevel", "error", "-nostdin", "-y", "-protocol_whitelist", "http,https,tcp,tls,crypto", "-rw_timeout", "30000000", "-i", p.direct(url)));
        if (seconds > 0) c.addAll(List.of("-t", String.valueOf(seconds)));
        c.addAll(List.of("-map", "0:a:0", "-c", "copy", "-progress", "pipe:1", out.toString()));
        Tools.run(c, l -> { if (l.matches("out_time_us=\\d+")) status.accept("Got " + Exporter.hms(Long.parseLong(l.substring(12)) / 1e6), -1.0); }, cancel);
        return out;
    }

    private static final int PAUSE = Integer.getInteger("mixcarver.plugin.pause", 10); // tenths of a second, to be easy on the station

    /** Fills in the details of a show's episodes one after another, so they can be searched for songs. */
    static void names(List<Item> all, Consumer<Item> each, BooleanSupplier cancel) throws InterruptedException {
        for (Item it : all) {
            if (cancel.getAsBoolean()) return;
            if (it.detailed) continue;
            try { YouTube.ensureDetails(it, cancel); each.accept(it); for (int i = 0; i < PAUSE && !cancel.getAsBoolean(); i++) Thread.sleep(100); }
            catch (Trouble e) { if (e.stop) return; } catch (IOException ignored) { /* it says so when it is chosen */ }
        }
    }
}
