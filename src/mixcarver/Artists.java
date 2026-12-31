package mixcarver;

import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.stream.*;
import javax.swing.*;

/** Asks for an artist and which tracks get it. */
final class Artists extends JPanel {
    final JTextField name = Ui.field();
    final JRadioButton all, chosen, same;
    private final List<String> now;
    private final int[] selected;
    private final String common;

    /** now has the artist of every track. */
    Artists(List<String> now, int[] selected, String suggestion) {
        super(new BorderLayout(0, 12));
        this.now = now; this.selected = selected;
        Map<String, Long> n = now.stream().filter(a -> !a.isBlank()).collect(Collectors.groupingBy(a -> a, LinkedHashMap::new, Collectors.counting()));
        common = n.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("");
        long as = n.getOrDefault(common, 0L);
        all = new JRadioButton(now.size() == 1 ? "This track" : "All " + now.size() + " tracks");
        chosen = new JRadioButton(selected.length == 1 ? "Only the selected track" : "Only the " + selected.length + " selected tracks");
        same = new JRadioButton("Only the " + as + (as == 1 ? " track" : " tracks") + " by \"" + (common.length() > 40 ? common.substring(0, 40) + "…" : common) + "\"");
        boolean some = selected.length > 0 && selected.length < now.size();
        chosen.setVisible(some); same.setVisible(as > 1 && as < now.size());
        ButtonGroup g = new ButtonGroup();
        JPanel box = new JPanel(new GridLayout(0, 1, 0, 4));
        for (JRadioButton b : List.of(all, chosen, same)) { g.add(b); b.setFont(Ui.font(Font.PLAIN, 13)); if (b.isVisible()) box.add(b); }
        (some && selected.length > 1 ? chosen : all).setSelected(true);
        name.setText(suggestion); name.selectAll(); name.setPreferredSize(new Dimension(320, 32));
        name.addAncestorListener(new javax.swing.event.AncestorListener() {
            public void ancestorAdded(javax.swing.event.AncestorEvent e) { name.requestFocusInWindow(); }
            public void ancestorRemoved(javax.swing.event.AncestorEvent e) { }
            public void ancestorMoved(javax.swing.event.AncestorEvent e) { }
        });
        add(name, BorderLayout.NORTH); add(box, BorderLayout.CENTER);
    }

    /** The tracks that were chosen. */
    int[] rows() {
        return chosen.isSelected() ? selected : IntStream.range(0, now.size()).filter(i -> !same.isSelected() || now.get(i).equals(common)).toArray();
    }

    /** Null if it was cancelled or left empty. */
    static Artists ask(Component over, List<String> now, int[] selected, String suggestion) {
        Artists a = new Artists(now, selected, suggestion);
        return JOptionPane.showConfirmDialog(over, a, "Set artist", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION && !a.name.getText().isBlank() ? a : null;
    }
}
