package main.gui;

import java.awt.*;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import main.exceptions.LockoutException;
import main.exceptions.TotpChallengeException;
import main.security.auth.KeystrokeSample;
import main.security.authz.RiskLevel;
import main.security.authz.Session;
import main.service.AuthService;
import main.utils.SecurityUtil;

/**
 * Login screen.
 * Left half: dark gradient brand panel with app identity.
 * Right half: clean white card with sign-in / sign-up form.
 */
public class LoginFrame extends JFrame {

    private JTextField     usernameField;
    private JPasswordField passwordField;
    private JLabel         statusLabel;
    private StrengthMeter  strengthMeter;
    private JTextField     totpField;
    private JLabel         totpLabel;
    private JCheckBox      reduceMotion;
    private Timer          lockTimer;

    private final AuthService authService = new AuthService();
    private final PasswordTimingCapture typing = new PasswordTimingCapture();

    public LoginFrame() {
        setTitle("QuizSecureX");
        setSize(980, 640);
        setMinimumSize(new Dimension(860, 560));
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new GridLayout(1, 2));
        setContentPane(root);

        root.add(buildBrandPanel());
        root.add(buildFormPanel());

        setVisible(true);
    }

    // ── Left brand panel ────────────────────────────────────────────────
    private JPanel buildBrandPanel() {
        NetworkBackground panel = new NetworkBackground();
        panel.setLayout(new GridBagLayout());

        JPanel inner = new JPanel();
        inner.setOpaque(false);
        inner.setLayout(new BoxLayout(inner, BoxLayout.Y_AXIS));
        inner.setMaximumSize(new Dimension(320, 420));

        ShieldMark shield = new ShieldMark();
        shield.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel name = new JLabel("QuizSecureX", JLabel.CENTER);
        name.setFont(UITheme.DISPLAY_FONT);
        name.setForeground(Color.WHITE);
        name.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel tag = new JLabel(
            "<html><div style='text-align:center;color:#D5DCF0;'>"
            + "Signed results. An audit chain you can see.<br>A quiz that stays on this machine."
            + "</div></html>", JLabel.CENTER);
        tag.setFont(UITheme.BODY_FONT);
        tag.setAlignmentX(Component.CENTER_ALIGNMENT);

        JPanel chips = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 4));
        chips.setOpaque(false);
        for (String f : new String[]{"Signed scores", "HMAC chain", "Exam token"}) {
            chips.add(UITheme.badge(f, new Color(62, 224, 197, 36), UITheme.ACCENT));
        }
        chips.setAlignmentX(Component.CENTER_ALIGNMENT);

        inner.add(shield);
        inner.add(Box.createVerticalStrut(8));
        inner.add(name);
        inner.add(Box.createVerticalStrut(8));
        inner.add(tag);
        inner.add(Box.createVerticalStrut(16));
        inner.add(chips);
        panel.add(inner);
        return panel;
    }

    // ── Right form panel ─────────────────────────────────────────────────
    private JPanel buildFormPanel() {
        JPanel bg = new JPanel(new GridBagLayout());
        bg.setBackground(UITheme.BG);

        JPanel card = UITheme.card();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setPreferredSize(new Dimension(360, 520));

        JLabel heading = UITheme.headingLabel("Sign in");
        heading.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel sub = UITheme.mutedLabel("Teacher and student accounts stay on this computer.");
        sub.setAlignmentX(Component.LEFT_ALIGNMENT);

        // username
        JLabel uLabel = UITheme.bodyLabel("Username");
        uLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        usernameField = UITheme.textField();
        usernameField.setAlignmentX(Component.LEFT_ALIGNMENT);
        usernameField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));

        // password
        JLabel pLabel = UITheme.bodyLabel("Password");
        pLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        passwordField = UITheme.passwordField();
        passwordField.setAlignmentX(Component.LEFT_ALIGNMENT);
        passwordField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        passwordField.addKeyListener(typing);
        strengthMeter = new StrengthMeter();
        strengthMeter.setAlignmentX(Component.LEFT_ALIGNMENT);
        strengthMeter.setMaximumSize(new Dimension(Integer.MAX_VALUE, 8));
        passwordField.getDocument().addDocumentListener(new DocumentListener() {
            private void refresh() {
                strengthMeter.setPassword(passwordField.getPassword());
            }
            @Override public void insertUpdate(DocumentEvent e) { refresh(); }
            @Override public void removeUpdate(DocumentEvent e) { refresh(); }
            @Override public void changedUpdate(DocumentEvent e) { refresh(); }
        });

        statusLabel = UITheme.colorLabel(" ", UITheme.DANGER);
        statusLabel.setFont(UITheme.SMALL_FONT);
        statusLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        // buttons
        JButton loginBtn  = UITheme.primaryBtn("Sign In");
        JButton signupBtn = UITheme.secondaryBtn("Create Account");
        loginBtn .setAlignmentX(Component.LEFT_ALIGNMENT);
        signupBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        loginBtn .setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        signupBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));

        card.add(heading);
        card.add(Box.createVerticalStrut(4));
        card.add(sub);
        card.add(Box.createVerticalStrut(22));
        card.add(uLabel);
        card.add(Box.createVerticalStrut(6));
        card.add(usernameField);
        card.add(Box.createVerticalStrut(14));
        card.add(pLabel);
        card.add(Box.createVerticalStrut(6));
        card.add(passwordField);
        card.add(Box.createVerticalStrut(8));
        card.add(strengthMeter);
        card.add(Box.createVerticalStrut(8));
        totpLabel = UITheme.bodyLabel("Authenticator code");
        totpLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        totpLabel.setVisible(false);
        totpField = UITheme.textField();
        totpField.setAlignmentX(Component.LEFT_ALIGNMENT);
        totpField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        totpField.setVisible(false);
        card.add(totpLabel);
        card.add(Box.createVerticalStrut(6));
        card.add(totpField);
        card.add(Box.createVerticalStrut(6));
        card.add(statusLabel);

        reduceMotion = new JCheckBox("Reduce motion");
        reduceMotion.setOpaque(false);
        reduceMotion.setForeground(UITheme.TEXT_MUTED);
        reduceMotion.setFont(UITheme.SMALL_FONT);
        reduceMotion.setSelected(Motion.reduced());
        reduceMotion.setAlignmentX(Component.LEFT_ALIGNMENT);
        reduceMotion.addActionListener(e -> Motion.setReduced(reduceMotion.isSelected()));
        card.add(Box.createVerticalStrut(6));
        card.add(loginBtn);
        card.add(Box.createVerticalStrut(8));
        card.add(signupBtn);
        card.add(Box.createVerticalStrut(10));
        card.add(reduceMotion);

        bg.add(card);

        loginBtn .addActionListener(e -> handleLogin());
        signupBtn.addActionListener(e -> handleSignup());
        getRootPane().setDefaultButton(loginBtn);

        return bg;
    }

    // ── Actions ──────────────────────────────────────────────────────────
    private void handleLogin() {
        String u = usernameField.getText().trim();
        char[] p = passwordField.getPassword();
        statusLabel.setForeground(UITheme.DANGER);
        statusLabel.setText(" ");

        if (u.isEmpty() || p.length == 0) {
            SecurityUtil.wipe(p);
            statusLabel.setText("Fill in both fields.");
            return;
        }

        KeystrokeSample sample = typing.snapshot();
        try {
            String totp = totpField.isVisible() ? totpField.getText().trim() : null;
            Session session = authService.login(u, p, sample, totp);
            if (session.risk() == RiskLevel.MEDIUM) {
                JOptionPane.showMessageDialog(this,
                    "Unusual typing was recorded and sent to the audit log.\n"
                    + "Waiting a moment before continuing.",
                    "Additional check",
                    JOptionPane.WARNING_MESSAGE);
                try { Thread.sleep(2000); } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
            }
            typing.reset();
            dispose();
            if (session.isStudent()) new StudentDashboardFrame(session);
            else new TeacherDashboardFrame(session);
        } catch (TotpChallengeException ex) {
            typing.reset();
            totpLabel.setVisible(true);
            totpField.setVisible(true);
            statusLabel.setForeground(UITheme.WARNING);
            statusLabel.setText(ex.getMessage());
            totpField.requestFocusInWindow();
        } catch (LockoutException ex) {
            typing.reset();
            startLockCountdown(ex);
        } catch (RuntimeException ex) {
            typing.reset();
            stopLockCountdown();
            statusLabel.setText(ErrorDialog.safeText(ex));
        }
    }

    private void startLockCountdown(LockoutException ex) {
        stopLockCountdown();
        lockTimer = new Timer(200, e -> {
            long left = ex.lockedUntil - System.currentTimeMillis();
            if (left <= 0) {
                statusLabel.setText("You can try to sign in again.");
                ((Timer) e.getSource()).stop();
            } else {
                statusLabel.setText("Locked for " + ((left + 999) / 1000) + "s. " + ex.getMessage());
            }
        });
        lockTimer.setInitialDelay(0);
        lockTimer.start();
    }

    private void stopLockCountdown() {
        if (lockTimer != null) lockTimer.stop();
    }

    private void handleSignup() {
        String u = usernameField.getText().trim();
        char[] p = passwordField.getPassword();
        statusLabel.setForeground(UITheme.DANGER);
        statusLabel.setText(" ");

        if (u.isEmpty() || p.length == 0) {
            SecurityUtil.wipe(p);
            statusLabel.setText("Fill in both fields.");
            return;
        }

        String[] roles = {"STUDENT", "TEACHER"};
        String role = (String) JOptionPane.showInputDialog(
            this, "Select your role:", "Create Account",
            JOptionPane.QUESTION_MESSAGE, null, roles, roles[0]);
        if (role == null) {
            SecurityUtil.wipe(p);
            return;
        }

        String invite = null;
        if ("TEACHER".equals(role)) {
            invite = JOptionPane.showInputDialog(this,
                "Teacher accounts need the invite code from your lab lead:",
                "Teacher invite",
                JOptionPane.QUESTION_MESSAGE);
            if (invite == null) {
                SecurityUtil.wipe(p);
                return;
            }
        }

        try {
            authService.signup(u, p, role, invite);
            typing.reset();
            statusLabel.setForeground(UITheme.SUCCESS);
            statusLabel.setText("Account created. You can sign in.");
            Toast.show(this, "Account created. You can sign in.");
        } catch (RuntimeException ex) {
            statusLabel.setForeground(UITheme.DANGER);
            statusLabel.setText(ErrorDialog.safeText(ex));
        }
    }
}
