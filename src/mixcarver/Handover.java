package mixcarver;

import java.io.IOException;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;

/** Passes files and links to the Mixcarver window that is already open, so that a double-click doesn't open a second one. */
final class Handover {
    private static final String NEW = ".open";
    static int patience = 4000; // milliseconds until the other window is taken to be stuck

    private Handover() { }

    /** True if an open window has taken them, so this one isn't needed. session is the folder the open window has locked. */
    static boolean give(List<String> what, Path session) {
        if (session == null || what.isEmpty() || !taken(session.resolve("lock"))) return false;
        List<String> l = new ArrayList<>();
        for (String s : what) { // the other window was started in another folder
            try { Path p = Paths.get(s); if (Files.exists(p)) s = p.toAbsolutePath().toString(); } catch (InvalidPathException ignored) { /* a link */ }
            l.add(s);
        }
        Path f = null;
        try {
            Path dir = Files.createDirectories(session.resolve("in")), t = Files.createTempFile(dir, "x", ".tmp");
            Files.write(t, Json.write(Map.of("in", l)).getBytes(StandardCharsets.UTF_8));
            f = Files.move(t, dir.resolve(t.getFileName().toString().replace(".tmp", NEW)), StandardCopyOption.ATOMIC_MOVE);
            for (long end = System.nanoTime() + patience * 1_000_000L; System.nanoTime() < end; ) { if (!Files.exists(f)) return true; Thread.sleep(50); }
            return !Files.deleteIfExists(f); // gone just now means that it was taken after all
        } catch (IOException | InterruptedException e) { return false; }
    }

    private static boolean taken(Path lock) {
        if (!Files.exists(lock)) return false;
        try (FileChannel c = FileChannel.open(lock, StandardOpenOption.WRITE)) { FileLock l = c.tryLock(); if (l == null) return true; l.release(); return false; }
        catch (IOException | OverlappingFileLockException e) { return false; }
    }

    /** What was handed over since the last time. Each is claimed first, so nothing is opened twice. */
    static List<String> take(Path session) {
        List<String> out = new ArrayList<>();
        Path dir = session.resolve("in");
        if (Files.isDirectory(dir)) try (var st = Files.newDirectoryStream(dir, "*" + NEW)) {
            for (Path p : st) try {
                Path mine = Files.move(p, dir.resolve(p.getFileName() + ".taken"), StandardCopyOption.ATOMIC_MOVE);
                try { for (Object o : YouTube.list(Json.parse(new String(Files.readAllBytes(mine), StandardCharsets.UTF_8)), "in")) out.add(String.valueOf(o)); }
                finally { Files.deleteIfExists(mine); }
            } catch (IOException | RuntimeException ignored) { /* the other one opens it itself */ }
        } catch (IOException | DirectoryIteratorException ignored) { }
        return out;
    }

    /** What an earlier run left behind isn't wanted any more. */
    static void clear(Path session) { Exporter.deleteTree(session.resolve("in")); }
}
