package mixcarver;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** The window for connecting phones: pairing, switching it off, and removing one. */
final class PhoneBox extends JDialog {
    private final Phones phones;
    private final Consumer<Boolean> keep;
    private final JPanel body = new JPanel();
    private String note = "";
    private boolean looking;
    private CompletableFuture<Boolean> asked;

    PhoneBox(JFrame owner, Phones phones, Consumer<Boolean> keep) {
        super(owner, "Split songs for your phone", true);
        this.phones = phones; this.keep = keep;
        body.setBackground(Ui.CARD);
        body.setBorder(new EmptyBorder(16, 18, 14, 18));
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        setContentPane(body);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);
        show(null, null);
        setLocationRelativeTo(owner);
    }

    private static JLabel text(String html) { JLabel l = new JLabel("<html><body style='width:330px'>" + html + "</body></html>"); l.setFont(Ui.font(Font.PLAIN, 13)); return l; }
    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;"); }
    private void put(JComponent c) { c.setAlignmentX(0); body.add(c); body.add(Box.createVerticalStrut(10)); }

    /** With a code: the question whether it is the same on both screens. */
    private void show(String phone, String code) {
        body.removeAll();
        if (code != null) {
            put(text("<b>" + esc(phone) + "</b> wants to connect. Does it show the same code?"));
            JLabel c = new JLabel(code.substring(0, 3) + " " + code.substring(3));
            c.setFont(Ui.font(Font.BOLD, 34)); c.setForeground(Ui.ACCENT);
            put(c);
            put(text("If the codes differ, another device may be in between. Press No and try again."));
            JButton yes = new Ui.MainButton("Yes, the same"), no = Ui.small("No", null, e -> answer(false));
            yes.addActionListener(e -> answer(true));
            put(Ui.row(yes, no));
        } else {
            put(text("Mixcarver on an Android phone can send songs here to be split into stems, and gets the stems back. It uses your Wi-Fi or a USB cable with USB tethering, is encrypted, and never goes through the internet."));
            List<String> names = phones.names();
            for (int i = 0; i < names.size(); i++) {
                int k = i;
                put(Ui.row(Ui.label(names.get(i).startsWith("<") ? "Phone" : names.get(i)), Box.createHorizontalGlue(), Ui.quiet("Remove", Glyph.BIN, e -> { try { phones.forget(k); note = "Removed."; } catch (IOException x) { note = "Couldn't save that: " + x.getMessage(); } show(null, null); })));
            }
            if (!names.isEmpty()) {
                JCheckBox on = Ui.check("Split songs for " + (names.size() == 1 ? "this phone" : "these phones") + " while Mixcarver is open", phones.on());
                on.addActionListener(e -> { phones.on(on.isSelected()); keep.accept(on.isSelected()); });
                put(on);
            }
            if (!Stems.installed()) put(text("Stems aren't set up on this computer yet. Turn on Split into stems in the main window first."));
            if (looking) put(text("<b>Looking for a phone…</b><br>On the phone, open Settings in Mixcarver. Under Stems, tap <b>Connect</b> next to Computer."));
            if (!note.isEmpty()) put(text(esc(note)));
            put(Ui.row(looking ? Ui.small("Stop looking", Glyph.STOP, e -> { stop(); show(null, null); }) : Ui.small("Pair a phone", Glyph.PHONE, e -> look()), Box.createHorizontalGlue(), Ui.quiet("Close", null, e -> dispose())));
        }
        body.revalidate(); body.repaint();
        pack();
    }

    private void look() {
        looking = true; note = "";
        phones.pair((phone, code) -> {
            CompletableFuture<Boolean> f = new CompletableFuture<>();
            SwingUtilities.invokeLater(() -> { if (!isDisplayable() || !looking) { f.complete(false); return; } asked = f; show(phone, code); });
            try { return f.get(); } catch (java.util.concurrent.ExecutionException e) { return false; }
        }, r -> SwingUtilities.invokeLater(() -> {
            looking = false; asked = null;
            boolean bad = r.startsWith("!");
            note = bad ? r.substring(1) : r + " is connected. Choose \"Your computer\" for stems on the phone.";
            if (!bad) keep.accept(true);
            if (isDisplayable()) show(null, null);
        }));
        show(null, null);
    }
    private void stop() { looking = false; phones.pair(null, null); }

    private void answer(boolean yes) {
        CompletableFuture<Boolean> f = asked;
        asked = null;
        if (!yes) { stop(); note = "Not connected."; } else { note = "Waiting for the phone to agree too…"; looking = false; }
        show(null, null);
        if (f != null) f.complete(yes);
    }

    @Override public void dispose() { if (asked != null) asked.complete(false); if (looking) stop(); super.dispose(); }
}
