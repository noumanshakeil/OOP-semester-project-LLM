package main.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.font.FontRenderContext;
import java.util.HashSet;
import java.util.Set;
import javax.swing.JFrame;
import javax.swing.JPasswordField;
import javax.swing.SwingUtilities;
import main.gui.PasswordFieldUI;
import main.gui.UITheme;
import main.security.auth.PasswordGenerator;
import main.utils.SecurityUtil;
import main.utils.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;

class PasswordGeneratorTest {

    @Test
    void generatedPasswordMeetsPolicyAndCharacterClasses() {
        Set<String> seen = new HashSet<>();
        for (int n = 0; n < 20; n++) {
            char[] password = PasswordGenerator.generate();
            try {
                assertEquals(PasswordGenerator.LENGTH, password.length);
                String text = new String(password);
                seen.add(text);
                boolean upper = false, lower = false, digit = false, symbol = false;
                for (char c : password) {
                    assertFalse(c == 'O' || c == '0' || c == 'l' || c == '1', "look-alike: " + c);
                    if (PasswordGenerator.UPPER.indexOf(c) >= 0) upper = true;
                    else if (PasswordGenerator.LOWER.indexOf(c) >= 0) lower = true;
                    else if (PasswordGenerator.DIGITS.indexOf(c) >= 0) digit = true;
                    else if (PasswordGenerator.SYMBOLS.indexOf(c) >= 0) symbol = true;
                    else throw new AssertionError("unexpected character: " + c);
                }
                assertTrue(upper && lower && digit && symbol);
                Validator.password(text, "student");
                Validator.PasswordAssessment assessment = Validator.assessPassword(text, "student");
                assertEquals(4, assessment.score());
                assertEquals("Strong password.", assessment.hint());
            } finally {
                SecurityUtil.wipe(password);
            }
        }
        assertTrue(seen.size() > 1, "SecureRandom should not repeat the same password");
    }

    @Test
    void hintMatchesTheServerPolicyAndKeepsExtrasAdvisory() {
        assertEquals(1, Validator.assessPassword("short1", "ada").score());
        assertTrue(Validator.assessPassword("short1", "ada").hint().toLowerCase().contains("short"));
        assertTrue(Validator.assessPassword("abcdefgh", "ada").hint().toLowerCase().contains("digit"));
        assertTrue(Validator.assessPassword("12345678", "ada").hint().toLowerCase().contains("letter"));
        assertTrue(Validator.assessPassword("AdaAda11", "ada").hint().toLowerCase().contains("username"));
        assertEquals(1, Validator.assessPassword("Teacher1", "Teacher1").score());
        assertEquals(2, Validator.assessPassword("password1", "ada").score());
        assertTrue(Validator.assessPassword("password1", "ada").hint().toLowerCase().contains("common"));
        assertEquals(2, Validator.assessPassword("adaxxxxx1", "ada").score());
        Validator.password("abcdefgh1", "ada");
        assertEquals(3, Validator.assessPassword("abcdefgh1", "ada").score());
        assertTrue(Validator.assessPassword("abcdefgh1", "ada").hint().startsWith("Accepted"));
    }

    @Test
    void caretUsesThePaintedEchoAdvance() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        SwingUtilities.invokeAndWait(() -> {
            UITheme.apply();
            JPasswordField field = UITheme.passwordField();
            assertTrue(field.getUI() instanceof PasswordFieldUI);
            field.setText("a".repeat(40));
            JFrame frame = new JFrame();
            frame.add(field);
            frame.pack();
            frame.setVisible(true);
            try {
                field.paint(field.getGraphics());
                int length = field.getPassword().length;
                Rectangle start = field.modelToView(0);
                Rectangle end = field.modelToView(length);
                int caretSpan = end.x - start.x;
                Font font = field.getFont();
                FontMetrics fm = field.getFontMetrics(font);
                FontRenderContext frc = fm.getFontRenderContext();
                float advance = (float) font.getStringBounds(
                    Character.toString(field.getEchoChar()), frc).getWidth();
                int boundsSpan = Math.round(advance * length);
                int metricSpan = fm.charWidth(field.getEchoChar()) * length;
                assertTrue(Math.abs(caretSpan - boundsSpan) <= 1,
                    "caret " + caretSpan + " bounds " + boundsSpan + " charWidth " + metricSpan);
                if (Math.abs(boundsSpan - metricSpan) > 2) {
                    assertTrue(Math.abs(caretSpan - boundsSpan) < Math.abs(caretSpan - metricSpan));
                }
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            } finally {
                frame.dispose();
            }
        });
    }
}
