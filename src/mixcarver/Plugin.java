package mixcarver;

import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.*;
import java.util.regex.*;

/**
 * One .mixplug file: a small script that tells the app which shows, episodes and track times a site has.
 * It runs in a process of its own that can do nothing but ask the app for web pages, and it only gets those of the sites it names.
 */
final class Plugin {
    static final String ENDING = ".mixplug";
    static final int APP = 1;               // what plugins can rely on. Raised when something is added to it
    private static final int BIGGEST = 512 * 1024, PAGE = 8_000_000, PAGES = 64_000_000, ASKS = 400, TURNS = 3, AT_ONCE = 4;
    static int idle = Integer.getInteger("mixcarver.plugin.idle", 45), longest = Integer.getInteger("mixcarver.plugin.longest", 240); // seconds

    final String id, name, version, about, by, code;
    final List<String> sites, opens;
    final boolean shows;                    // whether it can list the shows of a station
    private final Semaphore turns = new Semaphore(TURNS, true); // enough to work with, and easy on the station

    private static final ExecutorService POOL = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "plugin"); t.setDaemon(true); return t; });
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NEVER).build();
    /** Only for tests: a server on this computer that plays all sites, to leave the real ones alone. */
    private static final String STAND_IN = System.getProperty("mixcarver.standin");

    private static final Pattern HEAD = Pattern.compile("\\A\\uFEFF?\\s*/\\*\\s*mixplug\\s*(\\{.*?\\})\\s*\\*/", Pattern.DOTALL);

    /** Throws with a reason the user can read if this isn't a plugin the app can use. */
    Plugin(String code) throws IOException {
        Matcher m = HEAD.matcher(code);
        if (!m.find()) throw new IOException("This file isn't a Mixcarver plugin, or its beginning is damaged.");
        Object o;
        try { o = Json.parse(m.group(1)); } catch (RuntimeException e) { throw new IOException("The beginning of this plugin can't be read: " + e.getMessage()); }
        this.code = code;
        id = line(o, "id", 40); name = line(o, "name", 40); version = line(o, "version", 20); about = line(o, "about", 300); by = line(o, "by", 60);
        if (!id.matches("[a-z0-9][a-z0-9-]{1,39}")) throw new IOException("This plugin has no usable id.");
        if (name.isEmpty()) throw new IOException("This plugin has no name.");
        if (YouTube.num(o, "app") > APP) throw new IOException(name + " needs a newer version of Mixcarver.");
        if (Pattern.compile("\\bimport\\b").matcher(code).find()) throw new IOException("This plugin tries to load other code, which plugins can't do.");
        sites = words(o, "sites");
        if (sites.isEmpty() || sites.size() > 20) throw new IOException("This plugin doesn't say which sites it uses.");
        for (String s : sites) if (!site(s)) throw new IOException("This plugin asks for \"" + s + "\", which isn't the address of one site.");
        opens = words(o, "opens").isEmpty() ? List.of(sites.get(0)) : words(o, "opens");
        for (String s : opens) {
            String h = s.replaceFirst("/.*", "");
            if (!within(h, sites)) throw new IOException("This plugin wants to open links of " + h + ", which isn't one of its sites.");
            if (Site.builtIn(h) != null) throw new IOException("This plugin wants to open links of " + h + ", which Mixcarver does itself.");
        }
        shows = Pattern.compile("\\bfunction\\s+shows\\b|\\bshows\\s*=").matcher(code).find();
    }

    static Plugin read(Path f) throws IOException {
        if (Files.size(f) > BIGGEST) throw new IOException("This file is too large to be a plugin.");
        return new Plugin(new String(Files.readAllBytes(f), StandardCharsets.UTF_8));
    }

    private static String line(Object o, String k, int most) {
        String s = Json.str(o, k);
        s = s == null ? "" : s.replaceAll("[\\p{Cntrl}\\p{Cf}\\s]+", " ").trim();
        return s.length() > most ? s.substring(0, most) : s;
    }
    private static List<String> words(Object o, String k) {
        List<String> out = new ArrayList<>();
        List<Object> l = YouTube.list(o, k);
        if (l != null) for (Object x : l) out.add(String.valueOf(x).trim().toLowerCase(Locale.ROOT).replaceFirst("^https?://", "").replaceFirst("^www\\.", "").replaceFirst("/$", ""));
        return List.copyOf(out);
    }

    /** One site on the internet: not an address in the home network, and not a whole country. */
    private static boolean site(String s) {
        return s.matches("([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z][a-z0-9-]*[a-z0-9]") && !s.matches("(com|co|net|org|gov|edu|ac|ne|or|asn|id|web)\\.[a-z]{2}")
                && !s.matches(".*\\.(local|localhost|lan|home|internal|intranet|corp|arpa|test|invalid)");
    }

    /** Whether it is one of these sites, or part of one. */
    static boolean within(String host, List<String> sites) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        return sites.stream().anyMatch(s -> h.equals(s) || h.endsWith("." + s));
    }

    /** How well a link fits: the length of what it has in common with what this plugin opens, or 0. */
    int fits(String url) { return fits(url, opens); }
    static int fits(String url, List<String> opens) {
        URI u;
        try { u = URI.create(url); } catch (IllegalArgumentException e) { return 0; }
        if (u.getHost() == null || u.getScheme() == null || !u.getScheme().matches("(?i)https?")) return 0;
        int best = 0;
        for (String o : opens) {
            int cut = o.indexOf('/');
            String h = cut < 0 ? o : o.substring(0, cut), p = cut < 0 ? "" : o.substring(cut), path = u.getRawPath() == null ? "" : u.getRawPath();
            if (within(u.getHost(), List.of(h)) && path.startsWith(p) && (path.length() == p.length() || p.isEmpty() || path.charAt(p.length()) == '/')) best = Math.max(best, o.length());
        }
        return best;
    }

    /** What it asks for beyond what the user agreed to. */
    List<String> beyond(List<String> agreed) { return sites.stream().filter(s -> !within(s, agreed)).toList(); }

    // ------------------------------------------------------------------ the web, on its behalf

    /** The site asked for fewer requests. */
    static final class Busy extends IOException { Busy(String s) { super(s); } }

    private URI check(String url) throws IOException {
        URI u;
        try { u = URI.create(url.trim().replace(" ", "%20")); } catch (IllegalArgumentException e) { throw new IOException("That isn't a usable address: " + url); }
        if (u.getHost() == null || !"https".equalsIgnoreCase(u.getScheme())) throw new IOException("Only https addresses can be used: " + shortly(url));
        if (u.getRawUserInfo() != null || u.getPort() != -1 && u.getPort() != 443) throw new IOException("This address can't be used: " + shortly(url));
        if (!within(u.getHost(), sites)) throw new IOException(name + " isn't allowed to use " + u.getHost() + ".");
        if (STAND_IN == null) for (InetAddress a : InetAddress.getAllByName(u.getHost()))
            if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress() || a.isMulticastAddress()) throw new IOException(u.getHost() + " leads to this network, not to the internet.");
        return u;
    }
    private static String shortly(String s) { return s.length() > 120 ? s.substring(0, 120) + "…" : s; }

    private static URI real(URI u) { return STAND_IN == null ? u : URI.create(STAND_IN + "/" + u.getHost() + (u.getRawPath() == null ? "" : u.getRawPath()) + (u.getRawQuery() == null ? "" : "?" + u.getRawQuery())); }

    boolean allowed(String url) { try { check(url); return true; } catch (IOException e) { return false; } }

    record Answer(HttpResponse<InputStream> got, URI url) { }

    /** Sites that asked for fewer requests, and until when none are sent to them. */
    private static final Map<String, Long> QUIET = new ConcurrentHashMap<>();
    private static void quiet(String host) throws Busy {
        Long t = QUIET.get(host);
        if (t != null && t > System.currentTimeMillis()) throw new Busy(host + " asked for fewer requests.");
    }

    /** Follows redirects itself, because each step has to lead to one of the sites. */
    Answer open(String url, String method, Map<String, String> headers, String body) throws IOException, InterruptedException {
        URI u = check(url);
        for (int i = 0; i < 6; i++) {
            quiet(u.getHost());
            HttpRequest.Builder q = HttpRequest.newBuilder(real(u)).timeout(Duration.ofSeconds(30)).setHeader("User-Agent", "Mozilla/5.0 (compatible; Mixcarver)");
            for (var h : headers.entrySet()) {
                if (h.getKey().matches("(?i)cookie|host|user-agent|content-length|connection|proxy-.*|upgrade|expect")) continue;
                try { q.setHeader(h.getKey(), h.getValue()); } catch (IllegalArgumentException e) { throw new IOException("This header can't be used: " + h.getKey()); }
            }
            q.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
            HttpResponse<InputStream> r;
            try { r = HTTP.send(q.build(), HttpResponse.BodyHandlers.ofInputStream()); }
            catch (HttpTimeoutException e) { throw new IOException(u.getHost() + " didn't answer in time.", e); }
            catch (ConnectException e) { throw new IOException(u.getHost() + " can't be reached.", e); }
            if (r.statusCode() == 429) {
                String s = r.headers().firstValue("retry-after").orElse("");
                QUIET.put(u.getHost(), System.currentTimeMillis() + 1000L * Math.max(60, Math.min(900, s.matches("\\d{1,6}") ? Integer.parseInt(s) : 60)));
                r.body().close();
                quiet(u.getHost());
            }
            String to = r.headers().firstValue("location").orElse(null);
            if (r.statusCode() / 100 != 3 || to == null) return new Answer(r, u);
            r.body().close();
            u = check(u.resolve(to.trim().replace(" ", "%20")).toString());
            if (r.statusCode() == 303 || r.statusCode() < 303 && !method.equals("HEAD")) { method = "GET"; body = null; }
        }
        throw new IOException(u.getHost() + " keeps sending the app on to another page.");
    }

    // ------------------------------------------------------------------ a call

    /** Runs one of its functions. soon gets lists that aren't complete yet. */
    Object call(String what, Object arg, Consumer<Object> soon, Consumer<String> log, BooleanSupplier cancel) throws IOException, InterruptedException {
        while (!turns.tryAcquire(150, TimeUnit.MILLISECONDS)) if (cancel.getAsBoolean()) throw new InterruptedException("Cancelled");
        try { return new Call().run(what, arg, soon, log, cancel); } finally { turns.release(); }
    }

    private static String res(String n) throws IOException {
        try (InputStream in = Plugin.class.getResourceAsStream("/" + n)) { if (in == null) throw new IOException(n + " is missing from the app."); return new String(in.readAllBytes(), StandardCharsets.UTF_8); }
    }

    /** Everything is denied, and there is nobody to ask. The script comes with the command, so it has no file whose place would say who the user is. */
    private static List<String> command() throws IOException {
        List<String> c = new ArrayList<>(List.of(Tools.need("deno").toString(), "run", "--quiet", "--no-prompt", "--no-remote", "--no-npm", "--no-config", "--no-lock"));
        for (String s : List.of("read", "write", "net", "env", "run", "sys", "ffi", "import")) c.add("--deny-" + s);
        c.add("--v8-flags=--max-old-space-size=160");
        c.add("data:text/javascript;base64," + Base64.getEncoder().encodeToString((res("host.js") + res("host-deno.js")).replace("\r", "").getBytes(StandardCharsets.UTF_8)));
        return c;
    }

    private final class Call {
        final AtomicLong heard = new AtomicLong(System.nanoTime());
        final AtomicInteger asked = new AtomicInteger();
        final AtomicLong bytes = new AtomicLong();
        final Semaphore slots = new Semaphore(AT_ONCE, true);
        final List<Future<?>> running = Collections.synchronizedList(new ArrayList<>());
        volatile String busy;
        Writer to;

        Object run(String what, Object arg, Consumer<Object> soon, Consumer<String> log, BooleanSupplier cancel) throws IOException, InterruptedException {
            ProcessBuilder pb = new ProcessBuilder(command());
            Path root = Tools.OWN.toAbsolutePath().getRoot();
            pb.directory(root.toFile());
            for (String k : List.of("DENO_DIR", "DENO_FLAGS", "NODE_OPTIONS", "DENO_V8_FLAGS", "DENO_CERT")) pb.environment().remove(k);
            pb.environment().put("DENO_NO_UPDATE_CHECK", "1"); pb.environment().put("NO_COLOR", "1");
            Process p = pb.start();
            BlockingQueue<Object> said = new LinkedBlockingQueue<>();
            StringBuffer err = new StringBuffer();
            POOL.submit(() -> read(p.getInputStream(), said));
            POOL.submit(() -> { try (Reader r = new InputStreamReader(p.getErrorStream(), StandardCharsets.UTF_8)) { char[] b = new char[2000]; for (int n; (n = r.read(b)) > 0; ) if (err.length() < 8000) err.append(b, 0, n); } catch (IOException ignored) { } });
            long began = System.nanoTime();
            try {
                to = new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8);
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("code", code); m.put("call", what); m.put("arg", arg);
                POOL.submit(() -> { tell(m); return null; }); // not here, because writing waits until it is read
                while (true) {
                    if (cancel.getAsBoolean()) throw new InterruptedException("Cancelled");
                    long now = System.nanoTime();
                    if (now - heard.get() > idle * 1_000_000_000L || now - began > longest * 1_000_000_000L) throw new IOException(Trouble.SLOW);
                    Object o = said.poll(100, TimeUnit.MILLISECONDS);
                    if (o == null) continue;
                    if (o instanceof IOException && busy != null) throw new Busy(busy);
                    if (o instanceof IOException e) throw p.waitFor(2, TimeUnit.SECONDS) && !err.isEmpty() && e.getMessage().startsWith("The plugin stopped") ? new IOException("The plugin stopped: " + last(err.toString())) : e;
                    if (!(o instanceof Map<?, ?> a)) continue;
                    if (a.containsKey("done")) return a.get("done");
                    if (a.containsKey("fail")) { String why = String.valueOf(a.get("fail")); throw busy != null ? new Busy(busy) : new IOException(why); }
                    if (a.containsKey("soon")) { heard.set(now); soon.accept(a.get("soon")); }
                    else if (a.containsKey("log")) log.accept(name + ": " + a.get("log"));
                    else if (a.containsKey("ask")) answer(a);
                }
            } finally {
                p.descendants().forEach(ProcessHandle::destroyForcibly);
                p.destroyForcibly();
                synchronized (running) { running.forEach(f -> f.cancel(true)); }
            }
        }

        private static String last(String err) { String l = err.strip(); return l.contains("heap") ? "it used too much memory." : l.isEmpty() ? "no reason given." : shortly(l.split("\\R")[0]); }

        /** Lines can't be endless, or a faulty plugin could fill the memory of the app. */
        private void read(InputStream from, BlockingQueue<Object> said) {
            try (InputStream in = new BufferedInputStream(from, 1 << 16)) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                long all = 0;
                for (int c; (c = in.read()) >= 0; ) {
                    if (++all > 64_000_000 || b.size() > PAGE) { said.add(new IOException("The plugin answered with far too much.")); return; }
                    if (c != '\n') { b.write(c); continue; }
                    String l = b.toString(StandardCharsets.UTF_8);
                    b.reset();
                    while (said.size() > 1000) Thread.sleep(20);
                    try { said.add(Json.parse(l)); } catch (RuntimeException | StackOverflowError e) { said.add(new IOException("The plugin gave an answer that can't be read.")); return; }
                }
            } catch (IOException | InterruptedException ignored) { }
            said.add(new IOException("The plugin stopped without an answer."));
        }

        private void tell(Map<String, Object> m) throws IOException { synchronized (this) { to.write(Json.write(m)); to.write('\n'); to.flush(); } }

        private void answer(Map<?, ?> q) throws IOException {
            if (asked.incrementAndGet() > ASKS) throw new IOException("The plugin asked for too many pages.");
            Object no = q.get("ask");
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("ask", no);
            if (q.containsKey("today")) {
                java.time.ZoneId z = java.time.ZoneId.systemDefault();
                try { if (!String.valueOf(q.get("today")).isBlank()) z = java.time.ZoneId.of(String.valueOf(q.get("today"))); m.put("text", java.time.LocalDate.now(z).toString()); }
                catch (java.time.DateTimeException e) { m.put("error", "There is no time zone called " + q.get("today") + "."); }
                running.add(POOL.submit(() -> { tell(m); return null; }));
                return;
            }
            running.add(POOL.submit(() -> {
                boolean held = false;
                try {
                    slots.acquire(); held = true;
                    Map<String, String> head = new LinkedHashMap<>();
                    Json.obj(q, "headers").forEach((k, v) -> head.put(k, String.valueOf(v)));
                    String method = String.valueOf(q.get("method")).toUpperCase(Locale.ROOT);
                    if (!List.of("GET", "HEAD", "POST").contains(method)) throw new IOException("Only GET, HEAD and POST can be used.");
                    Answer a = open(String.valueOf(q.get("get")), method, head, Json.str(q, "body"));
                    int code = a.got.statusCode();
                    try (InputStream in = a.got.body()) {
                        if (code >= 400 && !Json.bool(q, "any")) throw new IOException(a.url.getHost() + " answered " + code + ".");
                        byte[] b = in.readNBytes(PAGE);
                        if (b.length == PAGE || bytes.addAndGet(b.length) > PAGES) throw new IOException(a.url.getHost() + " sent more than a page can be.");
                        Map<String, Object> h = new LinkedHashMap<>();
                        a.got.headers().map().forEach((k, v) -> { if (!k.matches("(?i)set-cookie.*")) h.put(k.toLowerCase(Locale.ROOT), String.join(", ", v)); });
                        m.put("status", (double) code); m.put("url", a.url.toString()); m.put("headers", h); m.put("text", new String(b, charset(a.got)));
                    }
                } catch (InterruptedException e) { return; }
                catch (Busy e) { busy = e.getMessage(); m.put("error", busy); }
                catch (Exception e) { m.put("error", e.getMessage() == null ? "The page couldn't be loaded (" + e.getClass().getSimpleName() + ")." : e.getMessage()); }
                finally { if (held) slots.release(); heard.set(System.nanoTime()); }
                try { tell(m); } catch (IOException ignored) { /* it has ended */ }
            }));
        }
    }

    private static Charset charset(HttpResponse<?> r) {
        Matcher m = Pattern.compile("charset=\"?([\\w-]+)", Pattern.CASE_INSENSITIVE).matcher(r.headers().firstValue("content-type").orElse(""));
        try { return m.find() ? Charset.forName(m.group(1)) : StandardCharsets.UTF_8; } catch (IllegalArgumentException e) { return StandardCharsets.UTF_8; }
    }

    // ------------------------------------------------------------------ sound

    /** Sound that comes in pieces, with a list of them. */
    static boolean pieces(String url) { return url.replaceFirst("[?#].*", "").toLowerCase(Locale.ROOT).endsWith(".m3u8"); }
    String direct(String url) throws IOException { return real(check(url)).toString(); }

    /** Downloads a file, going on where it stopped if the connection breaks. most is how many bytes are enough, or 0 for all. */
    Path fetch(String url, Path dir, long most, BiConsumer<String, Double> status, BooleanSupplier cancel) throws IOException, InterruptedException {
        Path part = dir.resolve("station.part");
        long have = 0, total = -1;
        String ending = null;
        for (int left = 4; ; ) {
            long before = have;
            try {
                Map<String, String> head = new LinkedHashMap<>();
                if (have > 0 || most > 0) head.put("Range", "bytes=" + have + "-" + (most > 0 ? most - 1 : ""));
                Answer a = open(url, "GET", head, null);
                var r = a.got;
                int code = r.statusCode();
                if (code / 100 != 2) { r.body().close(); throw new Refused(a.url.getHost() + " answered " + code + " instead of the sound.", code); }
                if (have > 0 && code != 206) have = 0; // it starts from the beginning again
                String type = r.headers().firstValue("content-type").orElse("").toLowerCase(Locale.ROOT);
                if (type.startsWith("text/")) { r.body().close(); throw new Refused(a.url.getHost() + " sent a page instead of the sound.", 0); }
                if (ending == null) ending = ending(a.url.getPath(), type);
                long size = r.headers().firstValueAsLong("content-length").orElse(-1);
                if (size >= 0) total = have + size;
                have = copy(r.body(), part, have, total, most, status, cancel);
                if (total >= 0 && have < total) throw new IOException("The connection was lost.");
                break;
            } catch (Refused | Busy e) { throw e; }
            catch (IOException e) {
                have = Files.exists(part) ? Files.size(part) : 0;
                if (have > before) left = 4;
                if (--left <= 0) throw e;
                status.accept("The connection was lost, trying again…", -1.0);
                for (int i = 0; i < 10; i++) { if (cancel.getAsBoolean()) throw new InterruptedException("Cancelled"); Thread.sleep(100); }
            }
        }
        if (have == 0) throw new IOException("The station sent an empty file.");
        return Files.move(part, dir.resolve("audio." + ending), StandardCopyOption.REPLACE_EXISTING);
    }

    /** The site answered, but not with the sound. */
    static final class Refused extends IOException { final int code; Refused(String s, int code) { super(s); this.code = code; } }

    private static String ending(String path, String type) {
        Matcher m = Pattern.compile("\\.(mp3|m4a|aac|ogg|opus|flac|wav|mp4)$", Pattern.CASE_INSENSITIVE).matcher(path == null ? "" : path);
        if (m.find()) return m.group(1).toLowerCase(Locale.ROOT).replace("mp4", "m4a");
        return type.contains("mp4") || type.contains("m4a") ? "m4a" : type.contains("aac") ? "aac" : type.contains("opus") ? "opus" : type.contains("ogg") ? "ogg" : type.contains("flac") ? "flac" : type.contains("wav") ? "wav" : "mp3";
    }

    /** A read can hang for ever, so another thread watches it. */
    private static long copy(InputStream in, Path to, long have, long total, long most, BiConsumer<String, Double> status, BooleanSupplier cancel) throws IOException, InterruptedException {
        AtomicLong got = new AtomicLong(have), moved = new AtomicLong(System.nanoTime());
        long began = System.nanoTime();
        Future<?> f = POOL.submit(() -> {
            try (InputStream i = in; OutputStream out = Files.newOutputStream(to, StandardOpenOption.CREATE, have > 0 ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
                byte[] b = new byte[1 << 16];
                for (int n; (n = i.read(b)) > 0; ) { out.write(b, 0, n); moved.set(System.nanoTime()); if (got.addAndGet(n) >= most && most > 0) return null; }
            }
            return null;
        });
        try {
            while (true) try { f.get(250, TimeUnit.MILLISECONDS); return got.get(); }
            catch (TimeoutException e) {
                if (cancel.getAsBoolean()) throw new InterruptedException("Cancelled");
                if (System.nanoTime() - moved.get() > 40_000_000_000L) throw new IOException("The station stopped sending.");
                double mb = got.get() / 1e6, speed = (got.get() - have) / 1e6 / Math.max(0.3, (System.nanoTime() - began) / 1e9);
                status.accept(String.format("%.1f%s MB · %.1f MB/s", mb, total > 0 ? String.format(" / %.1f", total / 1e6) : "", speed), total > 0 ? Math.min(1, (double) got.get() / total) : -1.0);
            } catch (ExecutionException e) { throw e.getCause() instanceof IOException x ? x : new IOException("The download failed.", e.getCause()); }
        } finally { if (!f.isDone()) { try { in.close(); } catch (IOException ignored) { } f.cancel(true); try { f.get(3, TimeUnit.SECONDS); } catch (Exception ignored) { } } }
    }
}
