package main.gui;

import java.awt.*;
import java.awt.datatransfer.StringSelection;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import main.exceptions.LockoutException;
import main.exceptions.TotpChallengeException;
import main.security.auth.KeystrokeSample;
import main.security.auth.PasswordGenerator;
import main.security.authz.RiskLevel;
import main.security.authz.Session;
import main.service.AuthService;
import main.utils.SecurityUtil;

/**
 * Sign-in and create-account. The strength meter is only on create account.
 */
public class LoginFrame extends JFrame {

    private final AuthService authService = new AuthService();
    private final PasswordTimingCapture typing = new PasswordTimingCapture();
    private final CardLayout deck = new CardLayout();
    private final JPanel pages = new JPanel(deck);

    private JTextField usernameField;
    private JPasswordField passwordField;
    private JTextField totpField;
    private JLabel totpLabel;
    private JLabel statusLabel;
    private JButton loginBtn;
    private JCheckBox signInMotion;
    private JCheckBox createMotion;
    private Timer lockTimer;

    private JTextField createUserField;
    private JPasswordField createPasswordField;
    private JPasswordField confirmField;
    private StrengthMeter strengthMeter;
    private JComboBox<String> roleCombo;
    private JTextField inviteField;
    private JLabel inviteLabel;
    private JLabel createStatus;
    private JButton createBtn;

    public LoginFrame() {
        setTitle("QuizSecureX");
        setSize(1080, 760);
        setMinimumSize(new Dimension(900, 620));
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new GridLayout(1, 2));
        setContentPane(root);
        root.add(buildBrandPanel());

        pages.setOpaque(false);
        pages.add(scrollable(buildSignInCard()), "in");
        pages.add(scrollable(buildCreateCard()), "up");
        root.add(pages);

        getRootPane().setDefaultButton(loginBtn);
        setVisible(true);
        usernameField.requestFocusInWindow();
    }

    private JPanel buildBrandPanel() {
        NetworkBackground panel = new NetworkBackground();
        panel.setLayout(new GridBagLayout());

        JPanel inner = new JPanel();
        inner.setOpaque(false);
        inner.setLayout(new BoxLayout(inner, BoxLayout.Y_AXIS));
        inner.setMaximumSize(new Dimension(340, 440));

        ShieldMark shield = new ShieldMark();
        shield.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel name = new JLabel("QuizSecureX", JLabel.CENTER);
        name.setFont(UITheme.DISPLAY_FONT);
        name.setForeground(Color.WHITE);
        name.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel tag = new JLabel(
            "<html><div style='text-align:center;width:280px;color:#D5DCF0;'>"
            + "Signed results. An audit chain you can see. A quiz that stays on this machine."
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

    private JPanel buildSignInCard() {
        JPanel card = formCard();
        card.add(leftHeading("Sign in"));
        card.add(Box.createVerticalStrut(4));
        card.add(wrappingMuted("Teacher and student accounts stay on this computer."));
        card.add(Box.createVerticalStrut(18));

        usernameField = UITheme.textField();
        passwordField = UITheme.passwordField();
        passwordField.addKeyListener(typing);
        addField(card, "Username", usernameField);
        card.add(Box.createVerticalStrut(12));
        addField(card, "Password", passwordField);

        totpLabel = UITheme.bodyLabel("Authenticator code");
        totpLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        totpLabel.setVisible(false);
        totpField = UITheme.textField();
        styleField(totpField);
        totpField.setVisible(false);
        card.add(Box.createVerticalStrut(12));
        card.add(totpLabel);
        card.add(Box.createVerticalStrut(6));
        card.add(totpField);

        statusLabel = statusLine();
        card.add(Box.createVerticalStrut(8));
        card.add(statusLabel);

        loginBtn = UITheme.primaryBtn("Sign In");
        JButton signupBtn = UITheme.secondaryBtn("Create Account");
        stretch(loginBtn);
        stretch(signupBtn);
        loginBtn.addActionListener(e -> handleLogin());
        signupBtn.addActionListener(e -> showCreate());

        signInMotion = reduceMotionBox();
        card.add(Box.createVerticalStrut(8));
        card.add(loginBtn);
        card.add(Box.createVerticalStrut(8));
        card.add(signupBtn);
        card.add(Box.createVerticalStrut(10));
        card.add(signInMotion);
        return card;
    }

    private JPanel buildCreateCard() {
        JPanel card = formCard();
        card.add(leftHeading("Create account"));
        card.add(Box.createVerticalStrut(4));
        card.add(wrappingMuted("Choose a role. A teacher account needs the invite code from this computer."));
        card.add(Box.createVerticalStrut(16));

        createUserField = UITheme.textField();
        createPasswordField = UITheme.passwordField();
        confirmField = UITheme.passwordField();
        addField(card, "Username", createUserField);
        card.add(Box.createVerticalStrut(12));
        addField(card, "Password", createPasswordField);
        card.add(Box.createVerticalStrut(8));

        strengthMeter = new StrengthMeter();
        strengthMeter.setAlignmentX(Component.LEFT_ALIGNMENT);
        strengthMeter.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        card.add(strengthMeter);
        DocumentListener live = new DocumentListener() {
            private void refresh() {
                strengthMeter.setPassword(createPasswordField.getPassword(), createUserField.getText().trim());
            }
            @Override public void insertUpdate(DocumentEvent e) { refresh(); }
            @Override public void removeUpdate(DocumentEvent e) { refresh(); }
            @Override public void changedUpdate(DocumentEvent e) { refresh(); }
        };
        createPasswordField.getDocument().addDocumentListener(live);
        createUserField.getDocument().addDocumentListener(live);

        card.add(Box.createVerticalStrut(10));
        addField(card, "Confirm password", confirmField);
        card.add(Box.createVerticalStrut(10));

        JButton suggest = UITheme.secondaryBtn("Suggest strong password");
        JButton copy = UITheme.secondaryBtn("Copy");
        stretch(suggest);
        stretch(copy);
        suggest.addActionListener(e -> suggestPassword());
        copy.addActionListener(e -> copyPassword());
        JPanel row = new JPanel(new GridLayout(1, 2, 8, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        row.add(suggest);
        row.add(copy);
        card.add(row);
        card.add(Box.createVerticalStrut(6));
        card.add(wrappingMuted("Save it in a password manager. Suggest fills both fields and shows the password once."));

        card.add(Box.createVerticalStrut(12));
        JLabel roleLabel = UITheme.bodyLabel("Role");
        roleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        roleCombo = new JComboBox<>(new String[]{"STUDENT", "TEACHER"});
        roleCombo.setFont(UITheme.BODY_FONT);
        roleCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        roleCombo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        card.add(roleLabel);
        card.add(Box.createVerticalStrut(6));
        card.add(roleCombo);

        inviteLabel = UITheme.bodyLabel("Teacher invite code");
        inviteLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        inviteField = UITheme.textField();
        styleField(inviteField);
        inviteLabel.setVisible(false);
        inviteField.setVisible(false);
        roleCombo.addActionListener(e -> {
            boolean teacher = "TEACHER".equals(roleCombo.getSelectedItem());
            inviteLabel.setVisible(teacher);
            inviteField.setVisible(teacher);
            packCreate();
        });
        card.add(Box.createVerticalStrut(12));
        card.add(inviteLabel);
        card.add(Box.createVerticalStrut(6));
        card.add(inviteField);

        createStatus = statusLine();
        card.add(Box.createVerticalStrut(8));
        card.add(createStatus);

        createBtn = UITheme.primaryBtn("Create Account");
        JButton back = UITheme.secondaryBtn("Back to sign in");
        stretch(createBtn);
        stretch(back);
        createBtn.addActionListener(e -> handleSignup());
        back.addActionListener(e -> showSignIn());
        card.add(Box.createVerticalStrut(8));
        card.add(createBtn);
        card.add(Box.createVerticalStrut(8));
        card.add(back);
        card.add(Box.createVerticalStrut(8));
        createMotion = reduceMotionBox();
        card.add(createMotion);
        return card;
    }

    private void showCreate() {
        stopLockCountdown();
        createStatus.setText(" ");
        deck.show(pages, "up");
        getRootPane().setDefaultButton(createBtn);
        createUserField.requestFocusInWindow();
    }

    private void showSignIn() {
        wipe(createPasswordField);
        wipe(confirmField);
        createStatus.setText(" ");
        deck.show(pages, "in");
        getRootPane().setDefaultButton(loginBtn);
        usernameField.requestFocusInWindow();
    }

    private void suggestPassword() {
        char[] generated = PasswordGenerator.generate();
        String shown = new String(generated);
        createPasswordField.setText(shown);
        confirmField.setText(shown);
        SecurityUtil.wipe(generated);
        UITheme.revealPassword(createPasswordField);
        createPasswordField.requestFocusInWindow();
        createStatus.setForeground(UITheme.SUCCESS);
        createStatus.setText("Password filled in. Copy it into a password manager.");
    }

    private void copyPassword() {
        char[] pw = createPasswordField.getPassword();
        try {
            if (pw.length == 0) {
                createStatus.setForeground(UITheme.DANGER);
                createStatus.setText("Nothing to copy yet.");
                return;
            }
            Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(new String(pw)), null);
            createStatus.setForeground(UITheme.SUCCESS);
            createStatus.setText("Copied. Save it in a password manager.");
        } finally {
            SecurityUtil.wipe(pw);
        }
    }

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
            packCreate();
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
        loginBtn.setEnabled(false);
        lockTimer = new Timer(200, e -> {
            long left = ex.lockedUntil - System.currentTimeMillis();
            if (left <= 0) {
                statusLabel.setText("You can try to sign in again.");
                loginBtn.setEnabled(true);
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
        if (loginBtn != null) loginBtn.setEnabled(true);
    }

    private void handleSignup() {
        String u = createUserField.getText().trim();
        char[] p = createPasswordField.getPassword();
        char[] confirm = confirmField.getPassword();
        createStatus.setForeground(UITheme.DANGER);
        createStatus.setText(" ");
        try {
            if (u.isEmpty() || p.length == 0 || confirm.length == 0) {
                createStatus.setText("Fill in username, password, and confirm.");
                return;
            }
            if (!java.util.Arrays.equals(p, confirm)) {
                createStatus.setText("Passwords do not match.");
                return;
            }
            String role = (String) roleCombo.getSelectedItem();
            String invite = null;
            if ("TEACHER".equals(role)) {
                invite = inviteField.getText().trim();
                if (invite.isEmpty()) {
                    createStatus.setText("Enter the teacher invite code.");
                    return;
                }
            }
            authService.signup(u, p.clone(), role, invite);
            wipe(createPasswordField);
            wipe(confirmField);
            createStatus.setForeground(UITheme.SUCCESS);
            createStatus.setText("Account created. You can sign in.");
            Toast.show(this, "Account created. You can sign in.");
            usernameField.setText(u);
            showSignIn();
            statusLabel.setForeground(UITheme.SUCCESS);
            statusLabel.setText("Account created. You can sign in.");
        } catch (RuntimeException ex) {
            createStatus.setForeground(UITheme.DANGER);
            createStatus.setText(ErrorDialog.safeText(ex));
        } finally {
            SecurityUtil.wipe(p);
            SecurityUtil.wipe(confirm);
        }
    }

    private void packCreate() {
        pages.revalidate();
        pages.repaint();
    }

    private static void wipe(JPasswordField field) {
        char[] current = field.getPassword();
        field.setText("");
        SecurityUtil.wipe(current);
    }

    private static JPanel formCard() {
        JPanel card = UITheme.card();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        return card;
    }

    private static JLabel leftHeading(String text) {
        JLabel heading = UITheme.headingLabel(text);
        heading.setAlignmentX(Component.LEFT_ALIGNMENT);
        return heading;
    }

    private static JLabel wrappingMuted(String text) {
        JLabel l = new JLabel("<html><body style='width:300px'>" + text + "</body></html>");
        l.setFont(UITheme.SMALL_FONT);
        l.setForeground(UITheme.TEXT_MUTED);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private static JLabel statusLine() {
        JLabel l = UITheme.colorLabel(" ", UITheme.DANGER);
        l.setFont(UITheme.SMALL_FONT);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private static void addField(JPanel card, String label, JComponent field) {
        JLabel l = UITheme.bodyLabel(label);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        styleField(field);
        card.add(l);
        card.add(Box.createVerticalStrut(6));
        card.add(field);
    }

    private static void styleField(JComponent field) {
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
    }

    private static void stretch(JButton button) {
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
    }

    private JCheckBox reduceMotionBox() {
        JCheckBox reduce = new JCheckBox("Reduce motion");
        reduce.setOpaque(false);
        reduce.setForeground(UITheme.TEXT_MUTED);
        reduce.setFont(UITheme.SMALL_FONT);
        reduce.setSelected(Motion.reduced());
        reduce.setAlignmentX(Component.LEFT_ALIGNMENT);
        reduce.addActionListener(e -> {
            Motion.setReduced(reduce.isSelected());
            if (signInMotion != null) signInMotion.setSelected(reduce.isSelected());
            if (createMotion != null) createMotion.setSelected(reduce.isSelected());
        });
        return reduce;
    }

    private static JComponent scrollable(JComponent card) {
        JPanel sized = new JPanel(new BorderLayout()) {
            @Override public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                d.width = 440;
                return d;
            }
            @Override public Dimension getMaximumSize() {
                Dimension d = super.getMaximumSize();
                d.width = 440;
                return d;
            }
        };
        sized.setOpaque(false);
        sized.add(card, BorderLayout.CENTER);
        JPanel holder = new JPanel(new GridBagLayout()) {
            @Override public boolean isValidateRoot() { return false; }
        };
        holder.setBackground(UITheme.BG);
        holder.add(sized);
        ScrollableCenter center = new ScrollableCenter(holder);
        JScrollPane scroll = new JScrollPane(center);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(true);
        scroll.setBackground(UITheme.BG);
        scroll.getViewport().setBackground(UITheme.BG);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    /** Centers the form when it fits, and scrolls when the window is short. */
    private static final class ScrollableCenter extends JPanel implements Scrollable {
        ScrollableCenter(JComponent content) {
            super(new BorderLayout());
            setBackground(UITheme.BG);
            add(content, BorderLayout.CENTER);
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) { return 64; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() {
            Container parent = getParent();
            return parent == null || getPreferredSize().height <= parent.getHeight();
        }
    }
}
