package mixcarver;

import java.awt.*;
import java.awt.geom.*;
import javax.swing.Icon;

/** The small line drawings on the buttons, each on a square of 24 by 24. M, L and C are the pen's moves, Z closes the line, O is a circle and R a box with round corners. */
enum Glyph {
    PLUS("M 12 5 L 12 19 M 5 12 L 19 12"),
    CROSS("M 6 6 L 18 18 M 18 6 L 6 18"),
    CHECK("M 5 12.5 L 10 17.5 L 19 7"),
    SUN("O 12 12 4 M 12 2 L 12 5 M 12 19 L 12 22 M 2 12 L 5 12 M 19 12 L 22 12 M 5 5 L 7 7 M 17 17 L 19 19 M 5 19 L 7 17 M 17 7 L 19 5"),
    MOON("M 20 14.5 C 13 17 7 11 9.5 4 C 5.5 5.5 3 9 3.5 13 C 4 17.5 7.5 20.5 12 20.5 C 15.5 20.5 18.7 18 20 14.5 Z"),
    PHONE("R 7 2 10 20 3 M 11 18 L 13 18"),
    REFRESH("M 20 12 C 20 7 16 4 12 4 C 9 4 6 5.5 4.5 8 M 4 3 L 4 8 L 9 8 M 4 12 C 4 17 8 20 12 20 C 15 20 18 18.5 19.5 16 M 20 21 L 20 16 L 15 16"),
    GLOBE("O 12 12 9 M 3 12 L 21 12 M 12 3 C 8 8 8 16 12 21 M 12 3 C 16 8 16 16 12 21"),
    FILE_PLUS("M 14 3 L 6 3 L 6 21 L 18 21 L 18 7 Z M 12 10 L 12 17 M 8.5 13.5 L 15.5 13.5"),
    FOLDER_PLUS("M 3 5 L 9 5 L 11 8 L 21 8 L 21 19 L 3 19 Z M 12 10.5 L 12 16.5 M 9 13.5 L 15 13.5"),
    FOLDER("M 3 5 L 9 5 L 11 8 L 21 8 L 21 19 L 3 19 Z"),
    OPEN("M 14 4 L 20 4 L 20 10 M 20 4 L 11 13 M 18 14 L 18 20 L 4 20 L 4 6 L 10 6"),
    ROWS("M 4 6 L 20 6 M 4 12 L 20 12 M 4 18 L 20 18"),
    CLIPBOARD("R 5 4 14 17 2 M 9 2.5 L 15 2.5 L 15 6 L 9 6 Z M 9 11 L 15 11 M 9 15 L 15 15"),
    PICTURE("R 3 4 18 16 2 O 8.5 9.5 1.5 M 4 18 L 10 13 L 13 15.5 L 17 11 L 21 15"),
    CHIP("R 6 6 12 12 2 M 9 2.5 L 9 6 M 15 2.5 L 15 6 M 9 18 L 9 21.5 M 15 18 L 15 21.5 M 2.5 9 L 6 9 M 2.5 15 L 6 15 M 18 9 L 21.5 9 M 18 15 L 21.5 15"),
    DOWN("M 12 3 L 12 15 M 7 10.5 L 12 15.5 L 17 10.5 M 4 20 L 20 20"),
    MORE("M 6 9 L 12 15 L 18 9"),
    QUEUE_PLUS("M 3 6 L 17 6 M 3 12 L 12 12 M 3 18 L 10 18 M 17 12 L 17 20 M 13 16 L 21 16"),
    LIST("M 8 6 L 21 6 M 8 12 L 21 12 M 8 18 L 21 18 M 3.5 6 L 4 6 M 3.5 12 L 4 12 M 3.5 18 L 4 18"),
    PAGE("M 6 3 L 18 3 L 18 21 L 6 21 Z M 9 8 L 15 8 M 9 12 L 15 12 M 9 16 L 13 16"),
    BIN("M 4 6 L 20 6 M 9 6 L 9 3 L 15 3 L 15 6 M 6 6 L 7 21 L 17 21 L 18 6 M 10 10.5 L 10 16.5 M 14 10.5 L 14 16.5"),
    SEARCH("O 10.5 10.5 6.5 M 15.5 15.5 L 21 21"),
    BACK("M 8 4 L 3 9 L 8 14 M 3 9 L 14 9 C 18 9 21 11.5 21 15 C 21 18.5 18 20 14 20 L 9 20"),
    QUESTION("O 12 12 9 M 9.5 9.5 C 9.5 6.3 14.5 6.3 14.5 9.5 C 14.5 11.5 12 11.7 12 13.8 M 12 17 L 12 17.1"),
    PLAY("M 7 4 L 19 12 L 7 20 Z"),
    PAUSE("M 8 5 L 8 19 M 16 5 L 16 19"),
    STOP("R 5 5 14 14 2"),
    PLUG("M 9 2.5 L 9 8 M 15 2.5 L 15 8 M 6 8 L 18 8 L 18 11 C 18 14.5 15.5 17 12 17 C 8.5 17 6 14.5 6 11 Z M 12 17 L 12 21.5"),
    RADIO("O 12 10 2 M 12 12 L 12 21 M 7.5 14.5 C 5.2 12 5.2 8 7.5 5.5 M 16.5 14.5 C 18.8 12 18.8 8 16.5 5.5 M 4.5 17.5 C 0.8 13 0.8 7 4.5 2.5 M 19.5 17.5 C 23.2 13 23.2 7 19.5 2.5"),
    PERSON("O 12 8 4 M 4 21 C 4 12 20 12 20 21"),
    SNAP("M 4 4 L 4 20 M 20 12 L 9 12 M 13 8 L 9 12 L 13 16"),
    CUT("O 6 6 3 O 6 18 3 M 20 4 L 8.3 15.9 M 8.3 8.1 L 20 20 M 14.5 14.5 L 14.6 14.6");

    private static final Color OFF = new Theme.Shade(0x9698A8, 0x74778A);
    private final Path2D line = new Path2D.Double();

    Glyph(String way) {
        String[] t = way.split(" ");
        double[] v = new double[6];
        for (int i = 0; i < t.length; ) {
            char k = t[i++].charAt(0);
            int n = switch (k) { case 'M', 'L' -> 2; case 'O' -> 3; case 'R' -> 5; case 'C' -> 6; default -> 0; };
            for (int j = 0; j < n; j++) v[j] = Double.parseDouble(t[i++]);
            switch (k) {
                case 'M' -> line.moveTo(v[0], v[1]);
                case 'L' -> line.lineTo(v[0], v[1]);
                case 'C' -> line.curveTo(v[0], v[1], v[2], v[3], v[4], v[5]);
                case 'O' -> line.append(new Ellipse2D.Double(v[0] - v[2], v[1] - v[2], 2 * v[2], 2 * v[2]), false);
                case 'R' -> line.append(new RoundRectangle2D.Double(v[0], v[1], v[2], v[3], 2 * v[4], 2 * v[4]), false);
                default -> line.closePath();
            }
        }
    }

    /** The drawing at this size, in this colour, or in the colour of the button's text when there is none. */
    Icon icon(int size, Color c) {
        return new Icon() {
            public int getIconWidth() { return size; }
            public int getIconHeight() { return size; }
            public void paintIcon(Component on, Graphics g0, int x, int y) {
                Graphics2D g = Ui.smooth(g0.create());
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                g.translate(x, y); g.scale(size / 24.0, size / 24.0);
                g.setColor(!on.isEnabled() ? OFF : c != null ? c : on.getForeground());
                g.setStroke(new BasicStroke(2.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(line);
                g.dispose();
            }
        };
    }
}
