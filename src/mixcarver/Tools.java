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

/** Finds, installs and runs the helper programs: ffmpeg, and uv for the stems add-on. */
final class Tools {
    private Tools() { }

    static final List<String> NAMES = List.of("ffmpeg");
    /** Not under AppData, so every way of starting the app sees the same copy. */
    static final Path HOME = Paths.get(System.getProperty("mixcarver.home", Paths.get(System.getProperty("user.home"), ".mixcarver").toString()));
    static final Path OWN = HOME.resolve("tools");

    /** Our own copy first, then one next to the app, then one installed for the whole computer (on the PATH). */
    static Path find(String name) {
        List<Path> dirs = new ArrayList<>(List.of(OWN));
        try { dirs.add(Paths.get(Tools.class.getProtectionDomain().getCodeSource().getLocation().toURI()).resolveSibling("tools")); } catch (Exception ignored) { }
        for (String d : String.valueOf(System.getenv("PATH")).split(File.pathSeparator))
            try { Path p = Paths.get(d.replace("\"", "").trim()); if (p.isAbsolute()) dirs.add(p); } catch (InvalidPathException ignored) { }
        for (Path d : dirs) { Path p = d.resolve(name + ".exe"); if (Files.isRegularFile(p)) return p; }
        return null;
    }

    static List<String> missing() { return NAMES.stream().filter(n -> find(n) == null).toList(); }

    static Path need(String name) throws IOException {
        Path p = find(name);
        if (p == null) throw new IOException(name + " is not installed. Use the \"Get ffmpeg\" button.");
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
            if (p.isAlive()) {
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
        switch (name) {
            case "ffmpeg" -> fetch(name, GH + "BtbN/FFmpeg-Builds/releases/download/latest/ffmpeg-master-latest-win64-lgpl.zip",
                    GH + "BtbN/FFmpeg-Builds/releases/download/latest/checksums.sha256", status);
            case "uv" -> fetch(name, GH + "astral-sh/uv/releases/latest/download/uv-x86_64-pc-windows-msvc.zip",
                    GH + "astral-sh/uv/releases/latest/download/uv-x86_64-pc-windows-msvc.zip.sha256", status);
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
            if (r.statusCode() != 200) throw new IOException("GitHub answered " + r.statusCode() + " for " + file);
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
                        if (en.substring(en.lastIndexOf('/') + 1).equals(name + ".exe")) {
                            Files.copy(z, exe, StandardCopyOption.REPLACE_EXISTING);
                            found = true;
                        }
                    }
                }
                if (!found) throw new IOException(name + ".exe was not inside " + file);
            } else Files.move(tmp, exe, StandardCopyOption.REPLACE_EXISTING);
            Files.move(exe, OWN.resolve(name + ".exe"), StandardCopyOption.REPLACE_EXISTING);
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
