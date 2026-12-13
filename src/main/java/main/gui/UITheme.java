package main.gui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.FlatDarkLaf;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.io.InputStream;
import javax.swing.*;
import javax.swing.border.AbstractBorder;

/**
 * Central design system for QuizSecureX.
 * All colors, fonts, and component factories live here so every
 * screen stays visually consistent.
 */
public class UITheme {

    // ───────────────────────────────────────────────────────────────────
    //  PALETTE
    // ───────────────────────────────────────────────────────────────────
    public static final Color BG             = new Color(0x0E1324);
    public static final Color SIDEBAR_BG     = new Color(0x090D18);
    public static final Color SIDEBAR_HOVER  = new Color(0x1A2340);
    public static final Color PRIMARY        = new Color(0x7AA2FF);
    public static final Color PRIMARY_DARK   = new Color(0x16306E);
    public static final Color ACCENT         = new Color(0x3EE0C5);
    public static final Color SURFACE        = new Color(0x171E33);
    public static final Color FIELD          = new Color(0x12182A);
    public static final Color TEXT           = new Color(0xE7ECF8);
    public static final Color TEXT_MUTED     = new Color(0xB7C0D8);
    public static final Color SUCCESS        = new Color(0x3DDC97);
    public static final Color DANGER         = new Color(0xFF5D6C);
    public static final Color WARNING        = new Color(0xFFC14D);
    public static final Color BORDER         = new Color(0x2C3654);
    public static final Color QUIZ_CARD_BG   = new Color(0x141A2E);

    // ───────────────────────────────────────────────────────────────────
    //  TYPOGRAPHY
    // ───────────────────────────────────────────────────────────────────
    public static final Font DISPLAY_FONT;
    public static final Font TITLE_FONT;
    public static final Font HEADING_FONT;
    public static final Font SUBHEAD_FONT;
    public static final Font BODY_FONT;
    public static final Font SMALL_FONT;
    public static final Font BUTTON_FONT;
    public static final Font SIDEBAR_FONT;
    public static final Font MONO_FONT;

    static {
        Font text = loadFace("/fonts/Inter-Regular.ttf");
        Font strong = loadFace("/fonts/Inter-SemiBold.ttf");
        Font mono = loadFace("/fonts/JetBrainsMono-Regular.ttf");
        DISPLAY_FONT = strong.deriveFont(34f);
        TITLE_FONT   = strong.deriveFont(24f);
        HEADING_FONT = strong.deriveFont(18f);
        SUBHEAD_FONT = strong.deriveFont(15f);
        BODY_FONT    = text.deriveFont(14f);
        SMALL_FONT   = text.deriveFont(12f);
        BUTTON_FONT  = strong.deriveFont(14f);
        SIDEBAR_FONT = strong.deriveFont(13f);
        MONO_FONT    = mono.deriveFont(12f);
    }

    private static Font loadFace(String resource) {
        try (InputStream in = UITheme.class.getResourceAsStream(resource)) {
            if (in == null) return new Font(Font.SANS_SERIF, Font.PLAIN, 14);
            Font font = Font.createFont(Font.TRUETYPE_FONT, in);
            GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(font);
            return font;
        } catch (Exception e) {
            return new Font(Font.SANS_SERIF, Font.PLAIN, 14);
        }
    }

    // ───────────────────────────────────────────────────────────────────
    //  BUTTONS
    // ───────────────────────────────────────────────────────────────────
    public static JButton primaryBtn(String text)   { return roundBtn(text, PRIMARY,   Color.WHITE); }
    public static JButton secondaryBtn(String text) { return roundBtn(text, new Color(0x243049), TEXT); }
    public static JButton dangerBtn(String text)    { return roundBtn(text, DANGER,    Color.WHITE); }
    public static JButton successBtn(String text)   { return roundBtn(text, SUCCESS,   Color.WHITE); }
    public static JButton accentBtn(String text)    { return roundBtn(text, ACCENT,    Color.WHITE); }

    public static JButton roundBtn(String text, Color bg, Color fg) {
        JButton btn = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                                    RenderingHints.VALUE_ANTIALIAS_ON);
                Color paint = !isEnabled()          ? new Color(bg.getRed(), bg.getGreen(), bg.getBlue(), 70)
                            : getModel().isPressed()  ? bg.darker()
                            : getModel().isRollover() ? bg.brighter()
                                                      : bg;
                g2.setColor(paint);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.setColor(isEnabled() ? fg : UITheme.TEXT_MUTED);
                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                int x = (getWidth()  - fm.stringWidth(getText())) / 2;
                int y = (getHeight() + fm.getAscent() - fm.getDescent()) / 2;
                g2.drawString(getText(), x, y);
                g2.dispose();
            }
            @Override protected void paintBorder(Graphics g) {}
        };
        btn.setFont(BUTTON_FONT);
        btn.setOpaque(false);
        btn.setContentAreaFilled(false);
        btn.setBorderPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setPreferredSize(new Dimension(180, 42));
        return btn;
    }

    // ───────────────────────────────────────────────────────────────────
    //  INPUT FIELDS
    // ───────────────────────────────────────────────────────────────────
    public static JTextField textField() {
        JTextField f = new JTextField(20);
        styleInput(f);
        return f;
    }

    public static JPasswordField passwordField() {
        JPasswordField f = new JPasswordField(20);
        styleInput(f);
        char echo = BODY_FONT.canDisplay('\u2022') ? '\u2022' : '*';
        f.setEchoChar(echo);
        f.putClientProperty(FlatClientProperties.STYLE, "showRevealButton: true");
        return f;
    }

    /** Shows the password through FlatLaf's eye toggle, once the field has a UI. */
    public static void revealPassword(JPasswordField field) {
        boolean toggled = false;
        for (Component c : field.getComponents()) {
            if (c instanceof javax.swing.JToggleButton toggle) {
                toggle.setSelected(true);
                toggled = true;
            }
        }
        if (!toggled) {
            field.putClientProperty("FlatLaf.internal.FlatPasswordFieldUI.revealSelected", Boolean.TRUE);
            field.setEchoChar((char) 0);
        }
    }

    public static JTextArea textArea(int rows, int cols) {
        JTextArea a = new JTextArea(rows, cols);
        a.setFont(BODY_FONT);
        a.setForeground(TEXT);
        a.setBackground(SURFACE);
        a.setCaretColor(PRIMARY);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        a.setBorder(BorderFactory.createCompoundBorder(
            new RoundBorder(BORDER, 1, 10),
            BorderFactory.createEmptyBorder(10, 14, 10, 14)
        ));
        return a;
    }

    private static void styleInput(JTextField f) {
        f.setFont(BODY_FONT);
        f.setBackground(FIELD);
        f.setForeground(TEXT);
        f.setCaretColor(PRIMARY);
        int right = f instanceof JPasswordField ? 36 : 14;
        f.setBorder(BorderFactory.createCompoundBorder(
            new RoundBorder(BORDER, 1, 10),
            BorderFactory.createEmptyBorder(9, 14, 9, right)
        ));
        f.setPreferredSize(new Dimension(260, 44));
    }

    // ───────────────────────────────────────────────────────────────────
    //  PANELS
    // ───────────────────────────────────────────────────────────────────
    /** Left-to-right gradient panel (transparent layout). */
    public static JPanel gradientPanel(Color c1, Color c2) {
        JPanel p = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g;
                g2.setRenderingHint(RenderingHints.KEY_RENDERING,
                                    RenderingHints.VALUE_RENDER_QUALITY);
                g2.setPaint(new GradientPaint(0, 0, c1, 0, getHeight(), c2));
                g2.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        p.setOpaque(true);
        return p;
    }

    /** White rounded card with soft drop shadow. */
    public static JPanel card() {
        JPanel p = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                                    RenderingHints.VALUE_ANTIALIAS_ON);
                // layered shadow
                for (int i = 6; i >= 1; i--) {
                    g2.setColor(new Color(0, 0, 30, 5));
                    g2.fillRoundRect(i, i, getWidth() - i, getHeight() - i, 20, 20);
                }
                g2.setColor(SURFACE);
                g2.fillRoundRect(0, 0, getWidth() - 6, getHeight() - 6, 20, 20);
                g2.setColor(BORDER);
                g2.drawRoundRect(0, 0, getWidth() - 7, getHeight() - 7, 20, 20);
                g2.dispose();
            }
        };
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(24, 30, 24, 30));
        return p;
    }

    /** Flat coloured badge/chip. */
    public static JLabel badge(String text, Color bg, Color fg) {
        JLabel l = new JLabel(text, JLabel.CENTER) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                                    RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(bg);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 20, 20);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        l.setFont(SMALL_FONT.deriveFont(Font.BOLD, 11f));
        l.setForeground(fg);
        l.setOpaque(false);
        l.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 10));
        return l;
    }

    // ───────────────────────────────────────────────────────────────────
    //  LABELS
    // ───────────────────────────────────────────────────────────────────
    public static JLabel displayLabel(String t) {
        JLabel l = new JLabel(t, JLabel.CENTER); l.setFont(DISPLAY_FONT); l.setForeground(TEXT); return l;
    }
    public static JLabel titleLabel(String t) {
        JLabel l = new JLabel(t, JLabel.CENTER); l.setFont(TITLE_FONT); l.setForeground(TEXT); return l;
    }
    public static JLabel headingLabel(String t) {
        JLabel l = new JLabel(t); l.setFont(HEADING_FONT); l.setForeground(TEXT); return l;
    }
    public static JLabel subheadLabel(String t) {
        JLabel l = new JLabel(t); l.setFont(SUBHEAD_FONT); l.setForeground(TEXT); return l;
    }
    public static JLabel bodyLabel(String t) {
        JLabel l = new JLabel(t); l.setFont(BODY_FONT); l.setForeground(TEXT); return l;
    }
    public static JLabel mutedLabel(String t) {
        JLabel l = new JLabel(t); l.setFont(SMALL_FONT); l.setForeground(TEXT_MUTED); return l;
    }
    public static JLabel colorLabel(String t, Color c) {
        JLabel l = new JLabel(t); l.setFont(BODY_FONT); l.setForeground(c); return l;
    }

    // ───────────────────────────────────────────────────────────────────
    //  PROGRESS BAR
    // ───────────────────────────────────────────────────────────────────
    public static JProgressBar progressBar(int max) {
        JProgressBar pb = new JProgressBar(0, max) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                                    RenderingHints.VALUE_ANTIALIAS_ON);
                // track
                g2.setColor(BORDER);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
                // fill
                if (getValue() > 0) {
                    int w = (int) ((getWidth() * (double) getValue()) / getMaximum());
                    g2.setColor(PRIMARY);
                    g2.fillRoundRect(0, 0, w, getHeight(), getHeight(), getHeight());
                }
                g2.dispose();
            }
        };
        pb.setBorderPainted(false);
        pb.setOpaque(false);
        pb.setPreferredSize(new Dimension(Integer.MAX_VALUE, 8));
        return pb;
    }

    // ───────────────────────────────────────────────────────────────────
    //  SEPARATOR
    // ───────────────────────────────────────────────────────────────────
    public static JSeparator separator() {
        JSeparator s = new JSeparator();
        s.setForeground(BORDER);
        s.setBackground(BG);
        return s;
    }

    // ───────────────────────────────────────────────────────────────────
    //  SCROLL PANE
    // ───────────────────────────────────────────────────────────────────
    public static JScrollPane scrollPane(Component view) {
        JScrollPane sp = new JScrollPane(view);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setBackground(BG);
        sp.getViewport().setBackground(BG);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        return sp;
    }

    // ───────────────────────────────────────────────────────────────────
    //  GLOBAL INIT
    // ───────────────────────────────────────────────────────────────────
    public static void apply() {
        try {
            FlatDarkLaf.setup();
        } catch (Exception ignored) {}
        UIManager.put("PasswordFieldUI", PasswordFieldUI.class.getName());
        UIManager.put("PasswordField.showRevealButton", true);
        UIManager.put("PasswordField.showCapsLock", true);
        UIManager.put("defaultFont", BODY_FONT);
        UIManager.put("Component.arc", 14);
        UIManager.put("Button.arc", 12);
        UIManager.put("TextComponent.arc", 10);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.arrowType", "chevron");
        UIManager.put("@accentColor", PRIMARY);
        UIManager.put("Component.accentColor", PRIMARY);
        UIManager.put("Panel.background", BG);
        UIManager.put("OptionPane.background", SURFACE);
        UIManager.put("OptionPane.messageForeground", TEXT);
        UIManager.put("OptionPane.messageFont", BODY_FONT);
        UIManager.put("OptionPane.buttonFont", BUTTON_FONT);
        UIManager.put("ScrollPane.background", BG);
        UIManager.put("Viewport.background", BG);
        UIManager.put("Table.background", SURFACE);
        UIManager.put("Table.foreground", TEXT);
        UIManager.put("Table.selectionBackground", new Color(0x24345C));
        UIManager.put("Table.selectionForeground", TEXT);
        UIManager.put("Table.gridColor", BORDER);
        UIManager.put("ScrollBar.width", 10);
        UIManager.put("ComboBox.font", BODY_FONT);
        UIManager.put("RadioButton.font", BODY_FONT);
        UIManager.put("CheckBox.font", BODY_FONT);
        UIManager.put("Label.font", BODY_FONT);
        UIManager.put("Button.font", BUTTON_FONT);
    }

    // ───────────────────────────────────────────────────────────────────
    //  INNER: RoundBorder
    // ───────────────────────────────────────────────────────────────────
    public static class RoundBorder extends AbstractBorder {
        private final Color color;
        private final int thickness;
        private final int radius;

        public RoundBorder(Color c, int t, int r) {
            this.color = c; this.thickness = t; this.radius = r;
        }

        @Override
        public void paintBorder(Component c, Graphics g,
                                int x, int y, int w, int h) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                                RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(color);
            g2.setStroke(new BasicStroke(thickness));
            g2.draw(new RoundRectangle2D.Double(
                x + 0.5, y + 0.5, w - 1, h - 1, radius, radius));
            g2.dispose();
        }

        @Override
        public Insets getBorderInsets(Component c) {
            return new Insets(thickness, thickness, thickness, thickness);
        }

        @Override public boolean isBorderOpaque() { return false; }
    }
}
