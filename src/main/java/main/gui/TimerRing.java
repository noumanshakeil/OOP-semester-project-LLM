package main.gui;

import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.JComponent;

/** Countdown ring. The exam token, not this widget, decides expiry. */
public class TimerRing extends JComponent {

    private int remaining = 1;
    private int total = 1;

    public void setRemaining(int seconds, int limit) {
        this.remaining = Math.max(0, seconds);
        this.total = Math.max(1, limit);
        repaint();
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int size = Math.min(getWidth(), getHeight()) - 4;
        int x = (getWidth() - size) / 2;
        int y = (getHeight() - size) / 2;
        g2.setStroke(new BasicStroke(3.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.setColor(UITheme.BORDER);
        g2.drawOval(x, y, size, size);
        double frac = Math.min(1, remaining / (double) total);
        int sweep = (int) Math.round(-360 * frac);
        g2.setColor(remaining <= 30 ? UITheme.DANGER : UITheme.ACCENT);
        g2.drawArc(x, y, size, size, 90, sweep);
        String text = String.format("%02d:%02d", Math.max(0, remaining) / 60, Math.max(0, remaining) % 60);
        g2.setFont(UITheme.MONO_FONT.deriveFont(11f));
        g2.setColor(UITheme.TEXT);
        var fm = g2.getFontMetrics();
        g2.drawString(text, (getWidth() - fm.stringWidth(text)) / 2,
            (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
        g2.dispose();
    }

    @Override public Dimension getPreferredSize() { return new Dimension(64, 64); }
}
