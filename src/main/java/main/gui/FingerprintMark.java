package main.gui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.JComponent;

/** A grid derived from a short hex fingerprint. It is a picture of the id, not a secret. */
public class FingerprintMark extends JComponent {

    private String hex = "";

    public void setHex(String hex) {
        this.hex = hex == null ? "" : hex;
        repaint();
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int cells = 9;
        int pad = 2;
        int cell = Math.min(getWidth(), getHeight()) / cells;
        int ox = (getWidth() - cell * cells) / 2;
        int oy = (getHeight() - cell * cells) / 2;
        String src = (hex + "0000000000000000").replaceAll("[^0-9a-fA-F]", "0");
        for (int r = 0; r < cells; r++) {
            for (int c = 0; c < cells; c++) {
                int nibble = Character.digit(src.charAt((r * cells + c) % src.length()), 16);
                boolean on = nibble % 2 == 0 || (r == c);
                g2.setColor(on ? UITheme.ACCENT : new Color(0x243049));
                g2.fillRoundRect(ox + c * cell + 1, oy + r * cell + 1, cell - pad, cell - pad, 2, 2);
            }
        }
        g2.dispose();
    }

    @Override public Dimension getPreferredSize() { return new Dimension(108, 108); }
}
