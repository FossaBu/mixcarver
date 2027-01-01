package mixcarver;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.*;

/** Optional add-on: splits songs into stems with Demucs, in its own private Python so nothing else on the PC is touched. */
final class Stems {
    private Stems() { }

    /**
     * Where the add-on lives: our own folder, or a sister app's copy (%USERPROFILE%\.<app>\stems), so the big download happens only once.
     */
    static volatile Path DIR = find();

    private static Path find() {
        Path own = Tools.HOME.resolve("stems");
        if (complete(own)) return own;
        try (var st = Files.newDirectoryStream(Paths.get(System.getProperty("user.home")), ".*")) {
            for (Path p : st) if (complete(p.resolve("stems"))) return p.resolve("stems");
        } catch (IOException | DirectoryIteratorException ignored) { }
        return own;
    }

    private static boolean complete(Path dir) {
        try { return Files.readString(dir.resolve("ready.txt")).matches("(?s)torch .*, demucs .*") && python(dir) != null; } catch (IOException e) { return false; }
    }

    private static Path site() { return DIR.resolve("env").resolve("Lib").resolve("site-packages"); }
    private static Path ready() { return DIR.resolve("ready.txt"); }
    private static final String TORCH = "2.9.1"; static final String DEMUCS = "4.1.0";

    static boolean installed() {
        if (!complete(DIR)) DIR = find();
        return complete(DIR);
    }

    /**
     * The real python.exe. uv's own launchers go through a folder junction, which Windows refuses to follow in any
     * program started by an installer (redirection guard), so they are never used.
     */
    static Path python() { return python(DIR); }

    private static Path python(Path dir) {
        try (var st = Files.newDirectoryStream(dir.resolve("python"), "cpython-3.12.*")) {
            String exe = Os.MAC ? "bin/python3.12" : "python.exe";
            for (Path p : st) if (Files.isRegularFile(p.resolve(exe))) return p.resolve(exe);
        } catch (IOException ignored) { }
        return null;
    }

    /** What nvidia-smi says about the first card: name, memory in MB, driver and hardware generation. Null without an NVIDIA card. On a Mac: its Apple chip, which shares the Mac's memory. */
    record Card(String name, int memory, double driver, double generation) { }

    static Card card() {
        List<String> out = Collections.synchronizedList(new ArrayList<>());
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        if (Os.MAC) {
            try { Tools.run(List.of("/usr/sbin/sysctl", "-n", "machdep.cpu.brand_string", "hw.memsize"), out::add, () -> System.nanoTime() > end); return apple(out); }
            catch (IOException | InterruptedException e) { return null; }
        }
        try {
            Tools.run(List.of("nvidia-smi", "--query-gpu=name,memory.total,driver_version,compute_cap", "--format=csv,noheader,nounits"), out::add, () -> System.nanoTime() > end);
            return out.isEmpty() ? null : card(out.get(0));
        } catch (IOException | InterruptedException e) { return null; }
    }

    /** From lines like "Apple M4 Max" and "137438953472". */
    static Card apple(List<String> l) {
        try { return l.get(0).startsWith("Apple") ? new Card(l.get(0).trim(), (int) (Long.parseLong(l.get(1).trim()) >> 20), 0, 0) : null; }
        catch (RuntimeException e) { return null; }
    }

    static Card card(String line) {
        String[] p = line.split("\\s*,\\s*");
        try { return new Card(p[0], (int) Double.parseDouble(p[1]), Double.parseDouble(p[2].replaceFirst("^(\\d+\\.\\d+).*", "$1")), Double.parseDouble(p[3])); }
        catch (RuntimeException e) { return null; }
    }

    /**
     * The PyTorch build that works with this card. CUDA 13.0 needs a GTX 16, RTX 20 or newer card (generation 7.5) and driver 580;
     * the CUDA 12.6 build still covers cards back to the GTX 900 series, but not the RTX 50 series (12.0), which has 12.8.
     */
    static String build(Card c) {
        if (Os.MAC) return c == null ? "cpu" : "mps";
        if (c == null || c.memory < MIN_MB) return "cpu";
        if (c.generation >= 7.5 && c.driver >= 580) return "cu130";
        if (c.generation >= 12) return c.driver >= 570 ? "cu128" : "cpu";
        return c.generation >= 5 && c.driver >= 528 ? "cu126" : "cpu";
    }

    static final int MIN_MB = 1900; // a "2 GB" card reports a little less

    /** One line for the user about how stems will run on this computer. */
    static String hardware(Card c) {
        if (Os.MAC) return c == null ? "No Apple chip was found, so stems will run on the processor. This works, but is slower." : "The graphics part of your " + c.name + " will be used, through Metal.";
        if (c == null) return "No NVIDIA card was found, so stems will run on the processor. This works, but is slower.";
        if (!build(c).equals("cpu")) return "Your " + c.name + " will be used.";
        return "Your " + c.name + (c.memory < MIN_MB ? " has less than 2 GB of memory" : c.generation < 5 ? " is too old" : " needs a newer NVIDIA driver")
                + ", so stems will run on the processor, which is slower.";
    }

    /** Set by the user: use the processor even if there is a card. */
    static volatile boolean processorOnly = "cpu".equals(System.getProperty("stems.device"));

    /** The PyTorch version of the installed add-on ("cu130", "cpu"), or "" without one. */
    static String version() {
        try { return installed() ? Files.readString(ready()).replaceFirst("(?s)^torch [^+]*\\+(\\w+),.*", "$1") : ""; } catch (IOException e) { return ""; }
    }

    /** True if songs will be split on the graphics card. */
    static boolean gpu(Card c) { return c != null && !processorOnly && (version().startsWith("cu") || version().equals("mps")); }

    /** Runs a small sum on the card with the installed version. Null if that works, or else the reason. */
    static String test(BooleanSupplier cancel) throws InterruptedException {
        try {
            Tools.run(List.of(python().toString(), "-c", "import torch\nassert torch." + (Os.MAC ? "backends.mps" : "cuda") + ".is_available(), '" + (Os.MAC ? "this version of macOS does not offer it to PyTorch" : "the installed version finds no usable NVIDIA card")
                    + "'\nx = torch.ones(64, 64, device='" + Os.GPU + "')\nassert (x @ x)[0, 0].item() == 64"),
                    env(), l -> { }, l -> { }, cancel);
            return null;
        } catch (IOException e) { return e.getMessage().replaceFirst("^\\w+Error: ", ""); }
    }

    // ------------------------------------------------------------------ how long it takes here

    /** Seconds that every run needs to start, and seconds per minute of music for 4 stems at normal quality. */
    record Speed(String device, double start, double perMinute) {
        /** Seconds for a 4-minute song. */
        double song(Kind k, Quality q) { return start + 4 * perMinute * effort(k, q); }
    }

    private static String device(Card c) { return gpu(c) ? c.name : "Processor " + (Os.MAC ? c == null ? "Mac" : c.name : System.getenv("PROCESSOR_IDENTIFIER")) + " x" + Runtime.getRuntime().availableProcessors(); }
    private static Path note(Card c) { return DIR.resolve(Mlx.use(c) ? "speed-mlx.txt" : gpu(c) ? "speed-card.txt" : "speed-processor.txt"); }

    /** What was measured on this hardware before, or null. Kept with the add-on, so sister apps share it. */
    static Speed speed(Card c) {
        if (!installed()) return null;
        try {
            List<String> l = Files.readAllLines(note(c));
            return l.size() >= 3 && l.get(0).equals(device(c)) ? new Speed(l.get(0), Double.parseDouble(l.get(1)), Double.parseDouble(l.get(2))) : null;
        } catch (IOException | NumberFormatException e) { return null; }
    }

    /** Notes the speed of the MLX engine, which has just been installed. */
    static void keep(Speed s) throws IOException {
        Card c = card();
        if (c != null) Files.write(DIR.resolve("speed-mlx.txt"), List.of(c.name, String.valueOf(s.start), String.valueOf(s.perMinute)));
    }

    /** Times the real model on 18 seconds of noise; what the sound is makes no difference. The first round only warms up. */
    static Speed measure(Card c, BooleanSupplier cancel) throws IOException, InterruptedException {
        if (Mlx.use(c)) { Speed s = Mlx.measure(c.name, cancel); keep(s); return s; }
        String dev = gpu(c) ? Os.GPU : "cpu";
        double[] t = new double[3];
        Tools.run(List.of(python().toString(), "-c", "import time\na = time.time()\nimport torch, demucs.separate\nfrom demucs.pretrained import get_model\nfrom demucs.apply import apply_model\nb = time.time()\nget_model('htdemucs')\n"
                + "c = time.time()\nm = get_model('htdemucs')\nm.eval()\nd = time.time()\nx = torch.randn(1, 2, 44100 * 18) * 0.1\n"
                + "def go():\n    s = time.time()\n    apply_model(m, x, shifts=0, split=True, overlap=0.25, device='" + dev + "')\n    return time.time() - s\nw = go()\nn = min(go(), go())\nprint('SPEED', b - a + d - c + max(0, w - n), n)"),
                env(), l -> { if (l.startsWith("SPEED ")) { String[] p = l.split(" "); t[0] = 1; t[1] = Double.parseDouble(p[1]); t[2] = Double.parseDouble(p[2]); } }, l -> { }, cancel);
        if (t[0] == 0) throw new IOException("The speed couldn't be measured.");
        // The model takes pieces of 7.8 seconds, each overlapping the last by a quarter: 4 of them here, and 10.3 in a minute of a long song.
        Speed s = new Speed(device(c), t[1] + 1, t[2] / 4 * 10.3);
        Files.write(note(c), List.of(s.device, String.valueOf(s.start), String.valueOf(s.perMinute)));
        return s;
    }

    /** "45 seconds", "3 minutes", "1.5 hours": rounded, because it is only a guide. */
    static String about(double sec) {
        if (sec < 20) return Math.max(1, Math.round(sec)) + " seconds";
        if (sec < 90) return Math.round(sec / 5) * 5 + " seconds";
        if (sec < 600) { double m = Math.round(sec / 30) / 2.0; return (m == Math.rint(m) ? String.valueOf((int) m) : String.valueOf(m)) + " minutes"; }
        if (sec < 5400) return Math.round(sec / 60) + " minutes";
        double h = Math.round(sec / 1800) / 2.0;
        return (h == Math.rint(h) ? String.valueOf((int) h) : String.valueOf(h)) + " hours";
    }

    static Map<String, String> env() {
        Map<String, String> m = new HashMap<>(Map.of("UV_PYTHON_INSTALL_DIR", DIR.resolve("python").toString(), "UV_CACHE_DIR", DIR.resolve("cache").toString(),
                "UV_PYTHON_PREFERENCE", "only-managed", "UV_NO_CONFIG", "1", "UV_NO_PROGRESS", "1", "UV_PYTHON_INSTALL_BIN", "0",
                "HF_HOME", DIR.resolve("models").toString(), "TORCH_HOME", DIR.resolve("models").toString(), "HF_HUB_DISABLE_TELEMETRY", "1", "HF_HUB_DISABLE_SYMLINKS_WARNING", "1"));
        m.put("PYTHONPATH", site().toString());
        m.put("PYTHONNOUSERSITE", "1");
        if (Os.MAC) m.put("PYTORCH_ENABLE_MPS_FALLBACK", "1"); // anything Metal can't do goes to the processor instead of failing
        return m;
    }

    static void install(BiConsumer<String, Double> status, BooleanSupplier cancel) throws IOException, InterruptedException {
        Path before = DIR;
        DIR = Tools.HOME.resolve("stems");
        try { fetch(status, cancel); }
        catch (IOException | InterruptedException e) { if (complete(before)) DIR = before; throw e; } // another app's copy may still be fine
    }

    private static void fetch(BiConsumer<String, Double> status, BooleanSupplier cancel) throws IOException, InterruptedException {
        Files.createDirectories(DIR);
        if (Tools.find("uv") == null) Tools.install("uv", status);
        String uv = Tools.need("uv").toString();
        String kind = System.getProperty("stems.build", Os.MAC ? "mps" : build(card()));
        status.accept("Stems 1/3 · Setting up Python…", -1.0);
        IOException failed = null;
        // Under redirection guard uv stops at its own junction, but only after Python is fully unpacked.
        try { uv(cancel, uv, "python", "install", "3.12"); } catch (IOException e) { failed = e; }
        if (python() == null) throw failed != null ? failed : new IOException("Python was not installed.");
        String python = python().toString();
        Tools.run(List.of(python, "-c", "import ssl, ctypes, sqlite3"), l -> { }, cancel);
        // Replacing an installed version: the old one comes back if this fails.
        Path env = DIR.resolve("env"), old = DIR.resolve("env.old"), note = DIR.resolve("ready.old");
        if (Files.isDirectory(env) && Files.isRegularFile(ready())) { Exporter.deleteTree(old); Files.move(env, old); Files.move(ready(), note, StandardCopyOption.REPLACE_EXISTING); }
        else Exporter.deleteTree(env);
        try {
            status.accept("Stems 2/3 · Getting PyTorch" + (Os.MAC ? "…" : kind.equals("cpu") ? " (processor version)…" : " for your NVIDIA card (2 to 3 GB)…"), -1.0);
            if (Os.MAC) uv(cancel, uv, "pip", "install", "--python", python, "--target", site().toString(), "torch==" + TORCH); // the one Mac version does both
            else uv(cancel, uv, "pip", "install", "--python", python, "--target", site().toString(), "--index-url", "https://download.pytorch.org/whl/" + kind, "torch==" + TORCH + "+" + kind);
            status.accept("Stems 3/3 · Getting Demucs…", -1.0);
            uv(cancel, uv, "pip", "install", "--python", python, "--target", site().toString(), "demucs==" + DEMUCS, "numpy"); // demucs needs numpy but does not say so
            uv(cancel, uv, "cache", "clean");
            Tools.run(List.of(python, "-c", "import torch, demucs.separate"), env(), l -> { }, l -> { }, cancel);
            Files.writeString(ready(), "torch " + TORCH + "+" + kind + ", demucs " + DEMUCS + "\n");
            status.accept("Stems · Measuring how fast this computer is…", -1.0);
            try { measure(card(), cancel); } catch (IOException ignored) { /* only an estimate, and it can be measured later */ }
        } catch (IOException | InterruptedException e) {
            if (Files.isDirectory(old)) { Exporter.deleteTree(env); Files.move(old, env); Files.move(note, ready(), StandardCopyOption.REPLACE_EXISTING); }
            throw e;
        }
        Exporter.deleteTree(old);
        Files.deleteIfExists(note);
    }

    private static void uv(BooleanSupplier cancel, String... cmd) throws IOException, InterruptedException {
        Tools.run(List.of(cmd), env(), l -> { }, l -> { }, cancel);
    }

    // ------------------------------------------------------------------ what the user can choose

    enum Kind {
        VOCALS("Vocals + instrumental", "Vocals + instr.", "htdemucs", 1, "Vocals", "Instrumental"),
        FOUR("4 stems", "4 stems", "htdemucs", 1, "Vocals", "Drums", "Bass", "Other"),
        BEST("4 stems, best (slower)", "4 stems, best", "htdemucs_ft", 4, "Vocals", "Drums", "Bass", "Other"),
        SIX("6 stems (adds guitar, piano)", "6 stems", "htdemucs_6s", 1, "Vocals", "Drums", "Bass", "Other", "Guitar", "Piano");
        final String label, brief, model;
        final int passes;
        final List<String> parts;
        Kind(String l, String b, String m, int p, String... s) { label = l; brief = b; model = m; passes = p; parts = List.of(s); }
        @Override public String toString() { return label; }
    }

    enum Format {
        FLAC("FLAC", "flac", "-c:a", "flac", "-sample_fmt", "s32", "-bits_per_raw_sample", "24"), WAV("WAV 24-bit", "wav", "-c:a", "pcm_s24le"),
        MP3("MP3 320", "mp3", "-c:a", "libmp3lame", "-b:a", "320k", "-id3v2_version", "3");
        final String label, ext;
        final List<String> args;
        Format(String l, String e, String... a) { label = l; ext = e; args = List.of(a); }
        @Override public String toString() { return label; }
    }

    /** Demucs splits the song "shifts" times at slightly different offsets and averages the results. */
    enum Quality {
        NORMAL("Normal quality", 1, "0.25"), HIGH("High quality", 3, "0.35"), MAX("Maximum quality", 10, "0.5");
        final String label, overlap;
        final int shifts;
        Quality(String l, int s, String o) { label = l; shifts = s; overlap = o; }
        @Override public String toString() { return label; }
    }

    /** How much more work these options are than 4 stems at normal quality: more models, more rounds, and more overlap between pieces. */
    static double effort(Kind k, Quality q) { return k.passes * q.shifts * (1 - Double.parseDouble(Quality.NORMAL.overlap)) / (1 - Double.parseDouble(q.overlap)); }
    static final double LONG = 10; // from here on a processor needs hours
    static final double LAPTOP = 71; // measured: seconds for 4 minutes of music with an effort of 1, on an 8-core Ryzen AI 7 350

    /** How one song is split, and which of the parts are kept. */
    record Recipe(Kind kind, List<String> parts, Quality quality, Format format) {
        static Recipe all(Kind k, Quality q, Format f) { return new Recipe(k, k.parts, q, f); }
        /** Which settings made a stem, as noted in stems.txt. */
        String made() { return kind.model + " " + quality.name(); }
        String brief() {
            return (parts.size() == kind.parts.size() ? kind.brief : String.join(", ", parts) + (kind == Kind.BEST ? " (best)" : ""))
                    + (quality == Quality.NORMAL ? "" : " · " + (quality == Quality.MAX ? "Max" : quality.label.replace(" quality", ""))) + " · " + format.label;
        }
    }

    /** Whether one song or track is split, and how. */
    static final class Pick {
        boolean on;
        Recipe recipe;
    }

    /** How stems are arranged inside the Stems folder. */
    enum Folders {
        ONE("One folder"), SONG("Folder per song"), STEM("Folder per stem");
        final String label;
        Folders(String l) { label = l; }
        @Override public String toString() { return label; }
    }
    static volatile Folders folders = Folders.ONE;

    /** A song to split. Its stems are named after it: "01 - Artist - Title (Vocals).flac". album names the folders for each stem. */
    record Job(Path song, Recipe recipe, Folders folders, String album) {
        Job(Path song, Recipe recipe) { this(song, recipe, Stems.folders, ""); }

        String name() {
            String f = song.getFileName().toString();
            return Exporter.safe(f.contains(".") ? f.substring(0, f.lastIndexOf('.')) : f, 140);
        }
        String file(String part) { return name() + " (" + part + ")." + recipe.format.ext; }
        Path root() { return song.resolveSibling("Stems"); }
        /** Where this part goes. A song's own folder is shortened, because its name is in the path twice and Windows has a limit. */
        Path home(String part) {
            return switch (folders) {
                case ONE -> root();
                case SONG -> root().resolve(Exporter.safe(name(), 80));
                case STEM -> root().resolve(album.isBlank() ? part : Exporter.safe(album, 100) + " (" + part + ")");
            };
        }
    }

    // ------------------------------------------------------------------ existing stems

    /** A stem counts as done only if it was made after the song was last saved. */
    private static boolean fresh(Path stem, Path song) {
        try { return Files.getLastModifiedTime(stem).compareTo(Files.getLastModifiedTime(song)) >= 0; } catch (IOException e) { return false; }
    }

    private static final String NOTES = "stems.txt";

    /** Which settings made each stem file: "Song (Vocals).flac = htdemucs NORMAL". */
    private static Map<String, String> notes(Path dir) {
        Map<String, String> m = new TreeMap<>();
        try {
            for (String l : Files.readAllLines(dir.resolve(NOTES))) { int i = l.lastIndexOf(" = "); if (i > 0) m.put(l.substring(0, i), l.substring(i + 3)); } // a title may have one too
        } catch (IOException ignored) { /* none yet */ }
        return m;
    }

    enum Choice { REPLACE, SEPARATE, SKIP }

    private static final String UNKNOWN = Kind.FOUR.model + " " + Quality.NORMAL.name(); // stems from before notes were kept
    static final List<String> NAMES = List.of("Vocals", "Instrumental", "Drums", "Bass", "Other", "Guitar", "Piano");

    /** "htdemucs_ft MAX" -> "Best model, Maximum quality": used for folder names and in the question to the user. */
    static String describe(String made) {
        String[] p = made.split(" ");
        String m = p[0].equals(Kind.BEST.model) ? "Best model, " : p[0].equals(Kind.SIX.model) ? "6 stems, " : "";
        for (Quality q : Quality.values()) if (p.length > 1 && q.name().equals(p[1])) return m + q.label;
        return m + Quality.NORMAL.label;
    }

    /** The folders for versions that are kept apart, such as "Maximum quality". */
    private static final List<String> VERSIONS = Arrays.stream(Kind.values()).flatMap(k -> Arrays.stream(Quality.values()).map(q -> describe(k.model + " " + q.name()))).distinct().toList();

    /** Every name this stem of the song can have. */
    private static List<String> names(Job j, String part) { return Arrays.stream(Format.values()).map(f -> j.name() + " (" + part + ")." + f.ext).toList(); }

    private static boolean holds(Path dir, Job j, String part) { return Files.isDirectory(dir) && names(j, part).stream().anyMatch(f -> Files.isRegularFile(dir.resolve(f))); }

    /** True once the user chose to keep versions apart for this song. */
    private static boolean separated(Job j) { return NAMES.stream().anyMatch(p -> VERSIONS.stream().anyMatch(v -> holds(j.home(p).resolve(v), j, p))); }

    /** Where this stem belongs: in its folder, or in one for its quality in there. */
    static Path target(Job j, String part) { return separated(j) ? j.home(part).resolve(describe(j.recipe.made())) : j.home(part); }

    /** True if these exact stems exist, are newer than the song, and were made with the same settings. */
    static boolean done(Job j) {
        for (String p : j.recipe.parts) {
            Path dir = target(j, p);
            if (!fresh(dir.resolve(j.file(p)), j.song) || !notes(dir).getOrDefault(j.file(p), UNKNOWN).equals(j.recipe.made())) return false;
        }
        return true;
    }

    /** The same for a job whose folder names haven't been worked out. */
    static boolean made(Job j) {
        String a = j.folders == Folders.STEM ? placed(j) : null;
        return done(a == null ? j : new Job(j.song, j.recipe, j.folders, a));
    }

    /** The settings of an existing stem that splitting would overwrite with a different version, or null. */
    static String clash(Job j) {
        for (String p : j.recipe.parts) {
            Path dir = target(j, p);
            String old = notes(dir).getOrDefault(j.file(p), UNKNOWN);
            if (Files.exists(dir.resolve(j.file(p))) && !old.equals(j.recipe.made())) return old;
        }
        return null;
    }

    private static void move(Path from, Path to) throws IOException {
        Files.createDirectories(to.getParent());
        Files.move(from, to);
        Map<String, String> old = notes(from.getParent());
        String made = old.remove(from.getFileName().toString());
        writeNotes(from.getParent(), old);
        Map<String, String> now = notes(to.getParent()); // read after, because it can be the same folder
        now.put(to.getFileName().toString(), made == null ? UNKNOWN : made);
        writeNotes(to.getParent(), now);
    }

    /** Moves the stems of a song into folders named after the settings that made them. */
    static void separate(Job j) throws IOException {
        for (String p : NAMES) {
            Path dir = j.home(p);
            Map<String, String> notes = notes(dir);
            for (String f : names(j, p)) if (Files.isRegularFile(dir.resolve(f))) move(dir.resolve(f), dir.resolve(describe(notes.getOrDefault(f, UNKNOWN))).resolve(f));
        }
    }

    private static List<Path> dirs(Path root) {
        try (var st = Files.list(root)) { return st.filter(Files::isDirectory).toList(); } catch (IOException e) { return List.of(); }
    }

    /**
     * Brings a song's stems to the names and folders used now, so they needn't be made again: earlier versions wrote Stems\Song\Vocals.flac,
     * and the user may have changed the folder option. Returns whether anything moved.
     */
    static boolean adopt(Job j) throws IOException {
        boolean any = false;
        Path root = j.root(), first = root.resolve(j.name());
        List<Path> all = dirs(root);
        for (String p : NAMES) {
            Set<Path> from = new LinkedHashSet<>(List.of(first, root.resolve(Exporter.safe(j.name(), 80)), root, root.resolve(p)));
            for (Path d : all) if (d.getFileName().toString().endsWith(" (" + p + ")")) from.add(d);
            for (Path src : from) for (int i = 0; i <= VERSIONS.size(); i++) {
                String v = i < VERSIONS.size() ? VERSIONS.get(i) : "";
                Path dir = src.resolve(v), to = j.home(p).resolve(v);
                if (!Files.isDirectory(dir)) continue;
                for (Format f : Format.values()) {
                    String name = j.name() + " (" + p + ")." + f.ext;
                    for (String old : src.equals(first) ? List.of(name, p + "." + f.ext) : List.of(name)) {
                        if (!Files.isRegularFile(dir.resolve(old)) || Files.exists(to.resolve(name))) continue;
                        move(dir.resolve(old), to.resolve(name));
                        dropSheet(dir); // what is left in there gets a new one the next time
                        any = true;
                    }
                }
                if (!dir.equals(root)) dir.toFile().delete(); // only works when it is empty
            }
        }
        return any;
    }

    // ------------------------------------------------------------------ a folder for each stem

    /** The album in the name of the folder that already has stems of this song, or null. */
    private static String placed(Job j) {
        for (Path d : dirs(j.root())) for (String p : NAMES) {
            String n = d.getFileName().toString();
            if (!n.equals(p) && (!n.endsWith(" (" + p + ")") || n.equals(Exporter.safe(j.name(), 80)))) continue;
            if (holds(d, j, p) || VERSIONS.stream().anyMatch(v -> holds(d.resolve(v), j, p))) return n.equals(p) ? "" : n.substring(0, n.length() - p.length() - 3);
        }
        return null;
    }

    private static final String OURS = "REM Written by Mixcarver";

    private static boolean ours(Path cue) { try { return Files.readString(cue).startsWith(OURS); } catch (IOException e) { return false; } }

    private static void dropSheet(Path dir) throws IOException {
        try (var st = Files.list(dir)) { for (Path p : st.filter(x -> x.toString().endsWith(".cue")).toList()) if (ours(p)) Files.delete(p); }
    }

    /** A cue sheet for a stem's folder: opened in a player, it plays that stem of every song in order. */
    static void sheet(Job j, String part, String ffmpeg, BooleanSupplier cancel) throws IOException, InterruptedException {
        Path dir = target(j, part), home = j.home(part), cue = dir.resolve(home.getFileName() + (dir.equals(home) ? "" : " - " + dir.getFileName()) + ".cue");
        String end = " (" + part + ")." + j.recipe.format.ext;
        if (!Files.isDirectory(dir) || Files.exists(cue) && !ours(cue)) return;
        List<Path> files;
        try (var st = Files.list(dir)) { files = st.filter(p -> p.getFileName().toString().endsWith(end)).sorted().toList(); }
        if (files.isEmpty()) return;
        if (Files.exists(cue)) {
            String now = Files.readString(cue);
            boolean same = now.lines().filter(l -> l.startsWith("FILE ")).count() == files.size();
            for (Path p : files) same &= now.contains("FILE \"" + p.getFileName() + "\"") && fresh(cue, p);
            if (same) return;
        }
        StringBuilder b = new StringBuilder(OURS + "\nTITLE \"" + Exporter.q(home.getFileName().toString()) + "\"\n");
        int n = 1;
        for (Path p : files) {
            Map<String, String> t = tags(p, ffmpeg, cancel);
            String name = p.getFileName().toString();
            b.append("FILE \"").append(name).append(name.endsWith(".mp3") ? "\" MP3\n" : "\" WAVE\n").append(String.format("  TRACK %02d AUDIO\n", n++))
                    .append("    TITLE \"").append(Exporter.q(t.getOrDefault("title", name.substring(0, name.lastIndexOf('.'))))).append("\"\n");
            if (!t.getOrDefault("artist", "").isBlank()) b.append("    PERFORMER \"").append(Exporter.q(t.get("artist"))).append("\"\n");
            b.append("    INDEX 01 00:00:00\n");
        }
        Files.writeString(cue, b);
    }

    private static String plain(String album) { return album == null ? "" : Exporter.safe(album.replaceFirst("^Album - ", ""), 60).replaceFirst("^untitled$", ""); }

    private static <T> T most(Collection<T> all) {
        Map<T, Integer> n = new LinkedHashMap<>();
        for (T t : all) n.merge(t, 1, Integer::sum);
        return n.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
    }

    /** "Album - Artist". The artist is the album's own, or the one on most of its songs, with or without guests. */
    static String title(String album, List<Map<String, String>> tags, List<Path> existing) {
        for (Path d : existing) for (String p : NAMES) { // songs saved later go where the rest of the album is
            String n = d.getFileName().toString(), end = " (" + p + ")";
            if (n.endsWith(end) && (n.equals(album + end) || n.startsWith(album + " - "))) return n.substring(0, n.length() - end.length());
        }
        String artist = most(tags.stream().map(t -> t.getOrDefault("album_artist", "")).toList());
        if (artist == null || artist.isBlank()) {
            List<String> all = tags.stream().map(t -> t.getOrDefault("artist", "")).filter(s -> !s.isBlank()).toList();
            artist = "";
            long best = tags.size() / 2;
            for (String a : new LinkedHashSet<>(all)) {
                long n = all.stream().filter(x -> x.equals(a) || x.matches("(?is)" + java.util.regex.Pattern.quote(a) + "\\s*([,;/&]|feat|ft|with|x ).*")).count();
                if (n > best) { best = n; artist = a; }
            }
        }
        artist = Exporter.safe(artist, 40);
        return artist.equals("untitled") || artist.startsWith("RTRFM 92.1") || album.toLowerCase(Locale.ROOT).contains(artist.toLowerCase(Locale.ROOT)) ? album : album + " - " + artist;
    }

    /** Names the folders for songs saved next to each other: by album where that is what they are, or else after the folder they are in. */
    static List<String> albums(Path dir, List<Map<String, String>> tags) {
        String here = dir.getFileName() == null ? "" : dir.getFileName().toString();
        List<Path> existing = dirs(dir.resolve("Stems"));
        List<String> all = tags.stream().map(t -> plain(t.get("album"))).toList();
        String top = most(all);
        if (top != null && !top.isBlank() && Collections.frequency(all, top) * 2 > all.size() && (here.equals("Tracks") || here.toLowerCase(Locale.ROOT).contains(top.toLowerCase(Locale.ROOT))))
            return Collections.nCopies(all.size(), title(top, tags, existing));
        List<String> out = new ArrayList<>();
        boolean whole = all.stream().allMatch(a -> !a.isBlank() && Collections.frequency(all, a) > 1);
        for (String a : all) {
            if (!whole) { out.add(plain(here)); continue; }
            List<Map<String, String>> of = new ArrayList<>();
            for (int i = 0; i < all.size(); i++) if (all.get(i).equals(a)) of.add(tags.get(i));
            out.add(title(a, of, existing));
        }
        return out;
    }

    private static Map<String, String> tags(Path song, String ffmpeg, BooleanSupplier cancel) throws IOException, InterruptedException {
        Map<String, String> m = new HashMap<>();
        Path f = Files.createTempFile("tags-", ".txt");
        try {
            Tools.run(List.of(ffmpeg, "-loglevel", "error", "-nostdin", "-y", "-i", song.toString(), "-map_chapters", "-1", "-f", "ffmetadata", f.toString()), l -> { }, cancel);
            for (String l : Files.readAllLines(f)) { int i = l.indexOf('='); if (i > 0) m.putIfAbsent(l.substring(0, i).toLowerCase(Locale.ROOT), l.substring(i + 1).replaceAll("\\\\(.)", "$1").strip()); }
        } catch (IOException e) { /* no tags, so it goes by the folder's name */ } finally { Files.deleteIfExists(f); }
        return m;
    }

    /** Works out the folder names, if there is to be one for each stem. */
    private static List<Job> place(List<Job> jobs, String ffmpeg, Consumer<String> status, BooleanSupplier cancel) throws IOException, InterruptedException {
        Map<Job, String> names = new HashMap<>();
        Map<Path, List<Job>> together = new LinkedHashMap<>();
        for (Job j : jobs) if (j.folders == Folders.STEM) { names.put(j, placed(j)); together.computeIfAbsent(j.song.toAbsolutePath().getParent(), k -> new ArrayList<>()).add(j); }
        for (var e : together.entrySet()) {
            if (e.getValue().stream().allMatch(j -> names.get(j) != null)) continue;
            status.accept("Stems · reading the album's name…");
            List<Map<String, String>> tags = new ArrayList<>();
            for (Job j : e.getValue()) tags.add(tags(j.song, ffmpeg, cancel));
            List<String> found = albums(e.getKey(), tags);
            for (int i = 0; i < found.size(); i++) if (names.get(e.getValue().get(i)) == null) names.put(e.getValue().get(i), found.get(i));
        }
        return jobs.stream().map(j -> j.folders == Folders.STEM ? new Job(j.song, j.recipe, j.folders, names.get(j)) : j).toList();
    }

    private static void writeNotes(Path dir, Map<String, String> notes) throws IOException {
        if (notes.isEmpty()) { Files.deleteIfExists(dir.resolve(NOTES)); return; }
        Files.write(dir.resolve(NOTES), notes.entrySet().stream().map(e -> e.getKey() + " = " + e.getValue()).toList());
    }

    // ------------------------------------------------------------------ splitting

    static boolean cardTrouble(String m) { return m != null && m.matches("(?is).*(cuda|\\bmps\\b|metal|out of memory|cudnn|kernel image|nvidia).*"); }

    private static final int BATCH = 10; // loads the model once per batch, while keeping temporary files small
    private static final java.util.regex.Pattern PERCENT = java.util.regex.Pattern.compile("(\\d{1,3})%\\|");

    /** Songs that the same Demucs run can do together: only which parts are kept, and their format, may differ. */
    static List<List<Job>> batches(List<Job> jobs) {
        Map<String, List<Job>> groups = new LinkedHashMap<>();
        for (Job j : jobs) groups.computeIfAbsent(j.recipe.made() + (j.recipe.kind == Kind.VOCALS), k -> new ArrayList<>()).add(j);
        List<List<Job>> out = new ArrayList<>();
        for (List<Job> g : groups.values()) for (int i = 0; i < g.size(); i += BATCH) out.add(g.subList(i, Math.min(g.size(), i + BATCH)));
        return out;
    }

    /** Puts ready-made parts of a song where the splitter would leave them: out/vocals.wav and so on. watch gets lines such as "40%|". */
    interface Pretend { void run(Path out, Consumer<String> watch, BooleanSupplier cancel) throws IOException, InterruptedException; }

    static int split(List<Job> jobs, boolean skip, Function<List<Job>, Choice> ask, Consumer<String> log, BiConsumer<String, Double> status, BooleanSupplier cancel)
            throws IOException, InterruptedException { return split(jobs, skip, ask, log, status, cancel, null); }

    /**
     * Writes "Song (Vocals).flac" and so on into a Stems folder next to each song. Returns how many songs were split.
     * ask is called at most once, before any work, with the songs whose stems would be replaced by a different version.
     */
    static int split(List<Job> jobs, boolean skip, Function<List<Job>, Choice> ask, Consumer<String> log, BiConsumer<String, Double> status, BooleanSupplier cancel, Pretend pretend)
            throws IOException, InterruptedException {
        String ffmpeg = Tools.need("ffmpeg").toString();
        jobs = place(jobs.stream().distinct().toList(), ffmpeg, m -> status.accept(m, -1.0), cancel);
        int renamed = 0;
        for (Job j : jobs) try { if (adopt(j)) renamed++; } catch (IOException e) { log.accept("  Couldn't rename the existing stems of " + j.name() + ": " + e.getMessage()); }
        if (renamed > 0) log.accept("  Moved the existing stems of " + renamed + (renamed == 1 ? " song" : " songs") + " to their new names and folder.");
        List<Job> todo = jobs.stream().filter(j -> !skip || !done(j)).toList();
        if (todo.size() < jobs.size()) log.accept("  Stems already there for " + (jobs.size() - todo.size()) + ", skipped.");
        List<Job> clashes = todo.stream().filter(j -> clash(j) != null).toList();
        Set<Job> apart = new HashSet<>();
        if (!clashes.isEmpty()) {
            status.accept("Stems · waiting for your choice…", -1.0);
            Choice c = ask.apply(clashes);
            if (c == Choice.SEPARATE) apart.addAll(clashes);
            if (c == Choice.SKIP) {
                todo = todo.stream().filter(j -> !clashes.contains(j)).toList();
                log.accept("  Kept the existing stems of " + clashes.size() + (clashes.size() == 1 ? " song." : " songs."));
            }
        }
        Card card = todo.isEmpty() ? null : card();
        boolean gpu = gpu(card), fast = Mlx.use(card);
        double base = 0, total = todo.size();
        int made = 0;
        for (List<Job> group : batches(todo)) {
            Path tmp = Files.createTempDirectory("stems-");
            try {
                Kind kind = group.get(0).recipe.kind;
                Quality q = group.get(0).recipe.quality;
                List<Job> batch = new ArrayList<>();
                List<String> wavs = new ArrayList<>();
                for (Job j : group) {
                    status.accept("Stems · preparing " + j.song.getFileName(), -1.0);
                    Path wav = tmp.resolve("s" + batch.size() + ".wav");
                    Tools.run(List.of(ffmpeg, "-loglevel", "error", "-nostdin", "-y", "-i", j.song.toString(), "-map", "0:a:0", "-ar", "44100", "-ac", "2",
                            "-c:a", "pcm_f32le", wav.toString()), l -> { }, cancel);
                    double need = memory(Files.size(wav), kind), have = MEMORY;
                    if (need > have * 0.8) {
                        log.accept(String.format("  Skipped %s: splitting something this long needs about %.0f GB of memory, and this computer has %.0f GB. Cut it into tracks first.",
                                j.song.getFileName(), need, have));
                        Files.delete(wav);
                        total--;
                        continue;
                    }
                    batch.add(j); wavs.add(wav.toString());
                }
                if (batch.isEmpty()) continue;
                List<String> cmd = new ArrayList<>(List.of(python().toString(), "-m", "demucs", "-n", kind.model, "-d", gpu ? Os.GPU : "cpu",
                        "--float32", "--clip-mode", "none", "--shifts", String.valueOf(q.shifts), "--overlap", q.overlap, "-o", tmp.resolve("out").toString(), "--filename", "{track}/{stem}.{ext}"));
                if (kind == Kind.VOCALS) cmd.addAll(List.of("--two-stems", "vocals"));
                cmd.addAll(wavs);
                double from = base, all = total;
                double[] seen = {0, 0}; // finished passes, last percentage
                status.accept("Stems · loading the model (the first time downloads it)…", -1.0);
                Consumer<String> watch = l -> {
                    if (l.contains("B/s")) return; // the model's own download bar
                    var m = PERCENT.matcher(l);
                    if (!m.find()) return;
                    double p = Integer.parseInt(m.group(1));
                    if (p < seen[1]) seen[0]++;
                    seen[1] = p;
                    double done = Math.min(batch.size(), (seen[0] + p / 100) / (kind.passes * q.shifts));
                    int k = Math.min(batch.size() - 1, (int) done);
                    status.accept("Stems " + (int) (from + k + 1) + "/" + (int) all + " · " + batch.get(k).song.getFileName(), (from + done) / all);
                };
                boolean split = false;
                if (pretend != null) {
                    for (int i = 0; i < batch.size(); i++) pretend.run(Files.createDirectories(tmp.resolve("out").resolve(kind.model).resolve("s" + i)), watch, cancel);
                    split = true;
                } else if (fast) try {
                    Mlx.run(Mlx.command(kind, q, tmp.resolve("out"), wavs), () -> {
                        log.accept("  The graphics chip took too long, so the MLX engine is trying again in smaller steps.");
                        seen[0] = seen[1] = 0;
                        Exporter.deleteTree(tmp.resolve("out"));
                    }, l -> { }, watch, cancel);
                    split = true;
                }
                catch (IOException e) {
                    log.accept("  The MLX engine couldn't do this (" + e.getMessage() + "). Using the standard one instead.");
                    fast = false;
                    seen[0] = seen[1] = 0;
                    Exporter.deleteTree(tmp.resolve("out"));
                }
                if (!split) try { Tools.run(cmd, env(), l -> { }, watch, cancel); }
                catch (IOException e) {
                    if (!gpu || !cardTrouble(e.getMessage())) throw e;
                    // Better slow than not at all: do this and the remaining songs on the processor.
                    log.accept("  The graphics card couldn't do this (" + e.getMessage() + "). Using the processor instead, which is slower.");
                    gpu = false;
                    seen[0] = seen[1] = 0;
                    cmd.set(cmd.indexOf(Os.GPU), "cpu");
                    Exporter.deleteTree(tmp.resolve("out"));
                    Tools.run(cmd, env(), l -> { }, watch, cancel);
                }
                for (int i = 0; i < batch.size(); i++) {
                    Job j = batch.get(i);
                    status.accept("Stems · saving " + j.song.getFileName(), (base + batch.size()) / total);
                    // Old stems only move or get replaced now, when the new ones are ready.
                    if (apart.contains(j)) separate(j);
                    save(j, fast ? "demucs-mlx " + Mlx.VERSION : "demucs " + DEMUCS, tmp.resolve("out").resolve(kind.model).resolve("s" + i), tmp, ffmpeg, log, cancel);
                    log.accept("  Stems of " + j.name() + ": " + (j.folders == Folders.STEM ? j.root() : target(j, j.recipe.parts.get(0))));
                    made++;
                }
                base += batch.size();
            } finally { Exporter.deleteTree(tmp); }
        }
        Set<Path> sheets = new HashSet<>();
        for (Job j : jobs) if (j.folders == Folders.STEM) for (String p : j.recipe.parts)
            if (sheets.add(target(j, p))) try { sheet(j, p, ffmpeg, cancel); } catch (IOException e) { log.accept("  Couldn't write a cue sheet: " + e.getMessage()); }
        if (Credit.list) for (Job j : jobs) try { sources(j, ffmpeg, cancel); } catch (IOException e) { log.accept("  Couldn't list the sources: " + e.getMessage()); }
        return made;
    }

    /** The finished stems of a song that were made with these settings. */
    static List<Path> files(Job j) {
        if (!made(j)) return List.of();
        String a = j.folders == Folders.STEM ? placed(j) : null;
        Job x = a == null ? j : new Job(j.song, j.recipe, j.folders, a);
        return x.recipe.parts.stream().map(p -> target(x, p).resolve(x.file(p))).toList();
    }

    private static void sources(Job j, String ffmpeg, BooleanSupplier cancel) throws IOException, InterruptedException {
        List<Path> files = files(j);
        if (files.isEmpty() || cancel.getAsBoolean()) return;
        List<String> text = new ArrayList<>();
        Tools.run(List.of(ffmpeg, "-loglevel", "error", "-nostdin", "-i", j.song.toString(), "-map_chapters", "-1", "-f", "ffmetadata", "pipe:1"), text::add, cancel);
        Map<String, String> tags = new LinkedHashMap<>();
        Media.metadata(text, tags, new ArrayList<>());
        Credit.Origin o = Credit.of(tags, tags.getOrDefault("artist", ""), tags.getOrDefault("title", j.name()), 0, 0);
        for (int i = 0; i < files.size(); i++) Credit.write(files.get(i).getParent(), Map.of(files.get(i).getFileName().toString(), o), j.recipe.parts.get(i).toLowerCase(Locale.ROOT) + " only, separated with Demucs");
    }

    /** Converts the parts the user wants, with the song's tags, and moves them into place. */
    private static void save(Job j, String engine, Path from, Path tmp, String ffmpeg, Consumer<String> log, BooleanSupplier cancel) throws IOException, InterruptedException {
        Path tags = tmp.resolve("tags.txt");
        Tools.run(List.of(ffmpeg, "-loglevel", "error", "-nostdin", "-y", "-i", j.song.toString(), "-map_chapters", "-1", "-f", "ffmetadata", tags.toString()), l -> { }, cancel);
        String text = Files.readString(tags);
        Map<String, Path> to = new HashMap<>();
        for (String p : j.recipe.parts) to.put(p, target(j, p)); // before anything changes in there
        for (String part : j.recipe.parts) {
            Format f = j.recipe.format;
            Files.writeString(tags, Credit.fit(text.replaceFirst("(?m)^(title=.*)$", "$1 (" + part + ")"), f.ext));
            Path wav = from.resolve((part.equals("Instrumental") ? "no_vocals" : part.toLowerCase(Locale.ROOT)) + ".wav"), out = tmp.resolve("part." + f.ext);
            List<String> c = new ArrayList<>(List.of(ffmpeg, "-loglevel", "error", "-nostdin", "-y", "-i", wav.toString(), "-f", "ffmetadata", "-i", tags.toString(), "-map", "0:a:0", "-map_metadata", "1"));
            c.addAll(f.args);
            c.add(out.toString());
            Tools.run(c, l -> { }, cancel);
            Path dir = Files.createDirectories(to.get(part));
            Files.move(out, dir.resolve(j.file(part)), StandardCopyOption.REPLACE_EXISTING);
            Map<String, String> notes = notes(dir);
            notes.put(j.file(part), j.recipe.made());
            writeNotes(dir, notes);
        }
        Map<String, Path> all = new LinkedHashMap<>();
        for (String part : j.recipe.kind.parts) all.put(part, from.resolve((part.equals("Instrumental") ? "no_vocals" : part.toLowerCase(Locale.ROOT)) + ".wav"));
        Library.measure(j.song, all, engine, j.recipe.kind.model, j.recipe.quality.shifts, text, ffmpeg, log, cancel);
    }

    /** This computer's memory in GB. */
    private static final double MEMORY = ((com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean()).getTotalMemorySize() / 1073741824.0;

    /** Demucs holds a whole song and all its stems in memory. Measured: 6.6 GB for 20 minutes with 4 stems, 9.6 with the best model. */
    static double memory(long wavBytes, Kind k) { return 1.5 + wavBytes / 1073741824.0 * (k.passes > 1 || k == Kind.SIX ? 25 : 19); }
}
