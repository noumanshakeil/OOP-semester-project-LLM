package main.gui;

import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;
import main.security.audit.AuditLog;

/** Linked blocks. From the first bad sequence onward they are drawn in red. */
public class ChainStrip extends JComponent {

    private List<AuditLog.Preview> rows = List.of();
    private Integer firstBad;
    private boolean intact;
    private float reveal = 1f;

    public void show(List<AuditLog.Preview> rows, Integer firstBad, boolean intact) {
        this.rows = rows == null ? List.of() : new ArrayList<>(tail(rows));
        this.firstBad = firstBad;
        this.intact = intact;
        if (Motion.reduced()) {
            reveal = 1f;
            repaint();
        } else {
            reveal = 0f;
            Motion.play(700, t -> {
                reveal = (float) t;
                repaint();
            }, null);
        }
        revalidate();
    }

    private static List<AuditLog.Preview> tail(List<AuditLog.Preview> rows) {
        int max = 12;
        if (rows.size() <= max) return rows;
        return rows.subList(rows.size() - max, rows.size());
    }

    @Override protected void paintComponent(Graphics g) {
        if (rows.isEmpty()) return;
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int n = rows.size();
        int block = 118;
        int gap = 16;
        int y = 8;
        int shown = Math.max(1, Math.round(n * reveal));
        for (int i = 0; i < shown; i++) {
            AuditLog.Preview row = rows.get(i);
            boolean bad = !intact && firstBad != null && row.seq >= firstBad;
            int x = 8 + i * (block + gap);
            g2.setColor(bad ? UITheme.DANGER : UITheme.SUCCESS);
            g2.fillRoundRect(x, y, block, 54, 10, 10);
            g2.setColor(UITheme.SIDEBAR_BG);
            g2.setFont(UITheme.SMALL_FONT.deriveFont(java.awt.Font.BOLD, 11f));
            String title = "#" + row.seq;
            g2.drawString(title, x + 8, y + 18);
            g2.setFont(UITheme.MONO_FONT.deriveFont(9f));
            String fp = row.fingerprint;
            if (fp.length() > 10) fp = fp.substring(0, 10);
            g2.drawString(fp, x + 8, y + 34);
            g2.setFont(UITheme.SMALL_FONT.deriveFont(9f));
            String event = row.event == null ? "" : row.event;
            if (event.length() > 16) event = event.substring(0, 16);
            g2.drawString(event, x + 8, y + 48);
            if (i + 1 < shown) {
                g2.setStroke(new BasicStroke(2f));
                g2.setColor(bad ? UITheme.DANGER : UITheme.ACCENT);
                g2.drawLine(x + block, y + 27, x + block + gap, y + 27);
            }
        }
        g2.dispose();
    }

    @Override public Dimension getPreferredSize() {
        int n = Math.max(1, rows.size());
        return new Dimension(16 + n * 134, 72);
    }

    @Override public Dimension getMinimumSize() { return new Dimension(120, 72); }
}
