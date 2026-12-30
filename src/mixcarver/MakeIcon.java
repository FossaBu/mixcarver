package mixcarver;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;

/** Build step: writes the .ico and the installer pictures. Usage: MakeIcon outDir [mac] */
public final class MakeIcon {
    public static void main(String[] a) throws Exception {
        Path out = Files.createDirectories(Paths.get(a[0]));
        if (a.length > 1 && a[1].equals("mac")) { mac(out); return; }
        int[] sizes = {16, 24, 32, 48, 64, 128, 256};
        ByteBuffer head = ByteBuffer.allocate(6 + 16 * sizes.length).order(ByteOrder.LITTLE_ENDIAN);
        head.putShort((short) 0).putShort((short) 1).putShort((short) sizes.length);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (int s : sizes) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            ImageIO.write(Ui.icon(s), "png", b);
            head.put((byte) s).put((byte) s).putShort((short) 0).putShort((short) 1).putShort((short) 32).putInt(b.size()).putInt(head.capacity() + body.size());
            b.writeTo(body);
        }
        try (OutputStream o = Files.newOutputStream(out.resolve("Mixcarver.ico"))) { o.write(head.array()); body.writeTo(o); }
        picture(110, 110, 90, out.resolve("wizard-small.bmp"));
        picture(410, 797, 260, out.resolve("wizard-large.bmp"));
        for (String look : new String[]{"look-light", "look-dark"}) { // examples of the two themes; Setup only shows bitmaps
            BufferedImage p = ImageIO.read(new File("installer", look + ".png")), b = new BufferedImage(p.getWidth(), p.getHeight(), BufferedImage.TYPE_INT_RGB);
            b.createGraphics().drawImage(p, 0, 0, null);
            ImageIO.write(b, "bmp", out.resolve(look + ".bmp").toFile());
        }
    }

    /** The pictures that iconutil makes an .icns from. A Mac leaves a margin around an icon. */
    private static void mac(Path out) throws IOException {
        for (int s : new int[]{16, 32, 128, 256, 512}) for (int k = 1; k <= 2; k++) {
            int n = s * k, in = Math.round(n * 824 / 1024f);
            BufferedImage b = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
            b.createGraphics().drawImage(Ui.icon(in), (n - in) / 2, (n - in) / 2, null);
            ImageIO.write(b, "png", out.resolve("icon_" + s + "x" + s + (k == 2 ? "@2x" : "") + ".png").toFile());
        }
    }

    private static void picture(int w, int h, int icon, Path file) throws IOException {
        BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.setColor(Color.WHITE); g.fillRect(0, 0, w, h);
        g.drawImage(Ui.icon(icon), (w - icon) / 2, (h - icon) / 2, null);
        g.dispose();
        ImageIO.write(b, "bmp", file.toFile());
    }
}
