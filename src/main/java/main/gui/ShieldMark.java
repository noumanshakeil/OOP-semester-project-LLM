package main.gui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.JComponent;
import javax.swing.Timer;

/** Drawn shield and lock. A slow pulse when motion is allowed. */
public class ShieldMark extends JComponent {

    private float pulse = 0f;
    private Timer timer;

    public ShieldMark() {
        setOpaque(false);
    }

    @Override public void addNotify() {
        super.addNotify();
        if (Motion.reduced() || timer != null) return;
        long start = System.currentTimeMillis();
        timer = new Timer(Motion.FRAME_MS, e -> {
            if (Motion.reduced()) return;
            pulse = (float) ((System.currentTimeMillis() - start) % 2400) / 2400f;
            repaint();
        });
        timer.start();
    }

    @Override public void removeNotify() {
        if (timer != null) timer.stop();
        timer = null;
        super.removeNotify();
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth();
        int h = getHeight();
        float glow = Motion.reduced() ? 0.35f : 0.25f + 0.2f * (float) Math.sin(pulse * Math.PI * 2);
        g2.setColor(new Color(62, 224, 197, (int) (40 + 50 * glow)));
        g2.fillOval(w / 2 - 36, 8, 72, 72);

        Path2D shield = new Path2D.Float();
        float cx = w / 2f;
        shield.moveTo(cx, 8);
        shield.curveTo(cx + 34, 14, cx + 38, 28, cx + 36, 46);
        shield.curveTo(cx + 34, 68, cx + 16, 82, cx, h - 8);
        shield.curveTo(cx - 16, 82, cx - 34, 68, cx - 36, 46);
        shield.curveTo(cx - 38, 28, cx - 34, 14, cx, 8);
        shield.closePath();
        g2.setColor(new Color(0x12203A));
        g2.fill(shield);
        g2.setStroke(new BasicStroke(2.2f));
        g2.setColor(UITheme.ACCENT);
        g2.draw(shield);

        g2.setColor(UITheme.TEXT);
        g2.fill(new RoundRectangle2D.Float(cx - 9, 40, 18, 16, 4, 4));
        g2.setStroke(new BasicStroke(2f));
        g2.drawArc((int) cx - 7, 30, 14, 14, 0, 180);
        g2.dispose();
    }

    @Override public java.awt.Dimension getPreferredSize() {
        return new java.awt.Dimension(96, 108);
    }
}
