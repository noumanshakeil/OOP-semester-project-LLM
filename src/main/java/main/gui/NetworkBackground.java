package main.gui;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Random;
import javax.swing.JPanel;
import javax.swing.Timer;

/** Slow linked-node field behind the login brand panel. One timer, 30fps. */
public class NetworkBackground extends JPanel {

    private final Node[] nodes = new Node[26];
    private Timer timer;

    public NetworkBackground() {
        setOpaque(true);
        setBackground(UITheme.SIDEBAR_BG);
        Random random = new Random(353);
        for (int i = 0; i < nodes.length; i++) {
            nodes[i] = new Node(random.nextFloat(), random.nextFloat(),
                (random.nextFloat() - 0.5f) * 0.0016f,
                (random.nextFloat() - 0.5f) * 0.0016f);
        }
    }

    @Override public void addNotify() {
        super.addNotify();
        if (Motion.reduced() || timer != null) return;
        timer = new Timer(Motion.FRAME_MS, e -> {
            if (Motion.reduced()) return;
            for (Node n : nodes) n.step();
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
        g2.setPaint(new java.awt.GradientPaint(0, 0, UITheme.SIDEBAR_BG, 0, getHeight(), UITheme.PRIMARY_DARK));
        g2.fillRect(0, 0, getWidth(), getHeight());
        int w = Math.max(1, getWidth());
        int h = Math.max(1, getHeight());
        g2.setStroke(new java.awt.BasicStroke(1f));
        for (int i = 0; i < nodes.length; i++) {
            int x1 = (int) (nodes[i].x * w);
            int y1 = (int) (nodes[i].y * h);
            for (int j = i + 1; j < nodes.length; j++) {
                int x2 = (int) (nodes[j].x * w);
                int y2 = (int) (nodes[j].y * h);
                int dx = x1 - x2;
                int dy = y1 - y2;
                int dist2 = dx * dx + dy * dy;
                if (dist2 < 150 * 150) {
                    int alpha = 70 - dist2 / 400;
                    if (alpha < 12) continue;
                    g2.setColor(new Color(62, 224, 197, alpha));
                    g2.drawLine(x1, y1, x2, y2);
                }
            }
        }
        for (Node n : nodes) {
            int x = (int) (n.x * w);
            int y = (int) (n.y * h);
            g2.setColor(new Color(122, 162, 255, 180));
            g2.fillOval(x - 2, y - 2, 5, 5);
        }
        g2.dispose();
    }

    private static final class Node {
        float x, y, vx, vy;
        Node(float x, float y, float vx, float vy) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy;
        }
        void step() {
            x += vx; y += vy;
            if (x < 0.05f || x > 0.95f) vx = -vx;
            if (y < 0.05f || y > 0.95f) vy = -vy;
        }
    }
}
