package main.gui;

import java.awt.Color;
import java.awt.Window;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/** In-window notice. It does not open another window, so it cannot steal quiz focus. */
public final class Toast {

    private Toast() {}

    public static void show(java.awt.Component parent, String message) {
        Window window = SwingUtilities.getWindowAncestor(parent);
        if (!(window instanceof javax.swing.RootPaneContainer root)) return;
        JRootPane pane = root.getRootPane();
        JPanel toast = new JPanel();
        toast.setBackground(new Color(0x1E2A4A));
        toast.setBorder(BorderFactory.createCompoundBorder(
            new UITheme.RoundBorder(UITheme.ACCENT, 1, 12),
            BorderFactory.createEmptyBorder(8, 14, 8, 14)));
        JLabel label = new JLabel(message);
        label.setFont(UITheme.BODY_FONT);
        label.setForeground(UITheme.TEXT);
        toast.add(label);
        toast.setSize(toast.getPreferredSize());
        int x = Math.max(12, pane.getWidth() - toast.getWidth() - 20);
        int y = pane.getHeight() - toast.getHeight() - 20;
        toast.setLocation(x, y);
        pane.getLayeredPane().add(toast, JLayeredPane.POPUP_LAYER);
        Timer hide = new Timer(Motion.reduced() ? 1200 : 2400, e -> {
            ((Timer) e.getSource()).stop();
            pane.getLayeredPane().remove(toast);
            pane.repaint();
        });
        hide.setRepeats(false);
        hide.start();
    }
}
