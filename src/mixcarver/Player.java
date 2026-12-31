package mixcarver;

import javax.sound.sampled.*;
import java.io.*;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** Plays a file on this PC from any point. ffmpeg decodes it as it plays, so even a mix of many hours needs no extra space. */
final class Player {
    private static final AudioFormat CD = new AudioFormat(44100, 16, 2, true, false);
    private final String ffmpeg;
    private final Path file;
    private final Runnable changed;
    private final Consumer<String> trouble;
    private Run run;
    private double speed = 1;
    private double at; // where it stands while it isn't playing

    Player(String ffmpeg, Path file, Runnable changed, Consumer<String> trouble) { this.ffmpeg = ffmpeg; this.file = file; this.changed = changed; this.trouble = trouble; }

    static List<String> decode(String ffmpeg, Path file, double from, int rate, int channels) { return decode(ffmpeg, file, from, rate, channels, 1); }

    /** speed changes how fast it goes, not how high it sounds. */
    static List<String> decode(String ffmpeg, Path file, double from, int rate, int channels, double speed) {
        List<String> c = new java.util.ArrayList<>(List.of(ffmpeg, "-loglevel", "error", "-nostdin", "-ss", String.format(java.util.Locale.ROOT, "%.6f", from), "-i", file.toString(), "-map", "0:a:0"));
        if (speed != 1) { // above 2 the filter leaves sound out, so it is used twice
            double each = speed > 2 ? Math.sqrt(speed) : speed;
            String f = String.format(java.util.Locale.ROOT, "atempo=%.6f", each);
            c.addAll(List.of("-af", speed > 2 ? f + "," + f : f));
        }
        c.addAll(List.of("-ac", String.valueOf(channels), "-ar", String.valueOf(rate), "-f", "s16le", "pipe:1"));
        return c;
    }

    /** How loud each moment should be, from 0 to 1, or null to leave it as it is. */
    volatile java.util.function.DoubleUnaryOperator gain;
    void fade(byte[] b, int frames, double at, double each) {
        var g = gain;
        if (g == null) return;
        for (int i = 0; i < frames; i++) { // every single value, since a fade can be as short as a millisecond
            double v = g.applyAsDouble(at + i * each);
            if (v < 1) for (int p = i * 4; p < i * 4 + 4; p += 2) { int x = (int) Math.round((short) (b[p] & 255 | b[p + 1] << 8) * v); b[p] = (byte) x; b[p + 1] = (byte) (x >> 8); }
        }
    }

    /** Where to stop, or infinity to play to the end. It may change while it plays. */
    volatile double until = Double.POSITIVE_INFINITY;

    /** Where to go back to instead of stopping, or NaN. It may change while it plays. */
    volatile double loop = Double.NaN;

    synchronized double speed() { return speed; }
    synchronized void speed(double x) { if (x == speed) return; double t = at(); boolean on = run != null; stop(); speed = x; at = t; if (on) play(); }
    synchronized boolean playing() { return run != null; }
    synchronized double at() { return run == null ? at : run.at(); }
    synchronized void seek(double t) { boolean on = run != null; stop(); at = Math.max(0, t); if (on) play(); }
    synchronized void pause() { double t = at(); stop(); at = t; }
    synchronized void play() { stop(); run = new Run(at, speed); run.start(); }
    synchronized void stop() { if (run != null) { Run r = run; run = null; r.end(); } }

    private synchronized void over(Run r, String error) {
        if (run != r) return; // something else plays by now
        at = r.stopped >= 0 ? r.stopped : r.at();
        run = null;
        changed.run();
        if (error != null) trouble.accept(error);
    }

    /** From this value on, the sound comes from this moment of the file. */
    private record Round(long frame, double from) { }

    private final class Run extends Thread {
        final double from, speed;
        volatile boolean ended;
        volatile double stopped = -1; // the spot it was told to stop at
        volatile SourceDataLine line;
        volatile Process process, spare; // spare is already waiting at the start of the loop, so that no gap is heard
        private volatile List<Round> rounds = List.of();
        Run(double from, double speed) { super("player"); this.from = from; this.speed = speed; setDaemon(true); }

        double at() { SourceDataLine l = line; if (l == null) return from; long f = l.getLongFramePosition(); double t = from; for (Round r : rounds) if (r.frame <= f) t = r.from + (f - r.frame) / 44100.0 * speed; return t; }

        void end() { ended = true; SourceDataLine l = line; if (l != null) { l.stop(); l.flush(); } kill(process); kill(spare); }
        private void kill(Process p) { if (p != null) p.destroyForcibly(); }
        private Process open(double t) throws IOException { return new ProcessBuilder(decode(ffmpeg, file, t, 44100, 2, speed)).redirectError(ProcessBuilder.Redirect.DISCARD).start(); }

        @Override public void run() {
            String error = null;
            try (SourceDataLine l = AudioSystem.getSourceDataLine(CD)) {
                l.open(CD, 44100 * 4 / 4); // a quarter of a second
                process = open(from);
                if (ended) return;
                l.start();
                line = l;
                byte[] b = new byte[8192];
                long all = 0;
                boolean there;
                double start = from, ready = Double.NaN;
                while (true) {
                long done = 0;
                there = false;
                List<Round> l2 = new java.util.ArrayList<>(rounds.subList(Math.max(0, rounds.size() - 20), rounds.size())); l2.add(new Round(all, start)); rounds = l2;
                if (!Double.isNaN(loop)) { spare = open(ready = loop); if (ended) return; }
                try (InputStream in = process.getInputStream()) {
                    for (int n; !ended && (n = in.readNBytes(b, 0, b.length)) > 0; done += n / 4) { 
                        long left = until == Double.POSITIVE_INFINITY ? Long.MAX_VALUE : Math.max(0, Math.round((until - start) / speed * 44100) - done);
                        int some = (int) Math.min(n / 4, left);
                        fade(b, some, start + done / 44100.0 * speed, speed / 44100);
                        l.write(b, 0, some * 4);
                        if (some < n / 4 || left == some) { done += some; there = true; break; }
                    }
                }
                all += done;
                double back = loop;
                if (ended || Double.isNaN(back) || done == 0 || back >= until) break;
                kill(process);
                if (spare != null && ready == back) process = spare; else { kill(spare); process = open(back); }
                spare = null;
                if (ended) return;
                start = back;
                }
                if (!ended) l.drain();
                if (!ended) { if (there) stopped = until; over(this, null); }
            } catch (LineUnavailableException | IllegalArgumentException e) { error = (Os.MAC ? "The Mac" : "Windows") + " has no sound device to play this on.";
            } catch (IOException e) { if (!ended) error = "This couldn't be played: " + e.getMessage();
            } finally { kill(process); kill(spare); }
            if (error != null && !ended) over(this, error);
        }
    }
}
