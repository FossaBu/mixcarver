package mixcarver;

import mixcarver.Wire.*;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** The connection between a phone and a computer, both played by this computer. Needs no network. */
public class WireTest {
    static int bad;
    static void ok(String s, boolean v) { System.out.println((v ? "ok    " : "WRONG ") + s); if (!v) bad++; }
    interface Job<T> { T go(Socket s) throws Exception; }
    static final ExecutorService POOL = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; });

    /** Runs both ends; an end that fails gives its exception. */
    static Object[] both(Job<?> phone, Job<?> pc) throws Exception {
        try (ServerSocket d = new ServerSocket(0, 1, InetAddress.getLoopbackAddress()); Socket c = new Socket(d.getInetAddress(), d.getLocalPort()); Socket p = d.accept()) { return run(phone, p, pc, c); }
    }
    static Object[] run(Job<?> phone, Socket p, Job<?> pc, Socket c) throws Exception {
        Future<Object> a = POOL.submit(() -> end(phone, p)), b = POOL.submit(() -> end(pc, c));
        return new Object[]{a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS)};
    }
    static Object end(Job<?> j, Socket s) { try { return j.go(s); } catch (Exception e) { try { s.close(); } catch (IOException x) { } return e; } }

    /** Passes bytes on, changing the one at that place. */
    static void pipe(Socket from, Socket to, long change) {
        POOL.submit(() -> { try { InputStream i = from.getInputStream(); OutputStream o = to.getOutputStream(); long n = 0; for (int b; (b = i.read()) >= 0; n++) { o.write(n == change ? b ^ 1 : b); } } catch (IOException e) { } finally { try { to.close(); } catch (IOException e) { } } });
    }

    public static void main(String[] a) throws Exception {
        for (int i = 0; i < 20; i++) {
            Object[] r = both(s -> Wire.meet(s, true), s -> Wire.meet(s, false));
            Meeting x = (Meeting) r[0], y = (Meeting) r[1];
            if (!x.code().equals(y.code()) || !Arrays.equals(x.key(), y.key()) || !x.code().matches("\\d{6}")) { ok("pairing gives both the same code and key", false); return; }
        }
        ok("pairing gives both the same code and key, 20 times", true);

        // Somebody in between has to make two separate pairings, so the codes differ
        int same = 0;
        for (int i = 0; i < 20; i++) try (ServerSocket d1 = new ServerSocket(0); ServerSocket d2 = new ServerSocket(0)) {
            Future<Object[]> left = POOL.submit(() -> both(s -> Wire.meet(s, true), s -> Wire.meet(s, false))), right = POOL.submit(() -> both(s -> Wire.meet(s, true), s -> Wire.meet(s, false)));
            if (((Meeting) left.get()[0]).code().equals(((Meeting) right.get()[1]).code())) same++;
        }
        ok("somebody in between shows different codes", same == 0);
        // and one that waits to see the phone's numbers can't change its own afterwards
        Object[] r = both(s -> Wire.meet(s, true), s -> { OutputStream o = s.getOutputStream(); o.write(Wire.join(Wire.random(32))); s.getInputStream().readNBytes(100); o.write(Wire.join(java.security.KeyPairGenerator.getInstance("EC").generateKeyPair().getPublic().getEncoded(), Wire.random(32))); return 1; });
        ok("a key that doesn't fit its promise is refused: " + r[0], r[0] instanceof IOException);

        byte[] key = Wire.random(32), other = Wire.random(32);
        Path f = Files.createTempFile("wire", ".bin"), g = Files.createTempFile("wire", ".out");
        byte[] song = new byte[5_000_123]; new Random(1).nextBytes(song); Files.write(f, song);
        Job<Object> phone = s -> { Line l = Wire.open(s, key, true); l.say("song", true, "name", "Ünï \"q\" 🎵"); l.send(f, song.length, p -> { }, () -> false); return l.hear(); };
        Job<Object> pc = s -> { Line l = Wire.open(s, key, false); Object o = l.hear(); l.receive(g, song.length, p -> { }, () -> false); l.say("finished", true); return o; };
        r = both(phone, pc);
        ok("a message and a file arrive whole", "Ünï \"q\" 🎵".equals(Json.str(r[1], "name")) && Json.bool(r[0], "finished") && Files.mismatch(f, g) < 0);
        r = both(s -> Wire.open(s, key, true), s -> Wire.open(s, other, false));
        ok("a computer with another key is refused: " + r[1], r[0] instanceof IOException && r[1] instanceof IOException);
        r = both(s -> Wire.open(s, other, true), s -> { Wire.open(s, key, false); return "in"; });
        ok("a phone with another key is refused", r[1] instanceof IOException);

        // The same with a byte changed on the way: in the greeting, in a message and in the file
        for (long at : new long[]{3, 60, 120, 135, 160, 300, 70_000, 2_000_000}) try (ServerSocket d = new ServerSocket(0); ServerSocket e = new ServerSocket(0);
                Socket c = new Socket("127.0.0.1", d.getLocalPort()); Socket m1 = d.accept(); Socket m2 = new Socket("127.0.0.1", e.getLocalPort()); Socket p = e.accept()) {
            pipe(m2, m1, at); pipe(m1, m2, -1);
            Files.write(g, new byte[0]);
            r = run(phone, p, pc, c);
            ok("a byte changed at " + at + " is noticed: " + r[1], r[1] instanceof IOException);
        }
        // Junk instead of a device
        r = both(s -> { s.getOutputStream().write(Wire.random(4000)); return 1; }, s -> Wire.open(s, key, false));
        ok("junk is refused: " + r[1], r[1] instanceof IOException);

        byte[] n = Wire.random(16), call = Wire.call(n), w = Wire.answer(n, 51234, key), q = Wire.answer(n, 51234, null);
        ok("a call is understood", Arrays.equals(Wire.called(call, call.length), n) && Wire.called(w, w.length) == null);
        ok("an answer names the port", Wire.answered(w, w.length, n, key) == 51234 && Wire.answered(q, q.length, n, null) == 51234);
        ok("only from that phone, to that call", Wire.answered(w, w.length, n, other) == 0 && Wire.answered(w, w.length, Wire.random(16), key) == 0 && Wire.answered(q, q.length, n, key) == 0 && Wire.answered(w, w.length, n, null) == 0);
        ok("the internet is not nearby", !Wire.near(InetAddress.getByName("8.8.8.8")) && !Wire.near(InetAddress.getLoopbackAddress()));
        Path there = Paths.get("../Mixcarver-Android/app/src/main/java/mixcarver/Wire.java");
        if (Files.exists(there)) ok("the phone app has the same file", Files.readString(there).replace("\r", "").equals(Files.readString(Paths.get("src/mixcarver/Wire.java")).replace("\r", "")));
        Files.delete(f); Files.delete(g);
        System.out.println(bad == 0 ? "ALL FINE" : bad + " WRONG");
        System.exit(bad == 0 ? 0 : 1);
    }
}
