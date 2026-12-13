package main.gui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import main.model.AttemptRecord;
import main.security.audit.ChainReport;
import main.security.authz.Session;
import main.security.exam.AttemptCheck;
import main.service.IntegrityService;

/**
 * Teacher view of the audit chain and signed results.
 * Abdullah's area: chain status, the first bad row, and receipt checks.
 */
public class IntegrityCenterPanel extends JPanel {

    private final Session session;
    private final IntegrityService integrity = new IntegrityService();
    private final JPanel body = new JPanel(new BorderLayout(0, 12));

    public IntegrityCenterPanel(Session session) {
        this.session = session;
        setLayout(new BorderLayout());
        setBackground(UITheme.BG);
        setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        add(header(), BorderLayout.NORTH);
        body.setOpaque(false);
        add(body, BorderLayout.CENTER);
        refresh(null);
    }

    private JPanel header() {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(0, 0, 12, 0));
        row.add(UITheme.headingLabel("Integrity Center"), BorderLayout.WEST);
        JButton run = UITheme.primaryBtn("Run verification");
        run.addActionListener(e -> refresh(run));
        row.add(run, BorderLayout.EAST);
        return row;
    }

    private void refresh(JButton source) {
        body.removeAll();
        try {
            ChainReport report = integrity.verifyChain(session);
            JPanel north = new JPanel();
            north.setOpaque(false);
            north.setLayout(new BoxLayout(north, BoxLayout.Y_AXIS));
            String honey = main.security.Honeypot.alertSummary();
            if (honey != null) {
                JLabel alert = UITheme.colorLabel(honey, UITheme.DANGER);
                alert.setFont(UITheme.SUBHEAD_FONT);
                north.add(alert);
                north.add(Box.createVerticalStrut(8));
            }
            north.add(summary(report));
            north.add(Box.createVerticalStrut(12));
            ChainStrip strip = new ChainStrip();
            strip.show(integrity.chain(session), report.firstBadSeq, report.ok);
            north.add(UITheme.scrollPane(strip));
            body.add(north, BorderLayout.NORTH);
            body.add(UITheme.scrollPane(resultsTable()), BorderLayout.CENTER);
            body.add(receiptRow(), BorderLayout.SOUTH);
        } catch (RuntimeException ex) {
            ErrorDialog.show(this, ex);
        }
        body.revalidate();
        body.repaint();
    }

    private JPanel summary(ChainReport report) {
        JPanel card = UITheme.card();
        card.setLayout(new BorderLayout());
        Color tone = report.ok ? UITheme.SUCCESS : UITheme.DANGER;
        String title = report.ok ? "Chain intact" : "Chain broken";
        JLabel head = UITheme.colorLabel(title + "  ·  " + report.entries + " entries  ·  head " + report.headFingerprint, tone);
        head.setFont(UITheme.SUBHEAD_FONT);
        card.add(head, BorderLayout.NORTH);
        String detail = report.ok
            ? "Anchor count matches the log. HMAC-SHA256 links check out."
            : "First bad row: " + report.firstBadSeq + ". " + report.reason;
        JLabel sub = UITheme.mutedLabel(detail);
        sub.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        card.add(sub, BorderLayout.CENTER);
        return card;
    }

    private JTable resultsTable() {
        List<AttemptRecord> records = integrity.ownedAttempts(session);
        String[] cols = {"Attempt", "Student", "Quiz", "Score", "Signer", "Integrity", "Fingerprint"};
        Object[][] data = new Object[records.size()][cols.length];
        for (int i = 0; i < records.size(); i++) {
            AttemptRecord r = records.get(i);
            data[i][0] = r.getId();
            data[i][1] = r.getStudentName();
            data[i][2] = r.getQuizTitle();
            data[i][3] = r.getResult().getScore() + " / " + r.getResult().getTotalMarks();
            data[i][4] = r.getSignerType().isBlank() ? "—" : r.getSignerType();
            data[i][5] = r.getSignatureStatus();
            data[i][6] = r.getFingerprint();
        }
        JTable table = new JTable(data, cols) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table.setFont(UITheme.BODY_FONT);
        table.setRowHeight(36);
        table.setBackground(UITheme.SURFACE);
        table.getTableHeader().setFont(UITheme.SUBHEAD_FONT);
        return table;
    }

    private JPanel receiptRow() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        row.add(UITheme.bodyLabel("Check receipt, attempt id:"));
        JTextField idField = UITheme.textField();
        idField.setPreferredSize(new Dimension(100, 36));
        JButton check = UITheme.secondaryBtn("Verify");
        check.addActionListener(e -> {
            try {
                int id = Integer.parseInt(idField.getText().trim());
                AttemptCheck result = integrity.checkReceipt(session, id);
                JOptionPane.showMessageDialog(this,
                    (result.valid ? "VALID" : "INVALID") + "\n"
                        + result.detail + "\nFingerprint: " + result.fingerprint,
                    "Receipt " + id,
                    result.valid ? JOptionPane.INFORMATION_MESSAGE : JOptionPane.WARNING_MESSAGE);
            } catch (NumberFormatException nfe) {
                JOptionPane.showMessageDialog(this, "Enter the attempt id from the receipt.");
            } catch (RuntimeException ex) {
                ErrorDialog.show(this, ex);
            }
        });
        row.add(idField);
        row.add(check);
        row.add(Box.createHorizontalStrut(8));
        JLabel hint = UITheme.mutedLabel("A later edit to that score fails this check.");
        hint.setVerticalAlignment(SwingConstants.CENTER);
        row.add(hint);
        return row;
    }
}
