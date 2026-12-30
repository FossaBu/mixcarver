package mixcarver;

import java.util.function.BooleanSupplier;

/**
 * The computer's half of the phone app's LinkTest: really splits songs, and says yes to pairing by itself.
 * Run it with -Dmixcarver.home set to an empty folder, then start LinkTest on the phone. Songs called "Busy" and "Stop" get those treatments.
 */
public class PhoneServe {
    static long from = System.nanoTime();
    static synchronized void say(String s) { System.out.printf("%6.1f  %s%n", (System.nanoTime() - from) / 1e9, s); }

    public static void main(String[] a) throws Exception {
        say("stems " + Stems.installed() + ", " + Phones.name());
        Phones p = new Phones(new Phones.Host() {
            long busy; boolean stop, half;
            public boolean begin(String what) {
                if (what.contains("Busy")) { if (busy == 0) { busy = System.nanoTime(); say("pretending to be busy"); } if (System.nanoTime() - busy < 5e9) return false; }
                stop = what.contains("Stop"); half = false; say("BEGIN " + what); return true;
            }
            public void end(String what) { say("END " + what); }
            public BooleanSupplier cancel() { return () -> stop && half; }
            public void log(String s) { say(s); }
            public void status(String t, double f) { if (f < 0) half = true; }
        }, true);
        p.pair((phone, code) -> { say("CODE " + code + " with " + phone); return true; }, r -> say("PAIRED " + r));
        Thread.sleep(Integer.parseInt(a[0]) * 1000L);
        System.exit(0);
    }
}
