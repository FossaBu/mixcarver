package mixcarver;

import mixcarver.Model.*;
import java.util.*;

/** Tracklists: reading them, naming cuts after them, and keeping them. With "live", also from real pages, which needs a connection: TracklistTest [live] */
public final class TracklistTest {
    static int bad;
    static void ok(String what, boolean yes) { System.out.println((yes ? "ok    " : "WRONG ") + what); if (!yes) bad++; }
    static void list(String what, String text, String... want) { List<String> l = Tracklist.untimed(text); ok(what + ": " + l, l.equals(List.of(want))); }
    static Item mix(double length) { Item i = new Item(); i.id = "x"; i.page = "https://www.mixcloud.com/a/b/"; i.channel = "Host"; i.rawTitle = "Mix"; i.duration = length; i.detailed = true; return i; }
    static Map<String, Object> part(Object... kv) { Map<String, Object> m = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]); return m; }

    public static void main(String[] a) throws Exception {
        list("numbered", "My mix\n\n1. One - Song\n2. Two - Song\n3. Three\n4. Four - A - B\n5) Five - Song\n\nThanks", "One - Song", "Two - Song", "Three", "Four - A - B", "Five - Song");
        list("under a heading", "Hello there\nTracklist:\n\nPlain name\nA – B\nAnother\n\nFollow me on everything", "Plain name", "A – B", "Another");
        list("dashes only", "A - 1\nB - 2\nC - 3\nD - 4\nE - 5", "A - 1", "B - 2", "C - 3", "D - 4", "E - 5");
        list("too few to be sure", "A - 1\nB - 2\nBooking - Jane");
        list("links", "Facebook - facebook.com/x\nInstagram - www.instagram.com/x\nSoundcloud - https://soundcloud.com/x\nSpotify - open.spotify.com/x\nWeb - x.org\nMail - me@x.org");
        list("a story", "This is a mix I made in the summer.\nIt was a good time.\n\nEnjoy it, and tell your friends.\nSee you soon.\nThe end.\nReally.");
        list("nothing", null);

        List<Mark> colon = Timestamps.parse("00:00: A - One\n2:59: B - Two\n1:07:33: C - Three", 7200, "Host");
        ok("a colon after the time: " + colon.stream().map(m -> m.start + " " + m.display()).toList(), colon.size() == 3 && colon.get(2).start == 4053 && colon.get(1).artist.equals("B") && colon.get(1).title.equals("Two"));

        Item i = mix(3600);
        Tracklist.mixcloud(i, List.of(part("artistName", "A", "songName", "One", "startSeconds", 0.0), part("chapter", "UNKNOWN", "startSeconds", 600.0), part("artistName", "B", "songName", "Two", "startSeconds", 1200.0), part("artistName", "C", "songName", "Late", "startSeconds", 9000.0)));
        ok("times: " + i.marks().stream().map(Mark::display).toList(), i.use.equals("Mixcloud") && i.marks().size() == 3 && i.marks().get(1).title.equals("Unknown") && i.marks().get(2).start == 1200);
        ok("cut at once", i.cut() && Tracklist.rough(i.use)); i.cutChoice = false; ok("or not, when asked", !i.cut()); i.cutChoice = null;
        ok("shown with times: " + Tracklist.text(i).replace("\n", " | "), Tracklist.text(i).contains("Late"));
        i = mix(3600);
        Tracklist.mixcloud(i, List.of(part("artistName", "A", "songName", "One", "startSeconds", null), part("artistName", "B", "songName", "Two", "startSeconds", null), part("artistName", "C", "songName", "Three", "startSeconds", null)));
        ok("without times: " + i.tracklist, i.use == null && i.tracklist.equals(List.of("A - One", "B - Two", "C - Three")));
        String li = "<li class=\"x\" data-time=\"%s\"%s><button data-detail-seek=\"1\">0:00<span>Play</span></button>%s<span></span></li>", song = "<span class=\"y\" title=\"t\"><span>%s</span> \u2013 %s</span>", gap = "<span>Unknown</span>";
        String rows = "<li><span>1</span>" + song.formatted("A &amp; B", "One (It&#039;s)") + "</li>" + li.formatted(300, "", song.formatted("C", "Two")) + li.formatted(400, " data-gap", gap) + li.formatted(520, "", song.formatted("D", "Three - Live")) + li.formatted(700, " data-gap", gap) + li.formatted(1500, "", song.formatted("E", "Four"));
        i = mix(3600); i.page = "https://hearthis.at/a/b/"; Tracklist.mixcloud(i, Tracklist.hearthis("<ol id=\"q\" data-detail-tracklist>" + rows + "</ol><li data-time=\"9\">no</li>"));
        ok("HearThis.at: " + Tracklist.text(i).replace("\n", " | "), i.marks().stream().map(m -> (int) m.start + " " + m.artist + " - " + m.title).toList().equals(List.of("0 A & B - One (It's)", "300 C - Two", "520 D - Three - Live", "700 " + i.by() + " - Unknown", "1500 E - Four")) && i.cut());
        i = mix(3600); Tracklist.mixcloud(i, Tracklist.hearthis("<ol data-detail-tracklist>" + li.formatted(0, " data-gap", gap) + li.formatted(2400, "", song.formatted("C", "Two")) + "</ol>"));
        ok("mostly unknown: offered, not cut", i.marks().size() == 2 && !i.cut()); ok("no list on the page", Tracklist.hearthis("<p>nothing</p>").isEmpty());
        i = mix(3600); Tracklist.mixcloud(i, List.of(part("artistName", "A", "songName", "One", "startSeconds", null), part("artistName", "B", "songName", "Two", "startSeconds", null), part("artistName", "C", "songName", "Three", "startSeconds", null)));
        i.detailed = true; ok("spread evenly", Tracklist.spread(i) && i.marks().stream().map(m -> (int) m.start + " " + m.display()).toList().equals(List.of("0 A - One", "1200 B - Two", "2400 C - Three")) && i.cut() && Tracklist.even(i.use) && !Tracklist.spread(i) && Tracklist.tag(i).equals("Tracklist: 3 songs") && Tracklist.text(i).equals("1. A - One\n2. B - Two\n3. C - Three"));
        i.lists.clear(); i.use = null; i.cutChoice = false; ok("not when it was switched off", !Tracklist.spread(i)); i.cutChoice = null; i.duration = 620; i.tracklist = new ArrayList<>(java.util.Collections.nCopies(40, "X - Y")); ok("not if they are too close", !Tracklist.spread(i)); i.tracklist = List.of("A - One", "B - Two", "C - Three");
        Item some = mix(3600); Tracklist.mixcloud(some, List.of(part("artistName", "A", "songName", "One", "startSeconds", 0.0), part("artistName", "B", "songName", "Two", "startSeconds", 600.0), part("artistName", "C", "songName", "Three", "startSeconds", null), part("artistName", "D", "songName", "Four", "startSeconds", 1000.0), part("artistName", "E", "songName", "Five", "startSeconds", null)));
        ok("some without: " + some.lists.keySet(), some.use.equals("Mixcloud") && some.marks().size() == 3 && some.lists.get("Mixcloud (rest evenly spaced)").stream().map(m -> (int) m.start).toList().equals(List.of(0, 600, 800, 1000, 2300)));
        Item none = mix(3600);
        Tracklist.mixcloud(none, List.of(part("chapter", "UNKNOWN", "startSeconds", 0.0), part("chapter", "UNKNOWN", "startSeconds", 60.0))); Tracklist.mixcloud(none, null);
        ok("nothing known, nothing offered", none.lists.isEmpty() && none.tracklist.isEmpty());

        List<Cutter.Row> r = new ArrayList<>();
        Cutter.Row first = new Cutter.Row(null, 0, "Host", "Track 1"), third = new Cutter.Row(null, 900, "Host", "Track"), second = new Cutter.Row(null, 500, "Host", "Track"), more = new Cutter.Row(null, 1500, "Host", "Track"), last = new Cutter.Row(null, 2000, "Host", "Track");
        r.add(first); ok("the start gets the first song", Tracklist.next(r, first, i.tracklist, "Host") && first.artist.equals("A") && first.title.equals("One"));
        r.add(third); ok("then the next", Tracklist.next(r, third, i.tracklist, "Host") && third.title.equals("Two"));
        r.add(second); ok("a cut in between takes nobody's name", !Tracklist.next(r, second, i.tracklist, "Host") && second.title.equals("Track"));
        r.add(more); ok("and it goes on after it", Tracklist.next(r, more, i.tracklist, "Host") && more.title.equals("Three"));
        r.add(last); ok("until the list ends", !Tracklist.next(r, last, i.tracklist, "Host"));
        Tracklist.give(r, second, 1, i.tracklist, "Host"); ok("a name can be moved", second.title.equals("Two") && third.listed == -1 && third.title.equals("Track"));
        for (Cutter.Row x : r) x.listed = -1;
        r.sort(Comparator.comparingDouble(x -> x.start)); Tracklist.match(r, i.tracklist);
        ok("found again later", first.listed == 0 && second.listed == 1 && more.listed == 2);

        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("tracklist-test");
        Source s = new Source("https://www.mixcloud.com/a/b/", "Mix"); s.items = new ArrayList<>(List.of(i));
        @SuppressWarnings("unchecked") Map<String, Object> kept = (Map<String, Object>) Json.parse(Json.write(Session.source(s, null, null, new HashMap<>())));
        ok("kept for next time", new Session(dir).source(kept).items.get(0).tracklist.equals(i.tracklist));
        Exporter.deleteTree(dir);

        if (a.length > 0) {
            var pool = java.util.concurrent.Executors.newFixedThreadPool(4);
            List<java.util.concurrent.Future<Item>> f = new ArrayList<>();
            String[] links = {"https://www.mixcloud.com/CrackMagazine/freedom-in-jazz-mixed-by-leroy-burgess/", "https://www.mixcloud.com/jazzspastiks/atcq-a-jazz-spastiks-mix/", "https://hearthis.at/djmnmlstc/oldschooldnb/", "https://hearthis.at/soulsideradio/2019-podcast-soulside-radio-dj-stady-exclusive-guest-session/", "https://hearthis.at/edmliveset/angerfist-live-defqon1-weekend-festival-2017-netherlands-full-set/"};
            for (String l : links) f.add(pool.submit(() -> { Source x = YouTube.source(l); YouTube.load(x); Item it = x.items.get(0); YouTube.ensureDetails(it, () -> false); return it; }));
            for (String w : new String[]{"mixcloud:essential mix", "soundcloud:mix tracklist", "youtube:deep house mix tracklist"}) {
                Source x = YouTube.source(w.substring(w.indexOf(':') + 1), false, List.of(Search.In.valueOf(w.substring(0, w.indexOf(':')).toUpperCase(Locale.ROOT)))); YouTube.load(x);
                for (Item it : x.items.stream().filter(q -> q.duration > 1200).limit(6).toList()) f.add(pool.submit(() -> { YouTube.ensureDetails(it, () -> false); return it; }));
            }
            int times = 0, names = 0;
            for (var x : f) try {
                Item it = x.get();
                if (it.lists.containsKey("Mixcloud")) times++; if (!it.tracklist.isEmpty()) names++;
                System.out.println("      " + it.site().name() + ", " + it.rawTitle + ": using " + it.use + " " + it.marks().size() + ", cut " + it.cut() + ", list " + it.tracklist.size() + " " + it.tracklist.stream().limit(3).toList());
            } catch (java.util.concurrent.ExecutionException e) { System.out.println("      " + e.getCause()); }
            ok(times + " with Mixcloud's times, " + names + " with a list alone", times >= 2 && names >= 1);
        }
        System.out.println(bad == 0 ? "ALL FINE" : bad + " WRONG");
        System.exit(bad);
    }
}
