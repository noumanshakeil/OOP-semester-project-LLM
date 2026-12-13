package main.gui;

import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JPasswordField;
import javax.swing.SwingUtilities;

/**
 * Checks that the caret sits just after the last painted echo dot, including
 * under {@code -Dsun.java2d.uiScale}. Exit status is 0 on success.
 */
public final class EchoCaretCheck {

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("usage: EchoCaretCheck <scale> [screenshotDir]");
            System.exit(2);
        }
        String scale = args[0];
        Path shots = args.length > 1 ? Path.of(args[1]) : null;
        SwingUtilities.invokeAndWait(() -> {
            try {
                UITheme.apply();
                checkLength(scale, 10);
                checkLength(scale, 40);
                if (shots != null) writeShots(shots);
            } catch (RuntimeException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
        System.out.println("OK scale=" + scale);
    }

    private static void checkLength(String scale, int length) throws Exception {
        JPasswordField field = wideField(length);
        JFrame frame = new JFrame("echo-" + length);
        frame.add(field);
        frame.pack();
        frame.setLocation(24, 24);
        frame.setVisible(true);
        try {
            // The failing Windows run painted through the on-screen graphics first.
            field.paint(field.getGraphics());
            Gap masked = gap(field);
            if (masked.inkRight < 0) {
                fail(scale, length, "no echo ink was painted");
            }
            if (masked.gap < -1.5 || masked.gap > masked.advance + 2.0) {
                fail(scale, length, "caret is not just after the last dot: " + masked);
            }
            // A one-pixel-per-character scale error grows with the length.
            if (length == 40) {
                Gap shortRun = gapOf(10);
                if (Math.abs(masked.gap - shortRun.gap) > 3.0) {
                    fail(scale, length, "gap grows with length: 10=" + shortRun + " 40=" + masked);
                }
            }
            System.out.println("scale=" + scale + " n=" + length + " " + masked);
        } finally {
            frame.dispose();
        }
    }

    /** Fresh field, so a previous paint cannot leak a cached advance. */
    private static Gap gapOf(int length) throws Exception {
        JPasswordField field = wideField(length);
        JFrame frame = new JFrame("echo-gap-" + length);
        frame.add(field);
        frame.pack();
        frame.setVisible(true);
        try {
            field.paint(field.getGraphics());
            return gap(field);
        } finally {
            frame.dispose();
        }
    }

    private static JPasswordField wideField(int length) {
        JPasswordField field = UITheme.passwordField();
        field.setColumns(length + 8);
        field.setText("a".repeat(length));
        return field;
    }

    private static Gap gap(JPasswordField field) throws Exception {
        int length = field.getDocument().getLength();
        Rectangle2D start = field.modelToView2D(0);
        Rectangle2D end = field.modelToView2D(length);
        float advance = PasswordFieldUI.echoAdvance(field);
        BufferedImage image = new BufferedImage(
            Math.max(1, field.getWidth()), Math.max(1, field.getHeight()), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        field.paint(g);
        g.dispose();
        int inkRight = rightmostTextPixel(image, start, field.getWidth() - 42);
        double caret = end.getX();
        return new Gap(caret - start.getX(), caret, inkRight, advance, caret - inkRight);
    }

    private static int rightmostTextPixel(BufferedImage image, Rectangle2D line, int xLimit) {
        int y0 = Math.max(0, (int) Math.floor(line.getY()));
        int y1 = Math.min(image.getHeight() - 1, (int) Math.ceil(line.getY() + line.getHeight()));
        int xMax = Math.min(image.getWidth() - 1, Math.max(0, xLimit));
        int ink = -1;
        for (int y = y0; y <= y1; y++) {
            for (int x = 0; x <= xMax; x++) {
                if (isText(image.getRGB(x, y))) ink = Math.max(ink, x);
            }
        }
        return ink;
    }

    /** Light body text, not the field fill or the border. */
    private static boolean isText(int rgb) {
        int r = (rgb >> 16) & 255;
        int g = (rgb >> 8) & 255;
        int b = rgb & 255;
        return r > 160 && g > 160 && b > 170 && (r + g + b) > 480;
    }

    private static void writeShots(Path dir) throws Exception {
        java.nio.file.Files.createDirectories(dir);
        JPasswordField field = UITheme.passwordField();
        field.setText("Abcdefghij");
        JFrame frame = new JFrame("password");
        frame.add(field);
        frame.pack();
        frame.setLocation(40, 40);
        frame.setVisible(true);
        try {
            save(field, dir.resolve("password-masked-10.png"));
            UITheme.revealPassword(field);
            field.paint(field.getGraphics());
            save(field, dir.resolve("password-revealed-10.png"));
        } finally {
            frame.dispose();
        }
    }

    private static void save(JPasswordField field, Path file) throws Exception {
        BufferedImage image = new BufferedImage(
            Math.max(1, field.getWidth()), Math.max(1, field.getHeight()), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        field.paint(g);
        g.dispose();
        ImageIO.write(image, "png", file.toFile());
        System.out.println("Wrote " + file);
    }

    private static void fail(String scale, int length, String message) {
        throw new AssertionError("scale " + scale + " length " + length + ": " + message);
    }

    private record Gap(double span, double caret, int inkRight, float advance, double gap) {
        @Override public String toString() {
            return "span=" + span + " caret=" + caret + " ink=" + inkRight
                + " advance=" + advance + " gap=" + gap;
        }
    }
}
