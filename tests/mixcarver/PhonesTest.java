package mixcarver;

import mixcarver.Wire.*;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.net.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** The computer's side with a phone played by this program: one that goes silent, and one that asks for nonsense. Run with -Dwire.local=true and -Dmixcarver.home set to an empty folder. */
public class PhonesTest {
    static int bad;
    static void ok(String s, boolean v) { System.out.println((v ? "ok    " : "WRONG ") + s); if (!v) bad++; }
    static volatile String began, ended;
    static Phones.Host host() {
        return new Phones.Host() {
            public boolean begin(String w) { began = w; return true; }
            public void end(String w) { ended = w; }
            public BooleanSupplier cancel() { return () -> false; }
            public void log(String s) { }
            public void status(String t, double f) { }
        };
    }
    /** Answers one call and returns the connection. */
    static Socket called(DatagramSocket u, ServerSocket d, byte[] key) throws Exception {
        d.setSoTimeout(15000); u.setSoTimeout(15000);
        byte[] b = new byte[100], n;
        DatagramPacket p;
        do { p = new DatagramPacket(b, 100); u.receive(p); } while ((n = Wire.called(b, p.getLength())) == null);
        byte[] a = Wire.answer(n, d.getLocalPort(), key);
        u.send(new DatagramPacket(a, a.length, p.getSocketAddress()));
        return d.accept();
    }
    public static void main(String[] a) throws Exception {
        try (DatagramSocket u = new DatagramSocket(new InetSocketAddress("127.0.0.1", Wire.PORT)); ServerSocket d = new ServerSocket(0, 4, InetAddress.getLoopbackAddress())) {
            Phones p = new Phones(host(), false);
            String[] said = {null, null};
            p.pair((n, c) -> { said[0] = c; return true; }, r -> said[1] = r);
            byte[] key;
            try (Socket s = called(u, d, null)) {
                Meeting m = Wire.meet(s, true); m.line().hear(); m.line().say("name", "Test <b>\nphone"); m.line().say("same", true); m.line().hear(); ok("kept", Json.bool(m.line().hear(), "kept")); key = m.key();
                Thread.sleep(200); ok("same code, tidy name: " + p.names(), m.code().equals(said[0]) && p.names().equals(java.util.List.of("Test  b  phone")) && p.names().get(0).equals(said[1]));
            }
            ok("remembered after a restart", new Phones(host(), false).names().size() == 1);
            // Paired again and again: one entry per phone, also for the one above that gave no id
            byte[] old = key;
            for (String[] x : new String[][]{{"Test  b  phone", "one", "1"}, {"Test  b  phone", "one", "1"}, {"New name", "one", "1"}, {"New name", "two", "2"}, {"New name", "one", "2"}}) {
                p.pair((n, c) -> true, r -> { });
                try (Socket s = called(u, d, null)) { Meeting m = Wire.meet(s, true); m.line().hear(); m.line().say("name", x[0]); m.line().say("same", true, "id", x[1]); m.line().hear(); m.line().hear(); key = m.key(); }
                Thread.sleep(200); ok(x[0] + " with id " + x[1] + ": " + p.names(), p.names().size() == Integer.parseInt(x[2]) && new Phones(host(), false).names().equals(p.names()));
            }
            p.forget(0); ok("the other phone can be removed on its own", p.names().size() == 1);
            byte[] nonce = Wire.random(16), stale = Wire.answer(nonce, 999, old);
            ok("the old key counts for nothing", Wire.answered(stale, stale.length, nonce, key) == 0);
            for (Object[] q : new Object[][]{{"kind", "FOUR", "parts", java.util.List.of("../../x"), "quality", "NORMAL", "size", 5}, {"kind", "NONE", "parts", java.util.List.of("Vocals"), "quality", "NORMAL", "size", 5}, {"kind", "FOUR", "quality", "NORMAL", "size", 5}, {"kind", "FOUR", "parts", java.util.List.of("Vocals"), "quality", "NORMAL", "size", -1}})
                try (Socket s = called(u, d, key); Line l = Wire.open(s, key, true)) {
                    l.hear();
                    java.util.List<Object> o = new ArrayList<>(java.util.List.of("song", true, "name", "x")); o.addAll(Arrays.asList(q)); l.say(o.toArray());
                    String r; try { r = "" + l.hear(); } catch (java.io.IOException e) { r = "hung up"; }
                    ok("nonsense is refused: " + r, r.equals("hung up") || r.contains("error"));
                }
            // Goes silent while the computer works, without closing the connection
            try (Socket s = called(u, d, key)) {
                Line l = Wire.open(s, key, true); l.hear();
                java.nio.file.Path f = Tools.HOME.resolve("noise.wav");
                Tools.run(java.util.List.of(Tools.need("ffmpeg").toString(), "-loglevel", "error", "-y", "-f", "lavfi", "-i", "anoisesrc=d=1500:c=pink:a=0.2", "-ac", "2", "-ar", "44100", f.toString()), x -> { }, () -> false);
                long n = java.nio.file.Files.size(f);
                ended = null;
                l.say("song", true, "name", "Silent", "kind", "BEST", "parts", java.util.List.of("Vocals"), "quality", "MAX", "size", n); l.hear(); l.send(f, n, x -> { }, () -> false);
                long t = System.nanoTime();
                while (ended == null && System.nanoTime() - t < 45e9) Thread.sleep(100);
                ok(String.format("a silent phone is given up after %.0f s: %s, %s", (System.nanoTime() - t) / 1e9, began, ended), ended != null && ended.contains("went away"));
            }
            p.on(false);
            p.forget(0); ok("removed", p.names().isEmpty() && new Phones(host(), false).names().isEmpty());
        }
        System.out.println(bad == 0 ? "ALL FINE" : bad + " WRONG");
        System.exit(bad);
    }
}
