package mixcarver;

import java.nio.file.*;
import java.util.*;

/** Loads one link, saves its first song, prints what the file says: SitesTest <output folder> <mp3|m4a> <link>. Downloads for real. */
public final class SitesTest {
    public static void main(String[] a) throws Exception {
        StringBuilder b = new StringBuilder("== " + a[2] + "\n");
        try {
            Model.Source s = YouTube.source(a[2]);
            YouTube.load(s);
            b.append("   " + s.site().name() + (s.album ? " album" : s.playlist ? " playlist" : " song") + ": " + s.title + " (" + s.items.size() + ")\n");
            if (s.playlist) YouTube.names(s, i -> { }, () -> false);
            for (Model.Item i : s.items.subList(0, Math.min(3, s.items.size()))) b.append("   " + i.index + ". " + i.artist + " | " + i.title + " | " + i.album + " | " + Exporter.hms(i.duration) + " | tracks " + i.marks().size() + (i.preview ? " PREVIEW" : "") + (i.locked ? " LOCKED" : "") + (YouTube.small(i) == null ? " no small picture" : "") + "\n");
            Exporter.Options o = new Exporter.Options();
            o.outDir = Path.of(a[0]).resolve(s.site().name()); o.format = a[1].equals("m4a") ? Exporter.Format.SAME : Exporter.Format.MP3_320;
            o.art = Cover.Mode.OWN; o.square = true;
            for (var f : Exporter.export(s, s.items.get(0), null, o, new HashSet<>(), x -> { }, (m, d) -> { }, () -> false)) {
                b.append("   saved " + Path.of(a[0]).relativize(f.file()) + " " + Files.size(f.file()) / 1000 + " kB\n");
                Tools.run(List.of(Tools.need("ffmpeg").toString(), "-hide_banner", "-i", f.file().toString(), "-f", "null", "-"), l -> { }, () -> false);
                Tools.run(List.of(Tools.need("ffmpeg").toString(), "-v", "error", "-i", f.file().toString(), "-f", "ffmetadata", "-"), l -> { if (l.matches("(title|artist|album|date|track|comment)=.*")) b.append("     " + l + "\n"); }, () -> false);
                break;
            }
        } catch (Trouble t) { b.append("   " + t.title + "\n     " + t.why + "\n     " + t.fix + "\n"); }
        System.out.println(b);
    }
}
