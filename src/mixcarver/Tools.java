package mixcarver;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.*;
import java.util.zip.*;

/** Finds, installs and runs the helper programs: yt-dlp, ffmpeg and deno (which yt-dlp needs for YouTube). */
final class Tools {
    private Tools() { }

    static final List<String> NAMES = List.of("yt-dlp", "ffmpeg", "deno");
    /** Not under AppData, so every way of starting the app sees the same copy. */
    private static final Path USER = Paths.get(System.getProperty("user.home"));
    static final Path HOME = Paths.get(System.getProperty("mixcarver.home", USER.resolve(".mixcarver").toString()));
    static final Path OWN = HOME.resolve("tools");

    /** Our own copy first, then one next to the app, then what Stacher already installed, then one for the whole computer (on the PATH). */
    static Path find(String name) {
        List<Path> dirs = new ArrayList<>(List.of(OWN));
        try { dirs.add(Paths.get(Tools.class.getProtectionDomain().getCodeSource().getLocation().toURI()).resolveSibling("tools")); } catch (Exception ignored) { }
        if (System.getProperty("mixcarver.home") == null) dirs.add(USER.resolve(".stacher"));
        // Programs started from the Finder don't get the PATH of the Terminal, so the usual places are named here.
        if (name.equals("ffmpeg")) for (String d : (System.getenv("PATH") + (Os.MAC ? ":/opt/homebrew/bin:/usr/local/bin:/opt/local/bin" : "")).split(File.pathSeparator))
            try { Path p = Paths.get(d.replace("\"", "").trim()); if (p.isAbsolute()) dirs.add(p); } catch (InvalidPathException ignored) { }
        for (Path d : dirs) { Path p = d.resolve(name + Os.EXE); if (Files.isRegularFile(p)) return p; }
        return null;
    }

    /** What links need. Files only need ffmpeg. */
    static List<String> missing() { return missing(NAMES); }
    static List<String> missing(List<String> names) { return names.stream().filter(n -> find(n) == null).toList(); }

    static Path need(String name) throws IOException {
        Path p = find(name);
        if (p == null) throw new IOException(name + " is not installed. Use the \"Download engine\" button.");
        return p;
    }

    // ------------------------------------------------------------------ running

    /** Runs a program, feeding stdout lines to onLine. Throws with the program's own error text if it fails. */
    static void run(List<String> cmd, Consumer<String> onLine, BooleanSupplier cancel) throws IOException, InterruptedException {
        run(cmd, Map.of(), onLine, l -> { }, cancel);
    }

    static void run(List<String> cmd, Map<String, String> env, Consumer<String> onLine, Consumer<String> onErr, BooleanSupplier cancel) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.environment().putAll(env);
        pb.environment().put("PYTHONUTF8", "1");
        pb.environment().put("PYTHONIOENCODING", "utf-8");
        // yt-dlp unpacks itself on every start, and leaves that behind when it is stopped. In a folder of ours it can be cleared.
        Path own = Path.of(cmd.get(0)).getFileName().toString().toLowerCase(Locale.ROOT).startsWith("yt-dlp") ? Files.createTempDirectory("mixcarver-run-") : null;
        if (own != null) { pb.environment().put("TMP", own.toString()); pb.environment().put("TEMP", own.toString()); pb.environment().put("TMPDIR", own.toString()); }
        try { run(pb, onLine, onErr, cancel); } finally { if (own != null) clear(own); }
    }

    /** Just after a program is stopped, Windows may hold on to its files for a moment. */
    private static void clear(Path dir) {
        for (int i = 0; i < 20; i++) {
            Exporter.deleteTree(dir);
            if (!Files.exists(dir)) return;
            try { Thread.sleep(100); } catch (InterruptedException e) { Thread.currentThread().interrupt(); Exporter.deleteTree(dir); return; }
        }
    }

    /** Clears what an earlier run left behind because it was ended suddenly. A day old, so never something still in use. */
    static void sweep() {
        try (var st = Files.newDirectoryStream(Path.of(System.getProperty("java.io.tmpdir")), "mixcarver-*")) {
            long old = System.currentTimeMillis() - 24 * 3600_000L;
            for (Path p : st) if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS) && Files.getLastModifiedTime(p).toMillis() < old) Exporter.deleteTree(p);
        } catch (IOException | DirectoryIteratorException ignored) { }
    }

    private static void run(ProcessBuilder pb, Consumer<String> onLine, Consumer<String> onErr, BooleanSupplier cancel) throws IOException, InterruptedException {
        Process p = pb.start();
        p.getOutputStream().close();
        StringBuffer err = new StringBuffer();
        Thread out = reader(p.getInputStream(), onLine);
        Thread er = reader(p.getErrorStream(), l -> { onErr.accept(l); if (err.length() < 20000) err.append(l).append('\n'); });
        try {
            while (!p.waitFor(150, TimeUnit.MILLISECONDS))
                if (cancel.getAsBoolean()) throw new InterruptedException("Cancelled");
            // Normally these end with the program. A process it left behind can keep them open, and that must not hold up the app.
            out.join(5000); er.join(1000);
        } finally {
            if (p.isAlive()) { // yt-dlp.exe runs its work in a child process, so stop that as well
                p.descendants().forEach(ProcessHandle::destroyForcibly);
                p.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
            }
        }
        if (p.exitValue() != 0) throw new IOException(message(err.toString(), p.exitValue()));
    }

    private static Thread reader(InputStream in, Consumer<String> f) {
        Thread t = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                for (String l; (l = r.readLine()) != null; ) f.accept(l);
            } catch (IOException ignored) { }
        }, "tool-output");
        t.setDaemon(true);
        t.start();
        return t;
    }

    private static String message(String err, int code) {
        String last = null, before = null;
        for (String l : err.split("\n")) {
            if (l.startsWith("ERROR:")) return l.substring(6).trim();
            if (!l.isBlank() && !l.startsWith("WARNING")) { before = last; last = l.trim(); }
        }
        return last == null ? "The program stopped with code " + code : last.startsWith("Caused by") && before != null ? before + " " + last : last;
    }

    // ------------------------------------------------------------------ installing

    private static final String GH = "https://github.com/";
    private static final HttpClient HTTP = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(java.time.Duration.ofSeconds(20)).build();

    static void install(String name, BiConsumer<String, Double> status) throws IOException, InterruptedException {
        if (Os.MAC) { mac(name, status); return; }
        switch (name) {
            case "yt-dlp" -> fetch(name, GH + "yt-dlp/yt-dlp/releases/latest/download/yt-dlp.exe",
                    GH + "yt-dlp/yt-dlp/releases/latest/download/SHA2-256SUMS", status);
            case "ffmpeg" -> fetch(name, GH + "yt-dlp/FFmpeg-Builds/releases/download/latest/ffmpeg-master-latest-win64-gpl.zip",
                    GH + "yt-dlp/FFmpeg-Builds/releases/download/latest/checksums.sha256", status);
            case "deno" -> fetch(name, GH + "denoland/deno/releases/latest/download/deno-x86_64-pc-windows-msvc.zip",
                    GH + "denoland/deno/releases/latest/download/deno-x86_64-pc-windows-msvc.zip.sha256sum", status);
            case "uv" -> fetch(name, GH + "astral-sh/uv/releases/latest/download/uv-x86_64-pc-windows-msvc.zip",
                    GH + "astral-sh/uv/releases/latest/download/uv-x86_64-pc-windows-msvc.zip.sha256", status);
            default -> throw new IOException("Unknown tool " + name);
        }
    }

    /** The builds for Apple chips. */
    private static void mac(String name, BiConsumer<String, Double> status) throws IOException, InterruptedException {
        switch (name) {
            case "yt-dlp" -> fetch(name, GH + "yt-dlp/yt-dlp/releases/latest/download/yt-dlp_macos", GH + "yt-dlp/yt-dlp/releases/latest/download/SHA2-256SUMS", status);
            case "ffmpeg" -> { // the FFmpeg project makes no Mac builds itself and points to this one; the checksum lies next to the real file
                URI latest = URI.create("https://ffmpeg.martin-riedl.de/redirect/latest/macos/arm64/release/ffmpeg.zip");
                HttpResponse<Void> r = HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(20)).build() // this one does not follow the redirect
                        .send(HttpRequest.newBuilder(latest).build(), HttpResponse.BodyHandlers.discarding());
                String to = r.headers().firstValue("location").map(l -> latest.resolve(l).toString()).orElseThrow(() -> new IOException("The FFmpeg download answered " + r.statusCode() + ". Try again later."));
                if (!to.startsWith("https://")) throw new IOException("The FFmpeg download led to an address that isn't secure.");
                fetch(name, to, to + ".sha256", status);
            }
            case "deno" -> fetch(name, GH + "denoland/deno/releases/latest/download/deno-aarch64-apple-darwin.zip", GH + "denoland/deno/releases/latest/download/deno-aarch64-apple-darwin.zip.sha256sum", status);
            case "uv" -> fetch(name, GH + "astral-sh/uv/releases/latest/download/uv-aarch64-apple-darwin.tar.gz", GH + "astral-sh/uv/releases/latest/download/uv-aarch64-apple-darwin.tar.gz.sha256", status);
            default -> throw new IOException("Unknown tool " + name);
        }
    }

    /** GitHub has short outages, so server errors are tried a few times. */
    private static <T> HttpResponse<T> send(HttpRequest q, HttpResponse.BodyHandler<T> h) throws IOException, InterruptedException {
        for (int i = 1; ; i++) {
            HttpResponse<T> r = HTTP.send(q, h);
            if (r.statusCode() < 500 || i == 4) return r;
            if (r.body() instanceof InputStream in) in.close();
            Thread.sleep(3000L * i);
        }
    }

    /** Downloads an official build, checks it against the published SHA-256, then puts the .exe in place. */
    private static void fetch(String name, String url, String sums, BiConsumer<String, Double> status) throws IOException, InterruptedException {
        Files.createDirectories(OWN);
        String file = url.substring(url.lastIndexOf('/') + 1);
        HttpResponse<String> sr = send(HttpRequest.newBuilder(URI.create(sums)).build(), HttpResponse.BodyHandlers.ofString());
        String want = sr.statusCode() == 200 ? checksum(sr.body(), file) : null;
        if (want == null) throw new IOException("No published checksum found for " + file + ", so it was not installed.");

        Path tmp = Files.createTempFile(OWN, name, ".part"), exe = Files.createTempFile(OWN, name, ".new");
        try {
            HttpResponse<InputStream> r = send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofInputStream());
            if (r.statusCode() != 200) throw new IOException(URI.create(url).getHost() + " answered " + r.statusCode() + " for " + file);
            long total = r.headers().firstValueAsLong("content-length").orElse(-1), n = 0;
            MessageDigest md = sha256();
            try (InputStream in = r.body(); OutputStream os = Files.newOutputStream(tmp)) {
                byte[] b = new byte[1 << 16];
                for (int k; (k = in.read(b)) > 0; ) {
                    os.write(b, 0, k); md.update(b, 0, k); n += k;
                    status.accept(String.format("Getting %s · %.0f MB", name, n / 1e6), total > 0 ? (double) n / total : -1);
                }
            }
            if (!HexFormat.of().formatHex(md.digest()).equalsIgnoreCase(want))
                throw new IOException(file + " does not match its published checksum, so it was not installed.");
            if (file.endsWith(".zip")) {
                boolean found = false;
                try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(Files.newInputStream(tmp)))) {
                    for (ZipEntry e; !found && (e = z.getNextEntry()) != null; ) {
                        String en = e.getName();
                        if (en.substring(en.lastIndexOf('/') + 1).equals(name + Os.EXE)) {
                            Files.copy(z, exe, StandardCopyOption.REPLACE_EXISTING);
                            found = true;
                        }
                    }
                }
                if (!found) throw new IOException(name + Os.EXE + " was not inside " + file);
            } else if (file.endsWith(".tar.gz")) { // only for a Mac, which has tar
                Path dir = Files.createTempDirectory(OWN, name);
                try {
                    run(List.of("/usr/bin/tar", "-xzf", tmp.toString(), "-C", dir.toString()), l -> { }, () -> false);
                    Path found;
                    try (var w = Files.walk(dir)) { found = w.filter(p -> p.getFileName().toString().equals(name) && Files.isRegularFile(p)).findFirst().orElse(null); }
                    if (found == null) throw new IOException(name + " was not inside " + file);
                    Files.move(found, exe, StandardCopyOption.REPLACE_EXISTING);
                } finally { Exporter.deleteTree(dir); }
            } else Files.move(tmp, exe, StandardCopyOption.REPLACE_EXISTING);
            if (Os.MAC && !exe.toFile().setExecutable(true)) throw new IOException(name + " couldn't be made ready to run.");
            Files.move(exe, OWN.resolve(name + Os.EXE), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp); Files.deleteIfExists(exe);
        }
    }

    /** Finds the hash in "hash  file" lists, and in PowerShell-style "Hash : ..." files that cover one file. */
    static String checksum(String body, String file) {
        for (String l : body.split("\\R")) {
            String[] p = l.trim().split("\\s+");
            if (p.length == 2 && p[0].matches("[0-9a-fA-F]{64}") && p[1].replaceFirst("^\\*", "").equals(file)) return p[0];
        }
        Set<String> all = new HashSet<>();
        var m = java.util.regex.Pattern.compile("(?<![0-9a-fA-F])[0-9a-fA-F]{64}(?![0-9a-fA-F])").matcher(body);
        while (m.find()) all.add(m.group());
        return all.size() == 1 && body.contains(file) ? all.iterator().next() : null;
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
