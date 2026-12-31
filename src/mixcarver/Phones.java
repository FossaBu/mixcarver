package mixcarver;

import mixcarver.Wire.*;

import java.io.IOException;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.*;

/** Splits songs for a phone with Mixcarver on it. This computer looks for phones it was paired with and connects to one that has work. */
final class Phones {
    /** What this needs from the window. */
    interface Host {
        /** Takes the computer for one song. False if it is doing something else. */
        boolean begin(String what);
        void end(String what);
        BooleanSupplier cancel();
        void log(String s);
        void status(String text, double f);
    }
    /** Asked while pairing: do both screens show this code? Waits for the user. */
    interface Compare { boolean same(String phone, String code) throws InterruptedException; }

    private final Host host;
    private final List<Peer> peers = new ArrayList<>();
    private volatile boolean on, closed;
    private volatile Compare pairing;
    private volatile Consumer<String> paired;
    private final Thread thread = new Thread(this::look, "phones");

    Phones(Host host, boolean on) {
        this.host = host; this.on = on;
        try {
            Object all = Json.parse(Files.readString(file()));
            if (all instanceof List<?> l) for (Object o : l) peers.add(new Peer(Json.str(o, "name"), Base64.getDecoder().decode(Json.str(o, "key")), Json.str(o, "id")));
        } catch (IOException | RuntimeException ignored) { /* none yet */ }
        thread.setDaemon(true); thread.start();
    }

    private static Path file() { return Tools.HOME.resolve("phones.json"); }
    private void save() throws IOException {
        Files.createDirectories(Tools.HOME);
        List<Object> l = new ArrayList<>();
        for (Peer p : peers) { Map<String, Object> m = new LinkedHashMap<>(); m.put("name", p.name()); m.put("key", Base64.getEncoder().encodeToString(p.key())); m.put("id", p.id()); l.add(m); }
        Files.writeString(file(), Json.write(l));
    }

    synchronized List<String> names() { return peers.stream().map(Peer::name).toList(); }
    synchronized void forget(int i) throws IOException { peers.remove(i); save(); }
    /** A phone has one key at a time, so its earlier ones are of no use any more. Without an id, the name has to do. */
    private synchronized void add(Peer p) throws IOException { peers.removeIf(x -> x.id() == null || p.id() == null ? x.name().equals(p.name()) : x.id().equals(p.id())); peers.add(p); save(); }
    private synchronized List<Peer> all() { return List.copyOf(peers); }

    boolean on() { return on; }
    void on(boolean v) { on = v; wake(); }
    /** Looks for a phone to pair with until one was found, or null is given. done hears its name, or what went wrong after a "!". */
    void pair(Compare c, Consumer<String> done) { paired = done; pairing = c; wake(); }
    void close() { closed = true; wake(); }
    private void wake() { synchronized (thread) { thread.notifyAll(); } }

    static String name() {
        String n = System.getenv("COMPUTERNAME");
        if (n == null || n.isBlank()) try { n = InetAddress.getLocalHost().getHostName().replaceFirst("\\.local$", ""); } catch (IOException e) { n = "Computer"; }
        return n;
    }

    // ------------------------------------------------------------------ looking

    private void look() {
        while (!closed) try {
            if (pairing == null && (!on || all().isEmpty())) { synchronized (thread) { thread.wait(1000); } continue; }
            round();
        } catch (InterruptedException e) { return; }
        catch (IOException | RuntimeException e) { try { Thread.sleep(2000); } catch (InterruptedException x) { return; } } // no network, for example
    }

    private void round() throws IOException, InterruptedException {
        byte[] nonce = Wire.random(Wire.NONCE), b = new byte[100];
        try (DatagramSocket s = new DatagramSocket()) {
            s.setBroadcast(true);
            byte[] call = Wire.call(nonce);
            for (InterfaceAddress a : Wire.networks()) try { s.send(new DatagramPacket(call, call.length, a.getBroadcast(), Wire.PORT)); } catch (IOException ignored) { /* the next network may work */ }
            if (Boolean.getBoolean("wire.local")) s.send(new DatagramPacket(call, call.length, InetAddress.getLoopbackAddress(), Wire.PORT));
            long until = System.nanoTime() + 1_500_000_000L;
            for (long left; (left = (until - System.nanoTime()) / 1_000_000) > 0 && !closed; ) {
                s.setSoTimeout((int) left);
                DatagramPacket p = new DatagramPacket(b, b.length);
                try { s.receive(p); } catch (SocketTimeoutException e) { return; }
                if (!Wire.near(p.getAddress())) continue;
                Compare c = pairing;
                int port = c == null ? 0 : Wire.answered(b, p.getLength(), nonce, null);
                if (port > 0) { meet(p.getAddress(), port, c); return; }
                if (on) for (Peer x : all()) if ((port = Wire.answered(b, p.getLength(), nonce, x.key())) > 0) { serve(p.getAddress(), port, x); return; }
            }
        }
    }

    private static Socket connect(InetAddress a, int port) throws IOException { Socket s = new Socket(); try { s.connect(new InetSocketAddress(a, port), 4000); return s; } catch (IOException e) { s.close(); throw e; } }

    private void meet(InetAddress a, int port, Compare c) throws IOException, InterruptedException {
        try (Socket s = connect(a, port)) {
            Meeting m = Wire.meet(s, false);
            Consumer<String> tell = paired;
            try {
                m.line().say(hello());
                String phone = Trim.name(Json.str(m.line().hear(), "name"), "Phone");
                boolean yes = c.same(phone, m.code());
                m.line().say("same", yes);
                if (!yes) return;
                m.line().wait(120);
                Object answer = m.line().hear();
                if (!Json.bool(answer, "same")) { tell.accept("!It was cancelled on the phone."); return; }
                String id = Json.str(answer, "id");
                add(new Peer(phone, m.key(), id == null || id.isBlank() || id.length() > 100 ? null : id));
                m.line().say("kept", true);
                on = true;
                tell.accept(phone);
            } catch (IOException e) { tell.accept("!The phone stopped answering. Try again."); }
            finally { if (pairing == c) pairing = null; }
        }
    }

    /** What a phone is told about this computer. */
    private static Object[] hello() {
        Stems.Card c = Stems.card();
        Stems.Speed v = Stems.speed(c);
        return new Object[]{"name", name(), "ready", Stems.installed(), "start", v == null ? null : v.start(), "minute", v == null ? null : v.perMinute()};
    }

    // ------------------------------------------------------------------ working for a phone

    private void serve(InetAddress a, int port, Peer p) throws IOException, InterruptedException {
        try (Socket s = connect(a, port); Line line = Wire.open(s, p.key(), false)) {
            line.say(hello());
            while (true) {
                line.wait(60);
                Object o = line.hear();
                if (!Json.bool(o, "song")) return;
                song(line, p.name(), o);
            }
        }
    }

    private void song(Line line, String phone, Object o) throws IOException, InterruptedException {
        String title = Trim.name(Json.str(o, "name"), "a song");
        Stems.Recipe r;
        long size;
        try {
            Stems.Kind k = Stems.Kind.valueOf(Json.str(o, "kind"));
            Object keep = ((Map<?, ?>) o).get("parts");
            List<String> parts = k.parts.stream().filter(((List<?>) keep)::contains).toList();
            if (parts.isEmpty()) throw new IllegalArgumentException();
            r = new Stems.Recipe(k, parts, Stems.Quality.valueOf(Json.str(o, "quality")), Stems.Format.FLAC);
            size = Long.parseLong(Json.str(o, "size"));
        } catch (RuntimeException e) { throw new IOException("The phone asked for something this version doesn't know.", e); }
        Path tmp = Files.createTempDirectory("phone-");
        try {
            if (size < 0 || tmp.toFile().getUsableSpace() < size + 2_000_000_000L) { line.say("error", "The computer doesn't have enough free space."); return; }
            line.say("send", true);
            Path song = tmp.resolve("song.audio");
            AtomicBoolean gone = new AtomicBoolean();
            line.wait(30);
            line.receive(song, size, f -> { }, () -> closed);
            // The phone says every few seconds that it is still there, and "go" once it wants the files.
            line.wait(20);
            Thread ear = new Thread(() -> { try { while (!Json.bool(line.hear(), "go")) { } } catch (IOException e) { gone.set(true); } }, "phone-ear");
            ear.setDaemon(true); ear.start();
            Map<String, Path> made = work(line, phone, title, new Stems.Job(song, r, Stems.Folders.ONE, ""), gone);
            if (made == null) { line.say("error", problem); return; }
            line.say("made", true);
            ear.join(20_000);
            if (gone.get() || ear.isAlive()) throw new IOException("The phone went away.");
            for (var e : made.entrySet()) {
                long n = Files.size(e.getValue());
                line.say("part", e.getKey(), "size", n);
                line.send(e.getValue(), n, f -> { }, () -> closed);
            }
            line.say("finished", true);
        } finally { Exporter.deleteTree(tmp); }
    }

    private String problem = "";

    /** Null with a problem noted if it didn't work. */
    private Map<String, Path> work(Line line, String phone, String title, Stems.Job job, AtomicBoolean gone) throws IOException, InterruptedException {
        AtomicReference<Object[]> now = new AtomicReference<>(new Object[]{"text", "Starting"});
        AtomicBoolean over = new AtomicBoolean();
        Thread mouth = new Thread(() -> { try { while (!over.get() && !gone.get()) { line.say(now.get()); Thread.sleep(700); } } catch (IOException e) { gone.set(true); } catch (InterruptedException ignored) { } }, "phone-mouth");
        mouth.setDaemon(true); mouth.start();
        String[] last = {""};
        try {
            if (!Stems.installed()) { problem = "Stems aren't set up on the computer yet. In Mixcarver there, turn on Split into stems and press Install."; return null; }
            while (!host.begin("Splitting " + title + " for " + phone)) { if (gone.get() || closed) throw new IOException("The phone went away."); now.set(new Object[]{"text", "Waiting until the computer has finished its own work"}); Thread.sleep(500); }
            String end = "Stopped: the phone went away.";
            try {
                BooleanSupplier stop = host.cancel();
                int n = Stems.split(List.of(job), false, l -> Stems.Choice.REPLACE, s -> last[0] = s.strip(), (t, f) -> {
                    host.status("For " + phone + " · " + title, f);
                    now.set(f < 0 ? new Object[]{"text", t.contains("model") ? "Loading the model" : "Preparing"} : new Object[]{"done", Math.min(1, f)});
                }, () -> gone.get() || closed || stop.getAsBoolean());
                if (n == 0) { end = problem = last[0].isEmpty() ? "The computer couldn't split this song." : last[0]; return null; }
                Map<String, Path> made = new LinkedHashMap<>();
                for (String p : job.recipe().parts()) made.put(p, job.home(p).resolve(job.file(p)));
                end = "Split " + title + " for " + phone + ".";
                return made;
            } catch (InterruptedException e) {
                if (gone.get() || closed) throw new IOException("The phone went away.");
                end = "Cancelled."; problem = "It was cancelled on the computer.";
                return null;
            } catch (IOException e) {
                if (gone.get()) throw e;
                end = "Splitting for " + phone + " failed: " + e.getMessage(); problem = e.getMessage();
                return null;
            } finally { host.end(end); }
        } finally { over.set(true); mouth.join(3000); }
    }

    /** Names come from another device, so they are kept short and on one line. */
    static final class Trim { static String name(String s, String none) { s = s == null ? "" : s.replaceAll("[\\p{Cntrl}<>]", " ").strip(); return s.isEmpty() ? none : s.length() > 80 ? s.substring(0, 80) : s; } }
}
