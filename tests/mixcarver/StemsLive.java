package mixcarver;

import java.nio.file.*;
import java.util.*;

/** Live: "StemsLive install" installs the add-on as the app does; "StemsLive KIND FORMAT QUALITY folders..." splits songs. */
public final class StemsLive {
    static List<Path> songs(String[] a) throws Exception {
        List<Path> out = new ArrayList<>();
        for (String d : Arrays.copyOfRange(a, 3, a.length)) try (var st = Files.walk(Paths.get(d))) {
            st.filter(p -> p.toString().matches(".*\\.(mp3|m4a)") && !p.toString().contains("Stems")).forEach(out::add);
        }
        return out;
    }

    public static void main(String[] a) throws Exception {
        long t = System.nanoTime();
        String[] last = {""};
        double[] top = {0};
        int[] mid = {0};
        java.util.function.BiConsumer<String, Double> st = (m, f) -> {
            String k = m.startsWith("Getting") ? "Getting" : m;
            if (!k.equals(last[0])) { last[0] = k; System.out.printf("%.0fs %s [%.2f]%n", (System.nanoTime() - t) / 1e9, m, f); }
            if (f > 1.0001) System.out.println("PROGRESS OVER 100%: " + f);
            if (f >= 0 && f < top[0]) System.out.println("PROGRESS WENT BACK " + top[0] + " -> " + f);
            top[0] = Math.max(top[0], f);
            if (f > 0 && f < 1) mid[0]++;
        };
        if (a[0].equals("install")) Stems.install(st, () -> false);
        else System.out.println("split " + Stems.split(songs(a).stream().map(p -> new Stems.Job(p, Stems.Recipe.all(Stems.Kind.valueOf(a[0]), Stems.Quality.valueOf(a[2]), Stems.Format.valueOf(a[1])))).toList(), true, c -> { System.out.println("ASKED about " + c.size()); return Stems.Choice.valueOf(System.getProperty("choice", "SKIP")); }, System.out::println, st, () -> false));
        System.out.printf("finished in %.0fs, top progress %.2f, %d updates on the way%n", (System.nanoTime() - t) / 1e9, top[0], mid[0]);
        System.exit(0);
    }
}
