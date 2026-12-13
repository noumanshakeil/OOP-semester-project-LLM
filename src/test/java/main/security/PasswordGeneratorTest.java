package main.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.GraphicsEnvironment;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import main.gui.EchoCaretCheck;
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

    /**
     * Caret versus the last painted dot, at the scales Windows uses.
     * Each scale is its own JVM because {@code sun.java2d.uiScale} is read once.
     */
    @Test
    void caretSitsAfterTheLastDotAtEveryScale() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        String java = ProcessHandle.current().info().command()
            .orElse(System.getProperty("java.home") + "/bin/java");
        String classpath = System.getProperty("java.class.path");
        for (String scale : List.of("1.0", "1.25", "1.5", "2.0")) {
            Process process = new ProcessBuilder(
                java,
                "-Dsun.java2d.uiScale.enabled=true",
                "-Dsun.java2d.uiScale=" + scale,
                "-cp", classpath,
                EchoCaretCheck.class.getName(),
                scale)
                .redirectErrorStream(true)
                .start();
            String output = new String(process.getInputStream().readAllBytes());
            boolean finished = process.waitFor(60, TimeUnit.SECONDS);
            assertTrue(finished, "scale " + scale + " did not finish\n" + output);
            assertEquals(0, process.exitValue(), "scale " + scale + "\n" + output);
            assertTrue(output.contains("OK scale=" + scale), output);
        }
    }
}
