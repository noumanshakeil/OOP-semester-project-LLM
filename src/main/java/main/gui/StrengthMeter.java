package main.gui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.JComponent;
import main.utils.SecurityUtil;

/** Four-segment meter. The password itself is not stored. */
public class StrengthMeter extends JComponent {

    private int score;
    private String label = " ";

    public void setPassword(char[] password) {
        score = score(password);
        SecurityUtil.wipe(password);
        label = switch (score) {
            case 0, 1 -> "Too short";
            case 2 -> "Add a letter and a digit";
            case 3 -> "Acceptable";
            default -> "Strong";
        };
        if (score == 0) label = " ";
        repaint();
    }

    public static int score(char[] password) {
        if (password == null || password.length == 0) return 0;
        boolean letter = false, digit = false, extra = false;
        for (char c : password) {
            if (Character.isLetter(c)) letter = true;
            else if (Character.isDigit(c)) digit = true;
            else if (!Character.isISOControl(c)) extra = true;
        }
        int s = 0;
        if (password.length >= 8) s++;
        if (letter && digit) s++;
        if (password.length >= 12) s++;
        if (extra || (letter && digit && password.length >= 10)) s++;
        return Math.min(4, s);
    }

    public String label() { return label; }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int gap = 4;
        int w = (getWidth() - gap * 3) / 4;
        int h = 6;
        Color on = score <= 1 ? UITheme.DANGER : score == 2 ? UITheme.WARNING : UITheme.SUCCESS;
        for (int i = 0; i < 4; i++) {
            g2.setColor(i < score ? on : UITheme.BORDER);
            g2.fillRoundRect(i * (w + gap), 0, w, h, h, h);
        }
        g2.dispose();
    }

    @Override public Dimension getPreferredSize() { return new Dimension(200, 8); }
    @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, 8); }
}
