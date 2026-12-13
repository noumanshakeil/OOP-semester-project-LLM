package main.app;

import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import main.gui.ChainStrip;
import main.gui.LoginFrame;
import main.gui.UITheme;
import main.security.audit.AuditLog;

/**
 * Writes a few window captures for the README.
 * Run under a display: {@code xvfb-run -a java -cp target/quizsecurex.jar main.app.UiShots docs/screenshots}
 */
public class UiShots {

    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args.length > 0 ? args[0] : "docs/screenshots");
        Files.createDirectories(dir);
        SwingUtilities.invokeAndWait(UITheme::apply);
        Robot robot = new Robot();

        LoginFrame login = new LoginFrame();
        login.setLocation(24, 24);
        Thread.sleep(800);
        robot.delay(200);
        save(robot, login.getBounds(), dir.resolve("login.png"));
        login.dispose();

        saveChain(robot, dir.resolve("chain-intact.png"), null, true);
        saveChain(robot, dir.resolve("chain-broken.png"), 2, false);
    }

    private static void saveChain(Robot robot, Path file, Integer firstBad, boolean intact) throws Exception {
        JFrame frame = new JFrame("Integrity");
        frame.getContentPane().setBackground(UITheme.BG);
        ChainStrip strip = new ChainStrip();
        strip.show(List.of(
            new AuditLog.Preview(1, "LOGIN_SUCCESS", "a1b2c3d4e5"),
            new AuditLog.Preview(2, "QUIZ_SUBMIT", "b9c0d1e2f3"),
            new AuditLog.Preview(3, "GRADING", "c4d5e6f708")
        ), firstBad, intact);
        frame.add(strip);
        frame.setSize(760, 150);
        frame.setLocation(24, 24);
        SwingUtilities.invokeAndWait(() -> frame.setVisible(true));
        Thread.sleep(900);
        save(robot, frame.getBounds(), file);
        frame.dispose();
    }

    private static void save(Robot robot, Rectangle bounds, Path file) throws Exception {
        BufferedImage image = robot.createScreenCapture(bounds);
        ImageIO.write(image, "png", file.toFile());
        System.out.println("Wrote " + file);
    }
}
