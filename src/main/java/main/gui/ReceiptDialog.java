package main.gui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import main.security.exam.Receipt;

/** Modal receipt. Same facts as before, with a fingerprint grid. */
public final class ReceiptDialog {

    private ReceiptDialog() {}

    public static void show(Component parent, Receipt receipt, boolean autoSubmit, String grade) {
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(parent), "Your receipt",
            java.awt.Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        JPanel root = new JPanel(new BorderLayout(16, 0));
        root.setBackground(UITheme.SURFACE);
        root.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));

        FingerprintMark mark = new FingerprintMark();
        mark.setHex(receipt.signatureFingerprint);
        mark.setPreferredSize(new Dimension(120, 120));
        root.add(mark, BorderLayout.WEST);

        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JLabel title = UITheme.headingLabel(autoSubmit ? "Submitted after violations" : "Quiz complete");
        title.setForeground(autoSubmit ? UITheme.WARNING : UITheme.TEXT);
        JLabel score = new JLabel(receipt.score + " / " + receipt.totalMarks);
        score.setFont(UITheme.DISPLAY_FONT);
        score.setForeground(UITheme.PRIMARY);
        JLabel gradeLabel = UITheme.bodyLabel(grade);
        String pending = receipt.hasPending()
            ? receipt.pendingMarks + " marks still with your teacher"
            : "No written marks waiting";
        JLabel meta = UITheme.mutedLabel(String.format("%.1f%%   ·   %s", receipt.percentage(), pending));
        JLabel id = new JLabel("Attempt " + receipt.attemptId);
        id.setFont(UITheme.MONO_FONT);
        id.setForeground(UITheme.TEXT);
        JLabel sig = new JLabel("sig " + receipt.signatureFingerprint);
        sig.setFont(UITheme.MONO_FONT);
        sig.setForeground(UITheme.ACCENT);
        JLabel chain = new JLabel("chain " + receipt.chainFingerprint);
        chain.setFont(UITheme.MONO_FONT);
        chain.setForeground(UITheme.TEXT_MUTED);
        text.add(title);
        text.add(Box.createVerticalStrut(6));
        text.add(score);
        text.add(gradeLabel);
        text.add(Box.createVerticalStrut(4));
        text.add(meta);
        text.add(Box.createVerticalStrut(10));
        text.add(id);
        text.add(sig);
        text.add(chain);
        if (autoSubmit) {
            JLabel warn = UITheme.colorLabel("Auto-submitted. Your teacher can see the violation count.", UITheme.WARNING);
            warn.setFont(UITheme.SMALL_FONT);
            text.add(Box.createVerticalStrut(8));
            text.add(warn);
        }
        root.add(text, BorderLayout.CENTER);

        JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        south.setOpaque(false);
        south.setBorder(BorderFactory.createEmptyBorder(12, 0, 0, 0));
        JButton ok = UITheme.primaryBtn("Back to my quizzes");
        ok.addActionListener(e -> dialog.dispose());
        south.add(ok);
        root.add(south, BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.pack();
        dialog.setMinimumSize(new Dimension(480, 260));
        dialog.setLocationRelativeTo(parent);
        dialog.setVisible(true);
    }
}
