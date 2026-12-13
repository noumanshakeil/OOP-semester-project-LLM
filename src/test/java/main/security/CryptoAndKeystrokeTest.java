package main.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import javax.crypto.SecretKey;
import main.exceptions.IntegrityException;
import main.model.User;
import main.security.auth.KeystrokeDynamics;
import main.security.auth.KeystrokeSample;
import main.security.authz.RiskLevel;
import main.security.crypto.AesGcm;
import main.security.crypto.FieldCipher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CryptoAndKeystrokeTest {

    private SecuritySupport lab;

    @BeforeEach
    void setUp() throws Exception {
        lab = SecuritySupport.open();
    }

    @AfterEach
    void tearDown() {
        lab.close();
    }

    @Test
    void ciphertextCannotBeOpenedUnderAnotherQuestionsAad() {
        SecretKey dek = AesGcm.randomKey();
        String sealed = FieldCipher.seal(dek, 7, 100, "question_text", "What is AES-GCM?");
        assertEquals("What is AES-GCM?", FieldCipher.open(dek, 7, 100, "question_text", sealed));
        assertThrows(IntegrityException.class,
            () -> FieldCipher.open(dek, 7, 101, "question_text", sealed));
        assertThrows(IntegrityException.class,
            () -> FieldCipher.open(dek, 8, 100, "question_text", sealed));
        assertThrows(IntegrityException.class,
            () -> FieldCipher.open(dek, 7, 100, "correct_answer", sealed));
    }

    @Test
    void wrappedQuizKeyIsBoundToTheQuizId() {
        SecretKey dek = AesGcm.randomKey();
        byte[] wrapped = FieldCipher.wrapDek(4, dek);
        assertTrue(java.util.Arrays.equals(dek.getEncoded(), FieldCipher.unwrapDek(4, wrapped).getEncoded()));
        assertThrows(IntegrityException.class, () -> FieldCipher.unwrapDek(5, wrapped));
    }

    @Test
    void keystrokeSignalEnrolsThenFlagsOutliersAndPaste() {
        lab.signupStudent("ada");
        User user = new main.dao.UserDAO().findByUsername("ada");
        KeystrokeDynamics dynamics = new KeystrokeDynamics();
        KeystrokeSample steady = sample(100);
        for (int i = 0; i < 5; i++) {
            assertEquals(RiskLevel.LOW, dynamics.assessAndUpdate(user.getId(), steady));
        }
        assertEquals(RiskLevel.HIGH, dynamics.assessAndUpdate(user.getId(), sample(900)));
        assertEquals(RiskLevel.MEDIUM, dynamics.assessAndUpdate(user.getId(), KeystrokeSample.pasted()));
        assertEquals(RiskLevel.LOW, dynamics.assessAndUpdate(user.getId(), KeystrokeSample.absent()));
    }

    @Test
    void demoSeedCreatesFakeUsers() {
        main.app.DemoSeeder.seedIfEmpty();
        main.app.DemoSeeder.seedIfEmpty();
        var session = lab.auth.login(main.app.DemoSeeder.TEACHER, main.app.DemoSeeder.TEACHER_PASSWORD.toCharArray());
        assertTrue(session.isTeacher());
        assertEquals(1, main.db.DatabaseManager.queryInt(
            "SELECT COUNT(*) FROM users WHERE username = ?", main.app.DemoSeeder.STUDENT));
    }

    private static KeystrokeSample sample(long dwellMs) {
        long dwell = dwellMs * 1_000_000L;
        List<long[]> events = new ArrayList<>();
        events.add(new long[] {65, 0L, dwell});
        events.add(new long[] {66, dwell + 80_000_000L, dwell + 80_000_000L + dwell});
        return KeystrokeSample.typed(events);
    }
}
