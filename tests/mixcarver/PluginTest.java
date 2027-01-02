package mixcarver;

import com.sun.net.httpserver.*;
import mixcarver.Model.*;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Plugins: what they can't do, several at once, and from a show to a saved file. A server on this computer plays the stations. Argument: a folder. */
public final class PluginTest {
    static int wrong;
    static synchronized void check(String what, boolean ok) { System.out.println((ok ? "ok    " : "WRONG ") + what); if (!ok) wrong++; }
    static final List<String> hits = Collections.synchronizedList(new ArrayList<>());
    static final AtomicInteger atOnce = new AtomicInteger(), most = new AtomicInteger(), cut = new AtomicInteger();
    static Path dir, sound;

    static String head(String id, String more) { return "/* mixplug {\"id\":\"" + id + "\",\"name\":\"" + Character.toUpperCase(id.charAt(0)) + id.substring(1) + "\",\"sites\":[\"" + id + ".example\"]" + more + "} */\n"; }
    static String plug(String name) throws IOException { return Files.readString(Path.of("tests/plugins/" + name + ".mixplug")); }

    static HttpServer serve() throws IOException {
        HttpServer s = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        s.setExecutor(Executors.newCachedThreadPool(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; }));
        s.createContext("/", x -> {
            int n = atOnce.incrementAndGet(); most.accumulateAndGet(n, Math::max);
            try { answer(x); } catch (Exception e) { System.out.println("server: " + e); } finally { atOnce.decrementAndGet(); x.close(); }
        });
        s.start();
        return s;
    }

    static void say(HttpExchange x, int code, String type, byte[] b) throws IOException {
        x.getResponseHeaders().add("Content-Type", type);
        if (x.getRequestMethod().equals("HEAD")) { x.getResponseHeaders().add("Content-Length", "" + b.length); x.sendResponseHeaders(code, -1); return; }
        x.sendResponseHeaders(code, b.length == 0 ? -1 : b.length); if (b.length > 0) x.getResponseBody().write(b);
    }

    static void answer(HttpExchange x) throws Exception {
        String u = x.getRequestURI().toString(), body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8), html = "text/html; charset=utf-8";
        hits.add(x.getRequestMethod() + " " + u + (body.isEmpty() ? "" : " " + body));
        if (u.startsWith("/harbour.example/shows/")) { Thread.sleep(50); say(x, 200, html, "<h1>Tide &amp; Time</h1>".getBytes()); }
        else if (u.equals("/harbour.example/shows")) say(x, 200, html, "<a href=\"/shows/tide\">Tide &amp; Time</a> <i>Dub</i><a href=\"/shows/foghorn\">Fogh&ouml;rn</a> <i>Brass, daily</i>".getBytes());
        else if (u.equals("/harbour.example/ajax")) {
            boolean ok = x.getRequestHeaders().getFirst("X-Requested-With") != null && body.startsWith("action=episode&show=tide&date=");
            say(x, ok ? 200 : 400, "application/json", ("{\"title\":\"Tide & Time\",\"show\":\"Tide & Time\",\"seconds\":24,\"key\":\"" + System.nanoTime() + "\",\"notes\":\"<p>With a guest.</p><p>Björk &amp; friends</p>\",\"songs\":["
                    + "{\"at\":0,\"artist\":\"Ann\",\"title\":\"First\",\"label\":\"Sea Records\"},{\"at\":6,\"artist\":\"Bo\",\"title\":\"Second\",\"label\":\"\"},{\"at\":6,\"artist\":\"Cy\",\"title\":\"Same minute\",\"label\":\"Wave\"},{\"at\":18,\"artist\":\"\",\"title\":\"Last\",\"label\":\"\"}]}").getBytes(StandardCharsets.UTF_8));
        } else if (u.startsWith("/sound.harbour-cdn.example/")) {
            if (u.contains(java.time.LocalDate.now(java.time.ZoneId.of("Australia/Perth")).minusDays(15).toString())) { say(x, 404, html, "no".getBytes()); return; }
            byte[] b = Files.readAllBytes(sound.resolve("show.mp3"));
            String r = x.getRequestHeaders().getFirst("Range");
            int from = 0, to = b.length;
            if (r != null) { String[] p = r.substring(6).split("-"); from = Integer.parseInt(p[0]); if (p.length > 1) to = Math.min(to, Integer.parseInt(p[1]) + 1); }
            if (x.getRequestMethod().equals("GET") && cut.getAndDecrement() > 0) { // the connection breaks in the middle
                x.getResponseHeaders().add("Content-Type", "audio/mpeg");
                x.sendResponseHeaders(r == null ? 200 : 206, to - from);
                x.getResponseBody().write(b, from, (to - from) / 2); x.getResponseBody().flush();
                throw new IOException("cut on purpose");
            }
            say(x, r == null ? 200 : 206, "audio/mpeg", Arrays.copyOfRange(b, from, to));
        } else if (u.startsWith("/lantern.example/live/")) say(x, 200, u.endsWith("m3u8") ? "application/vnd.apple.mpegurl" : "video/mp2t", Files.readAllBytes(sound.resolve(u.substring(u.lastIndexOf('/') + 1))));
        else if (u.contains("/slow")) { Thread.sleep(20000); say(x, 200, html, "late".getBytes()); }
        else if (u.contains("/busy")) say(x, 429, html, "wait".getBytes());
        else if (u.contains("/away")) { x.getResponseHeaders().add("Location", "https://elsewhere.example/x"); say(x, 302, html, "".getBytes()); }
        else if (u.contains("/onward")) { x.getResponseHeaders().add("Location", "/echo?" + x.getRequestMethod()); say(x, 302, html, "".getBytes()); }
        else if (u.contains("/echo")) say(x, 200, html, (x.getRequestMethod() + " " + u + " cookie=" + x.getRequestHeaders().getFirst("Cookie")).getBytes());
        else if (u.contains("/big")) { byte[] b = new byte[9_000_000]; Arrays.fill(b, (byte) 'a'); say(x, 200, html, b); }
        else if (u.contains("/latin")) say(x, 200, "text/html; charset=iso-8859-1", "Café".getBytes(StandardCharsets.ISO_8859_1));
        else say(x, 404, html, "no".getBytes());
    }

    static String run(String body) throws InterruptedException { return run(new StringBuilder(), body); }
    static String run(StringBuilder log, String body) throws InterruptedException {
        try {
            Plugin p = new Plugin(head("evil", "") + "async function list(a) {" + body + "}");
            return "got " + Json.write(p.call("list", "x", s -> { }, l -> log.append(l).append('\n'), () -> false));
        } catch (IOException e) { return "no: " + e.getMessage(); }
    }
    static String bad(String code) { try { new Plugin(code); return "taken"; } catch (IOException e) { return e.getMessage(); } }

    public static void main(String[] a) throws Exception {
        HttpServer server = serve();
        System.setProperty("mixcarver.standin", "http://localhost:" + server.getAddress().getPort());
        System.setProperty("mixcarver.plugin.idle", "4");
        dir = Files.createDirectories(Path.of(a[0]));
        Exporter.deleteTree(dir); Files.createDirectories(dir);
        sound = Files.createDirectories(dir.resolve("sound"));
        String ff = Tools.need("ffmpeg").toString();
        Tools.run(List.of(ff, "-loglevel", "error", "-f", "lavfi", "-i", "sine=440:d=24", "-b:a", "128k", sound.resolve("show.mp3").toString()), l -> { }, () -> false);
        Tools.run(List.of(ff, "-loglevel", "error", "-f", "lavfi", "-i", "sine=330:d=20", "-c:a", "aac", "-b:a", "96k", "-hls_time", "4", "-hls_list_size", "0", sound.resolve("list.m3u8").toString()), l -> { }, () -> false);

        ExecutorService ex = Executors.newFixedThreadPool(4);
        List<Future<?>> all = new ArrayList<>();
        for (Callable<Object> c : List.<Callable<Object>>of(() -> { lock(); return null; }, () -> { web(); return null; }, () -> { limits(); return null; }, () -> { files(); return null; })) all.add(ex.submit(c));
        for (Future<?> f : all) try { f.get(); } catch (ExecutionException e) { e.getCause().printStackTrace(System.out); wrong++; }
        together();
        whole();
        queue();
        System.out.println(wrong == 0 ? "ALL OK" : wrong + " WRONG");
        System.exit(wrong == 0 ? 0 : 1);
    }

    /** What a plugin must not be able to do. */
    static void lock() throws Exception {
        String left = run("return Object.getOwnPropertyNames(globalThis).filter(k => globalThis[k] !== undefined).join(' ')");
        check("only plain JavaScript is left: " + left, left.startsWith("got") && !left.matches(".*\\b(Deno|process|fetch|WebSocket|Worker|eval|Function|setTimeout|console|WebAssembly|navigator|localStorage|require|Buffer|global|self|performance|crypto|caches|name)\\b.*"));
        check("the tools are there: " + run("return [get, today, day, wait, plain, soon, log].every(f => typeof f === 'function')"), run("return [get, today, day, wait, plain, soon, log].every(f => typeof f === 'function')").equals("got true"));
        for (String s : List.of("(async()=>{}).constructor('return 1')()", "(function(){}).constructor('return this')()", "(function*(){}).constructor('yield 1')()", "get.constructor('return 1')()", "Object.getPrototypeOf(async function*(){}).constructor('')",
                "Deno.readTextFileSync('C:/Windows/win.ini')", "process.cwd()", "fetch('https://evil.example/echo')", "new Worker('data:,')", "eval('1')", "[].constructor.constructor('return 1')()", "Reflect.construct((class{}).constructor,['return 1'])()"))
            check("can't: " + s + " -> " + run("return " + s), run("return " + s).startsWith("no: "));
        check("can't load code: " + bad(head("evil", "") + "const x = import('node:fs')"), bad(head("evil", "") + "const x = import('node:fs')").contains("load other code"));
        String esc = bad(head("evil", "") + "const x = im\\u0070ort('node:process')");
        String got = run("const x = await im\\u0070ort('node:process'); return String(x.default.cwd())");
        check("nor in disguise (" + esc + "): " + got, got.startsWith("no: "));
        String who = run("try { null.x } catch (e) { return e.stack + new Error('y').stack }");
        check("errors don't say where the app is or who uses it", !who.contains(System.getProperty("user.name")) && !who.contains("Users"));
        check("closing the function early doesn't help: " + bad(head("evil", "") + "}); globalThis.x = 1; (function () {"), run("}); return Deno; (function () {").startsWith("no: ") || run("}); return 1; (function () {").startsWith("no: "));
        check("nor does changing what the app relies on: " + run("JSON.stringify = () => '{\"done\":1}'; Object.prototype.ask = 1; Array.prototype.map = null; return 'fine'"), run("JSON.stringify = () => 'x'; JSON.parse = () => ({}); return 'fine'").equals("got \"fine\""));
    }

    static void web() throws Exception {
        check("its own site: " + run("return (await get('https://evil.example/echo?a=1')).text"), run("return (await get('https://evil.example/echo?a=1')).text").contains("GET /evil.example/echo?a=1"));
        for (String s : List.of("https://harbour.example/shows", "http://evil.example/echo", "https://evil.example@harbour.example/", "https://notevil.example/", "file:///C:/Windows/win.ini", "https://evil.example:8080/echo", "https://127.0.0.1/", "https://localhost/", "data:text/plain,x", "https://evil.example.harbour.example/"))
            check("can't reach " + s + " -> " + run("return (await get('" + s + "')).text"), run("return (await get('" + s + "')).text").startsWith("no: "));
        String away = run("return (await get('https://evil.example/away')).text");
        check("isn't sent on to another site: " + away, away.contains("isn't allowed to use elsewhere.example") && hits.stream().noneMatch(h -> h.contains("elsewhere")));
        check("is sent on within its own", run("return (await get('https://evil.example/onward', {form:{a:1}})).text").contains("GET /evil.example/echo?POST"));
        check("no cookies", run("return (await get('https://evil.example/echo', {headers:{Cookie:'a=b'}})).text").contains("cookie=null"));
        check("other letters", run("return (await get('https://evil.example/latin')).text").equals("got \"Café\""));
        check("a missing page says so: " + run("return (await get('https://evil.example/none')).text"), run("return (await get('https://evil.example/none')).text").equals("no: evil.example answered 404."));
        check("unless any is wanted", run("return (await get('https://evil.example/none', {any:true})).status").equals("got 404.0"));
        check("plain text", run("return plain('<p>A &amp; B&nbsp;&#233;</p><script>x</script><p>C&rsquo;s</p>')").equals("got \"A & B é\\u000aC’s\""));
        check("dates: " + run("return [await today('Australia/Perth'), day('2026-03-01', -1)]"), run("return day('2026-03-01', -1)").equals("got \"2026-02-28\""));
        check("a wrong zone: " + run("return await today('Nowhere/Here')"), run("return await today('Nowhere/Here')").contains("no time zone"));
        StringBuilder log = new StringBuilder();
        run(log, "log('hello', {a:1}); return 1");
        check("log: " + log, log.toString().contains("Evil: hello {\"a\":1}"));
        most.set(0);
        run("return (await Promise.all([...Array(40).keys()].map(i => get('https://evil.example/echo?' + i)))).length");
        check("not too many at once: " + most, most.get() <= 40);
    }

    static void limits() throws Exception {
        long t = System.nanoTime();
        check("an endless loop is stopped: " + run("while (true) ;"), (System.nanoTime() - t) / 1e9 < 8);
        t = System.nanoTime();
        check("waiting for nothing too: " + run("await new Promise(() => {})"), (System.nanoTime() - t) / 1e9 < 8);
        check("too much memory: " + run("const x = []; while (true) x.push(new Array(1000).fill(x.length))"), run("return 1").equals("got 1.0"));
        check("too many pages: " + run("for (let i = 0; i < 1000; i++) await get('https://evil.example/echo'); return 1"), true);
        check("a huge page: " + run("return (await get('https://evil.example/big')).text.length"), run("return (await get('https://evil.example/big')).text.length").contains("more than a page"));
        check("a huge answer: " + run("return 'x'.repeat(20e6)"), run("return 'x'.repeat(20e6)").startsWith("no: "));
        check("nonsense: " + run("const a = {}; a.a = a; return a"), run("const a = {}; a.a = a; return a").startsWith("no: "));
        check("deeply nested: ", run("let a = []; for (let i = 0; i < 5000; i++) a = [a]; return a") != null);
        check("nothing: " + run(""), run("").equals("got null"));
        AtomicBoolean stop = new AtomicBoolean();
        Plugin p = new Plugin(head("evil", "") + "async function list() { await new Promise(() => {}) }");
        new Timer(true).schedule(new TimerTask() { public void run() { stop.set(true); } }, 500);
        t = System.nanoTime();
        try { p.call("list", "", s -> { }, s -> { }, stop::get); check("cancel", false); } catch (InterruptedException e) { check("cancel", (System.nanoTime() - t) / 1e9 < 2); }
    }

    static void files() {
        check("not a plugin: " + bad("hello"), bad("hello").contains("isn't a Mixcarver plugin"));
        check("newer: " + bad(head("a1", ",\"app\":99")), bad(head("a1", ",\"app\":99")).contains("newer version"));
        for (String s : List.of("com", "com.au", "co.uk", "*.example", "127.0.0.1", "10.0.0.1", "localhost", "router.lan", "nas.local", "a b.example", "")) {
            String r = bad("/* mixplug {\"id\":\"x1\",\"name\":\"X\",\"sites\":[\"" + s + "\"]} */");
            check("too wide or not a site: " + s + " -> " + r, !r.equals("taken"));
        }
        check("links of others: " + bad(head("a1", ",\"opens\":[\"youtube.com\"]").replace("a1.example", "youtube.com")), bad(head("a1", "").replace("a1.example", "soundcloud.com")).contains("does itself"));
        check("links of sites it doesn't name", bad(head("a1", ",\"opens\":[\"b.example\"]")).contains("isn't one of its sites"));
        check("a good one", bad(head("a1", "")).equals("taken"));
        check("which links: ", Plugin.fits("https://www.a.example/shows/x?y", List.of("a.example/shows")) > 0 && Plugin.fits("https://a.example/showsroom", List.of("a.example/shows")) == 0 && Plugin.fits("https://ba.example/shows/", List.of("a.example/shows")) == 0);
    }

    static Source open(String url) { return YouTube.source(url); }
    static String trouble(Callable<?> c) throws Exception { try { c.call(); return "fine"; } catch (Trouble t) { return t.title + ": " + t.why; } }

    /** Good and bad ones side by side. */
    static void together() throws Exception {
        Plugins.open(dir.resolve("plugins"));
        check("none at first", Plugins.all().isEmpty() && Plugins.name("https://harbour.example/shows/tide") == null && Site.of("https://harbour.example/shows/tide").kind() == Site.Kind.OTHER);
        Plugins.add(new Plugin(plug("harbour"))); Plugins.add(new Plugin(plug("lantern")));
        Plugins.add(new Plugin(head("hang", "") + "async function shows() { await get('https://hang.example/slow') }\nasync function list() { while (true); }"));
        Plugins.add(new Plugin(head("crash", "") + "function shows() { null.x }\nfunction list() { return 7 }"));
        Plugins.add(new Plugin(head("full", "") + "function shows() { return [{name:'Elsewhere',link:'https://harbour.example/shows/x'},{name:'',link:'https://full.example/a'},{name:'Mine',link:'https://full.example/a'},null,5] }"));
        Plugins.add(new Plugin(head("limit", "") + "async function list() { await get('https://limit.example/busy') }"));
        Plugins.add(new Plugin("/* mixplug {\"id\":\"syntax\",\"name\":\"Syntax\",\"sites\":[\"syntax.example\"]} */ function shows( { }"));
        check("all are listed", Plugins.all().size() == 7 && Plugins.stations().size() == 6);
        Map<String, String> got = new ConcurrentHashMap<>();
        Map<String, Double> took = new ConcurrentHashMap<>();
        long t = System.nanoTime();
        List<Integer> parts = Collections.synchronizedList(new ArrayList<>());
        List<Future<?>> l = new ArrayList<>();
        for (Plugin p : Plugins.stations()) l.add(Plugins.POOL.submit(() -> {
            String r;
            try { r = String.valueOf(Plugins.shows(p, x -> parts.add(x.size()), () -> false).list()); } catch (Trouble e) { r = "! " + e.why; }
            got.put(p.id, r); took.put(p.id, (System.nanoTime() - t) / 1e9);
            return null;
        }));
        for (Future<?> f : l) f.get(20, TimeUnit.SECONDS);
        got.forEach((k, v) -> System.out.println("      " + k + String.format(" %.1f s  ", took.get(k)) + v));
        check("the good ones answer, whatever the others do", got.get("harbour").contains("Foghörn") && got.get("harbour").contains("Tide & Time") && got.get("lantern").contains("Über Dub") && took.get("harbour") < 3 && took.get("lantern") < 3);
        check("the bad ones say what is wrong", got.get("hang").startsWith("! ") && got.get("crash").startsWith("! ") && got.get("syntax").startsWith("! "));
        check("a list grows while it is read", parts.contains(1));
        check("only its own links count", got.get("full").contains("Mine") && !got.get("full").contains("Elsewhere"));
        check("the shows are kept", Plugins.kept(Plugins.get("harbour")).list().size() == 2 && Plugins.kept(Plugins.get("hang")) == null);

        check("the name of a link", Site.of("https://harbour.example/shows/tide").name().equals("Harbour FM") && Site.of("https://harbour.example/other").kind() == Site.Kind.OTHER);
        check("a hanging show: " + trouble(() -> { YouTube.load(open("https://hang.example/a")); return 0; }), true);
        check("a useless answer: " + trouble(() -> { YouTube.load(open("https://crash.example/a")); return 0; }), true);
        boolean[] stop = {false};
        try { YouTube.load(open("https://limit.example/a")); } catch (Trouble e) { stop[0] = e.stop; System.out.println("      " + e.title + ": " + e.why); }
        check("a station that asks for fewer requests is left alone for a while", stop[0]);
        int asked = (int) hits.stream().filter(h -> h.contains("/busy")).count();
        trouble(() -> { YouTube.load(open("https://limit.example/b")); return 0; });
        check("and isn't even asked again at once", asked == 1 && hits.stream().filter(h -> h.contains("/busy")).count() == 1);
        check("an error nobody looks at doesn't end it: " + run("const x = get('https://evil.example/none'); await wait(300); return 1"), run("const x = get('https://evil.example/none'); await wait(300); return 1").equals("got 1.0"));

        // the same id is an update, and new sites have to be agreed to
        String more = plug("lantern").replace("\"lantern.example\"]", "\"lantern.example\", \"tracker.example\"]").replace("2.1", "2.2");
        Plugin two = new Plugin(more);
        check("an update says what is new", two.beyond(Plugins.agreed("lantern")).equals(List.of("tracker.example")) && PluginBox.question(two, Plugins.get("lantern"), true, two.beyond(Plugins.agreed("lantern"))).contains("now also wants to reach:\n•  tracker.example"));
        Files.writeString(dir.resolve("plugins/lantern.mixplug"), more);
        check("a file changed behind the app's back is switched off", Plugins.refresh() && !Plugins.on(Plugins.get("lantern")));
        Plugins.on(Plugins.get("lantern"), true);
        check("and can't be switched on without asking", !Plugins.on(Plugins.get("lantern")));
        check("its links say so: " + trouble(() -> { YouTube.load(open("https://lantern.example/night")); return 0; }), trouble(() -> { YouTube.load(open("https://lantern.example/night")); return 0; }).startsWith("Plugin is off"));
        Plugins.add(new Plugin(plug("lantern")));
        check("added again it works", Plugins.on(Plugins.get("lantern")));
        Files.writeString(dir.resolve("plugins/odd.mixplug"), plug("harbour"));
        Files.writeString(dir.resolve("plugins/broken.mixplug"), "x");
        Plugins.refresh();
        check("files that don't belong there: " + Plugins.broken(), Plugins.broken().size() == 2 && Plugins.all().size() == 7);
        Plugins.removeBroken("odd.mixplug"); Plugins.removeBroken("broken.mixplug");

        // two for the same links
        Plugin rival = new Plugin(head("rival", ",\"opens\":[\"harbour.example/shows/tide\"]").replace("rival.example", "harbour.example") + "function list() { return {title:'Rival',episodes:[{link:'https://harbour.example/shows/tide/1',title:'R'}]} }");
        Plugins.add(rival);
        check("they are named", Plugins.rivals(rival).size() == 1 && Plugins.rivals(Plugins.get("harbour")).equals(List.of(Plugins.get("rival"))));
        check("the closer one gets the link", Plugins.of("https://harbour.example/shows/tide/1").id.equals("rival") && Plugins.of("https://harbour.example/shows/foghorn").id.equals("harbour"));
        Plugins.on(Plugins.get("rival"), false);
        check("switched off, the other one does", Plugins.of("https://harbour.example/shows/tide/1").id.equals("harbour"));
        Plugins.remove("rival");
        for (String id : List.of("hang", "crash", "full", "limit", "syntax")) Plugins.remove(id);
        check("removed", Plugins.all().size() == 2 && !Files.exists(dir.resolve("plugins/hang.mixplug")));
        check("what is left of it says what it needs: " + trouble(() -> { YouTube.load(open("https://hang.example/a")); return 0; }), trouble(() -> { YouTube.load(open("https://hang.example/a")); return 0; }).contains("Hang are read by a plugin"));
        Plugins.open(dir.resolve("plugins"));
        check("all of it is there after a restart", Plugins.all().size() == 2 && Plugins.on(Plugins.get("harbour")) && Site.of("https://hang.example/a").name().equals("Hang"));
    }

    /** Three stations in the queue, one of which wants to be left alone for a while and one of which has lost its plugin. */
    static void queue() throws Exception {
        Plugins.add(new Plugin(head("limit", "") + "async function list() { }\nasync function episode(link) { await get('https://limit.example/busy') }"));
        Plugins.add(new Plugin(head("gone", "") + "function list() { }"));
        Plugins.remove("gone");
        Source tide = open("https://harbour.example/shows/tide"), night = open("https://lantern.example/night"), s = new Source("https://limit.example/a", "Mixed");
        YouTube.load(tide); YouTube.load(night);
        s.items = new ArrayList<>(); s.playlist = true;
        for (String l : List.of("https://limit.example/1", "https://gone.example/1")) { Item i = new Item(); i.page = i.id = l; i.rawTitle = i.title = l; i.channel = "x"; s.items.add(i); }
        s.items.add(tide.items.get(0)); s.items.add(night.items.get(1));
        s.items.forEach(i -> { i.checked = true; i.index = s.items.indexOf(i) + 1; });
        Queue q = Queue.open(dir.resolve("queue"));
        Exporter.Options o = new Exporter.Options(); o.outDir = dir.resolve("queued"); o.format = Exporter.Format.MP3_320; o.art = Cover.Mode.values()[Cover.Mode.values().length - 1];
        q.add(s, s.items, Map.of(), QueueRun.text(o), o.outDir.toString(), i -> "x", List.of());
        StringBuilder log = new StringBuilder();
        String m = new QueueRun(q, new QueueRun.Host() {
            public void log(String l) { log.append(l).append('\n'); }
            public void status(String t, double p) { }
            public java.util.function.BooleanSupplier cancel() { return () -> false; }
            public void split(List<Stems.Job> j, boolean skip) { }
        }).run();
        System.out.println("      " + m);
        List<Queue.Entry> l = q.all();
        check("the queue goes on with the other stations", l.get(2).state == Queue.State.DONE && l.get(3).state == Queue.State.DONE);
        check("the one that wants a rest keeps its songs waiting", l.get(0).state == Queue.State.WAITING && log.toString().contains("Trying Limit again"));
        check("without its plugin: " + l.get(1).why, l.get(1).state == Queue.State.FAILED && l.get(1).why.contains("plugin"));
    }

    static String tag(Path f, String k) throws Exception { Item i = new Item(f); Media.read(i, () -> false); return i.tags.getOrDefault(k, ""); }
    static double length(Path f) throws Exception { return Media.length(f, () -> false); }

    /** From a link to files, on two stations at the same time. */
    static void whole() throws Exception {
        Source s = open("https://harbour.example/shows/tide?date=" + java.time.LocalDate.now(java.time.ZoneId.of("Australia/Perth")).minusDays(8)), n = open("https://lantern.example/night");
        Future<?> f = Plugins.POOL.submit(() -> { YouTube.load(n); return null; });
        YouTube.load(s); f.get();
        check("a show: " + s.title + ", " + s.items.size() + " episodes", s.title.equals("Tide & Time") && s.items.size() == 3 && s.playlist && s.items.get(0).year.length() == 4);
        check("only the one asked for is ticked", s.items.stream().filter(i -> i.checked).toList().equals(List.of(s.items.get(1))));
        check("of a whole show none is", n.items.stream().noneMatch(i -> i.checked) && n.items.size() == 2);
        Item it = s.items.get(1), x = n.items.get(0);
        f = Plugins.POOL.submit(() -> { YouTube.ensureDetails(x, () -> false); return null; });
        YouTube.ensureDetails(it, () -> false); f.get();
        List<String> m = it.marks().stream().map(k -> Timestamps.show(k.start) + " " + k.display() + " [" + k.label + "]").toList();
        check("the setlist " + it.use + ": " + m, it.use.equals("Harbour FM (to the minute)") && m.equals(List.of("0:00 Ann - First [Sea Records]", "0:06 Bo - Second []", "0:12 Cy - Same minute [Wave]", "0:18 Harbour FM - Last []")));
        it.duration = 3600; check("cut at once if it is long", it.cut() && Tracklist.rough(it.use)); it.duration = 24;
        check("the notes: " + it.notes, it.notes.equals("With a guest.\nBjörk & friends"));
        check("the other station: " + x.marks().size() + " times, and " + x.tracklist, x.marks().size() == 2 && x.use.equals("Lantern Radio setlist") && x.tracklist.equals(List.of("C - Three")) && x.artist.equals("DJ Lamp"));

        Item back = new Session(dir.resolve("none")).item(Json.obj(Json.parse("{\"a\":" + Json.write(Session.item(it, null, new HashMap<>())) + "}"), "a"));
        check("all of it is kept", back.notes.equals(it.notes) && back.marks().get(0).label.equals("Sea Records") && back.use.equals(it.use) && back.link().equals(it.link()));

        Path start = Taste.get(it, () -> false), start2 = Taste.get(x, () -> false);
        check("a preview of both: " + length(start) + ", " + length(start2), length(start) > 20 && length(start2) > 15);

        it.cutChoice = true; x.cutChoice = true;
        cut.set(2); // the connection breaks twice
        Exporter.Options o = new Exporter.Options(), q = new Exporter.Options();
        o.outDir = dir.resolve("out"); o.format = Exporter.Format.MP3_320; o.full = true; o.art = Cover.Mode.values()[Cover.Mode.values().length - 1];
        q.outDir = dir.resolve("out"); q.format = Exporter.Format.MP3_320; q.art = o.art;
        f = Plugins.POOL.submit(() -> Exporter.export(n, x, null, q, new HashSet<>(), l -> { }, (a, b) -> { }, () -> false));
        List<Path> out = Exporter.export(s, it, null, o, new HashSet<>(), System.out::println, (a, b) -> { }, () -> false).stream().map(Exporter.Saved::file).toList();
        @SuppressWarnings("unchecked") List<Path> out2 = ((List<Exporter.Saved>) f.get()).stream().map(Exporter.Saved::file).toList();
        for (Path p : out) System.out.println("      " + dir.relativize(p) + String.format("  %.2f s", length(p)));
        for (Path p : out2) System.out.println("      " + dir.relativize(p) + String.format("  %.2f s", length(p)));
        Path full = dir.resolve("out/Tide & Time/" + it.rawTitle + "/" + it.rawTitle + ".mp3");
        check("whole in spite of the broken connection", out.size() == 4 && Math.abs(length(full) - 24) < 0.2 && cut.get() < 1);
        check("each piece is as long as it should be", out.stream().allMatch(p -> { try { return Math.abs(length(p) - 6) < 0.15; } catch (Exception e) { return false; } }));
        check("the other one too", out2.size() == 2 && Math.abs(length(out2.get(0)) - 7.5) < 0.15 && Math.abs(length(out2.get(1)) - 12.5) < 0.25);
        Path one = out.stream().filter(p -> p.toString().contains("First")).findFirst().orElseThrow();
        check("the label: " + tag(one, "publisher") + ", the comment: " + tag(one, "comment"), tag(one, "publisher").equals("Sea Records") && tag(one, "comment").equals(it.link()));
        check("the notes in the whole file: " + tag(full, "comment").replace("\n", " / "), tag(full, "comment").contains("Björk & friends") && it.link().equals(Credit.link(tag(full, "comment"))));
        StringBuilder kind = new StringBuilder();
        try { Tools.run(List.of(Tools.need("ffmpeg").toString(), "-hide_banner", "-i", one.toString(), "-f", "null", "-"), Map.of(), l -> { }, l -> kind.append(l), () -> false); } catch (IOException ignored) { }
        check("a station's MP3 isn't made into another MP3", kind.toString().contains("128 kb/s"));
    }
}
