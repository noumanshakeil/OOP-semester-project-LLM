package main.app;

import java.awt.Component;
import java.awt.Container;
import java.awt.Frame;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import main.db.DatabaseManager;
import main.gui.LoginFrame;
import main.gui.UITheme;
import main.security.crypto.AppKeyStore;

/**
 * Walks the Swing UI under a display and writes one PNG per screen.
 * {@code java -cp target/quizsecurex.jar main.app.UiTour out-dir data-dir}
 */
public class UiTour {

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args.length > 0 ? args[0] : "docs/screenshots/tour");
        Path home = Path.of(args.length > 1 ? args[1] : Files.createTempDirectory("qsx-tour").toString());
        Files.createDirectories(out);
        Files.createDirectories(home);
        System.setProperty("quizsecurex.home", home.toString());
        DatabaseManager.initialize();
        DemoSeeder.seedIfEmpty();
        SwingUtilities.invokeAndWait(UITheme::apply);
        String invite = AppKeyStore.currentInvite();
        Robot robot = new Robot();

        LoginFrame login = new LoginFrame();
        place(login);
        pause(700);
        shot(robot, login, out.resolve("01-sign-in.png"));

        click(login, "Create Account");
        pause(300);
        shot(robot, login, out.resolve("02-create-account.png"));

        fill(login, "Username", "viva.teacher");
        SwingUtilities.invokeAndWait(() -> {
            JPasswordField[] passwords = passwords(login);
            passwords[0].setText("Teacher#2026");
            if (passwords.length > 1) passwords[1].setText("Teacher#2026");
        });
        JComboBox<?> role = combo(login);
        SwingUtilities.invokeAndWait(() -> role.setSelectedItem("TEACHER"));
        pause(200);
        fill(login, "Teacher invite code", invite);
        shot(robot, login, out.resolve("03-teacher-signup.png"));
        click(login, "Create Account");
        pause(400);
        shot(robot, login, out.resolve("04-signup-done.png"));

        click(login, "Create Account");
        pause(200);
        SwingUtilities.invokeAndWait(() -> {
            JTextField user = text(login, "Username");
            if (user != null) user.setText("lock.me");
            JPasswordField[] passwords = passwords(login);
            passwords[0].setText("Student#2026");
            if (passwords.length > 1) passwords[1].setText("Student#2026");
            JComboBox<?> roles = combo(login);
            if (roles != null) roles.setSelectedItem("STUDENT");
        });
        click(login, "Create Account");
        pause(600);
        for (int i = 0; i < 5; i++) {
            SwingUtilities.invokeAndWait(() -> {
                JTextField user = text(login, "Username");
                user.setText("lock.me");
                passwords(login)[0].setText("Wrong#1234");
            });
            click(login, "Sign In");
            pause(350);
        }
        shot(robot, login, out.resolve("05-lockout.png"));
        SwingUtilities.invokeAndWait(login::dispose);

        LoginFrame teacherLogin = new LoginFrame();
        place(teacherLogin);
        pause(400);
        signIn(teacherLogin, "demo.teacher", "Teacher#2026", robot, out.resolve("06-risk-warning.png"));
        JFrame teacher = frame("Teacher");
        shot(robot, teacher, out.resolve("06-teacher-quizzes.png"));
        clickContains(teacher, "My Classes");
        pause(400);
        shot(robot, teacher, out.resolve("07-teacher-classes.png"));
        clickContains(teacher, "Student Results");
        pause(400);
        shot(robot, teacher, out.resolve("08-teacher-results.png"));
        clickContains(teacher, "Mark Answers");
        pause(400);
        shot(robot, teacher, out.resolve("09-mark-answers.png"));
        clickContains(teacher, "Create New Quiz");
        pause(400);
        shot(robot, teacher, out.resolve("10-create-quiz.png"));
        clickContains(teacher, "Integrity Center");
        pause(500);
        shot(robot, teacher, out.resolve("11-integrity-intact.png"));

        openDialog(teacher, "Invite code");
        pause(500);
        shotWindow(robot, out.resolve("12-invite.png"));
        closeDialogs(robot);
        pause(300);

        openDialog(teacher, "Password");
        pause(500);
        shotWindow(robot, out.resolve("13-change-password.png"));
        closeDialogs(robot);
        pause(300);

        openDialog(teacher, "Two-factor");
        pause(500);
        shotWindow(robot, out.resolve("14-totp.png"));
        closeDialogs(robot);
        pause(200);

        SwingUtilities.invokeAndWait(() -> teacher.setSize(980, 640));
        pause(300);
        shot(robot, teacher, out.resolve("15-teacher-small.png"));
        SwingUtilities.invokeAndWait(() -> {
            teacher.setSize(1280, 800);
            teacher.setLocation(20, 20);
        });

        clickContains(teacher, "Logout");
        pause(500);
        LoginFrame again = (LoginFrame) frame("QuizSecureX");
        signIn(again, "demo.student", "Student#2026", robot, out.resolve("16-student-risk.png"));
        JFrame student = frame("Student");
        shot(robot, student, out.resolve("16-student-dashboard.png"));
        clickContains(student, "Start Quiz");
        pause(700);
        JFrame attempt = frame("—");
        shot(robot, attempt, out.resolve("17-quiz-attempt.png"));
        attempt.dispose();
        pause(200);
        shot(robot, student, out.resolve("18-student-after-focus.png"));

        System.out.println("Tour wrote " + out);
        System.exit(0);
    }

    private static void openDialog(JFrame frame, String label) {
        AbstractButton button = find(frame, label);
        SwingUtilities.invokeLater(button::doClick);
    }

    private static void closeDialogs(Robot robot) throws Exception {
        robot.keyPress(java.awt.event.KeyEvent.VK_ESCAPE);
        robot.keyRelease(java.awt.event.KeyEvent.VK_ESCAPE);
        pause(200);
        for (Window w : Window.getWindows()) {
            if (w.isShowing() && !(w instanceof Frame)) {
                SwingUtilities.invokeAndWait(w::dispose);
            }
        }
    }

    private static void place(JFrame frame) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            frame.setSize(frame.getWidth(), frame.getHeight());
            frame.setLocation(16, 16);
            frame.validate();
        });
    }

    private static JFrame frame(String titlePart) {
        JFrame found = null;
        for (Frame f : Frame.getFrames()) {
            if (f instanceof JFrame jf && jf.isShowing() && jf.getTitle() != null
                    && jf.getTitle().contains(titlePart)) {
                found = jf;
            }
        }
        if (found == null) throw new IllegalStateException("No frame containing " + titlePart);
        return found;
    }

    private static JFrame newestFrame() {
        JFrame found = null;
        for (Frame f : Frame.getFrames()) {
            if (f instanceof JFrame jf && jf.isShowing()) found = jf;
        }
        return found;
    }

    private static void signIn(LoginFrame login, String user, String password, Robot robot, Path riskShot)
            throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            text(login, "Username").setText(user);
            passwords(login)[0].setText(password);
        });
        click(login, "Sign In");
        pause(1500);
        if (dialogShowing()) {
            shotWindow(robot, riskShot);
            robot.keyPress(java.awt.event.KeyEvent.VK_ENTER);
            robot.keyRelease(java.awt.event.KeyEvent.VK_ENTER);
            pause(2500);
        }
    }

    private static boolean dialogShowing() {
        for (Window w : Window.getWindows()) {
            if (w.isShowing() && !(w instanceof Frame)) return true;
        }
        return false;
    }

    private static void click(Component root, String text) throws Exception {
        AbstractButton button = findExact(root, text);
        SwingUtilities.invokeLater(button::doClick);
    }

    private static void clickContains(Component root, String text) throws Exception {
        AbstractButton button = find(root, text);
        SwingUtilities.invokeLater(button::doClick);
    }

    private static void fill(Component root, String label, String value) throws Exception {
        JTextField field = textAfter(root, label);
        SwingUtilities.invokeAndWait(() -> field.setText(value));
    }

    private static JTextField text(Component root, String label) {
        return textAfter(root, label);
    }

    private static JTextField textAfter(Component root, String label) {
        boolean[] seen = {false};
        JTextField[] found = new JTextField[1];
        walk(root, c -> {
            if (found[0] != null) return;
            if (c instanceof javax.swing.JLabel l && l.getText() != null && l.getText().contains(label) && l.isShowing()) {
                seen[0] = true;
            } else if (seen[0] && c instanceof JTextField f && !(f instanceof JPasswordField) && f.isShowing()) {
                found[0] = f;
            }
        });
        if (found[0] == null) throw new IllegalStateException("No field after " + label);
        return found[0];
    }

    private static JPasswordField[] passwords(Component root) {
        java.util.List<JPasswordField> list = new java.util.ArrayList<>();
        walk(root, c -> {
            if (c instanceof JPasswordField f && f.isShowing()) list.add(f);
        });
        return list.toArray(JPasswordField[]::new);
    }

    private static JComboBox<?> combo(Component root) {
        JComboBox<?>[] found = new JComboBox[1];
        walk(root, c -> {
            if (found[0] == null && c instanceof JComboBox<?> box && box.isShowing()) found[0] = box;
        });
        return found[0];
    }

    private static AbstractButton findExact(Component root, String text) {
        AbstractButton[] found = new AbstractButton[1];
        walk(root, c -> {
            if (found[0] == null && c instanceof AbstractButton b && b.isShowing()
                    && text.equals(b.getText())) found[0] = b;
        });
        if (found[0] == null) throw new IllegalStateException("No button " + text);
        return found[0];
    }

    private static AbstractButton find(Component root, String text) {
        AbstractButton[] found = new AbstractButton[1];
        walk(root, c -> {
            if (found[0] == null && c instanceof AbstractButton b && b.isShowing()
                    && b.getText() != null && b.getText().contains(text)) found[0] = b;
        });
        if (found[0] == null) throw new IllegalStateException("No button containing " + text);
        return found[0];
    }

    private static void walk(Component c, java.util.function.Consumer<Component> visit) {
        visit.accept(c);
        if (c instanceof Container box) {
            for (Component child : box.getComponents()) walk(child, visit);
        }
    }

    private static void shot(Robot robot, Window window, Path file) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            window.toFront();
            window.requestFocus();
        });
        pause(250);
        Rectangle bounds = window.getBounds();
        BufferedImage image = robot.createScreenCapture(bounds);
        ImageIO.write(image, "png", file.toFile());
        System.out.println("Wrote " + file);
    }

    private static void shotWindow(Robot robot, Path file) throws Exception {
        Window dialog = null;
        for (Window w : Window.getWindows()) {
            if (w.isShowing() && !(w instanceof Frame)) dialog = w;
        }
        if (dialog == null) {
            System.out.println("No dialog for " + file);
            return;
        }
        shot(robot, dialog, file);
    }

    private static void pause(long ms) throws InterruptedException {
        Thread.sleep(ms);
    }
}
