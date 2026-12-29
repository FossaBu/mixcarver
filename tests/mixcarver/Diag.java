package mixcarver;

import java.nio.file.*;
import java.util.*;

/** Runs the stems Python the way the app does and writes everything it says to a file: Diag <outFile>. */
public final class Diag {
    public static void main(String[] a) throws Exception {
        StringBuffer b = new StringBuffer("console=" + (System.console() != null) + " cwd=" + Paths.get("").toAbsolutePath() + " home=" + System.getProperty("user.home") + "\n");
        String py = Stems.python().toString();
        for (List<String> c : List.of(List.of(py, "-V"), List.of(py, "-c", "import demucs.separate, torch; print(torch.cuda.is_available())"))) {
            b.append("> ").append(c).append('\n');
            try { Tools.run(c, Stems.env(), l -> b.append("out ").append(l).append('\n'), l -> b.append("err ").append(l).append('\n'), () -> false); b.append("ok\n"); }
            catch (Exception e) { b.append("FAILED ").append(e).append('\n'); }
        }
        Files.writeString(Paths.get(a[0]), b);
        System.exit(0);
    }
}
