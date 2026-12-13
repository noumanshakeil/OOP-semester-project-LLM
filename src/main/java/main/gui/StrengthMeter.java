package main.gui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.JComponent;
import main.utils.SecurityUtil;
import main.utils.Validator;

/** Four-segment meter plus the one-line hint from {@link Validator#assessPassword}. */
public class StrengthMeter extends JComponent {

    private int score;
    private String hint = "Use 8–128 characters, with a letter and a digit.";

    public void setPassword(char[] password, String username) {
        String text = password == null ? "" : new String(password);
        SecurityUtil.wipe(password);
        Validator.PasswordAssessment assessment = Validator.assessPassword(text, username);
        score = assessment.score();
        hint = assessment.hint();
        repaint();
        revalidate();
    }

    public String hint() { return hint; }

    public int score() { return score; }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int gap = 4;
        int w = Math.max(8, (getWidth() - gap * 3) / 4);
        int h = 6;
        Color on = score <= 1 ? UITheme.DANGER : score == 2 ? UITheme.WARNING : UITheme.SUCCESS;
        for (int i = 0; i < 4; i++) {
            g2.setColor(i < score ? on : UITheme.BORDER);
            g2.fillRoundRect(i * (w + gap), 2, w, h, h, h);
        }
        g2.setFont(UITheme.SMALL_FONT);
        g2.setColor(score <= 1 ? UITheme.TEXT_MUTED : score == 2 ? UITheme.WARNING : UITheme.TEXT);
        g2.drawString(hint == null ? "" : hint, 0, 26);
        g2.dispose();
    }

    @Override public Dimension getPreferredSize() { return new Dimension(280, 34); }
    @Override public Dimension getMinimumSize() { return new Dimension(160, 34); }
    @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, 34); }
}
