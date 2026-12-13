package main.security.crypto;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Properties;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import main.security.AppHome;
import main.security.Canonical;
import main.utils.SecurityUtil;

/**
 * PKCS12 keystore in the app-data directory. It is unlocked automatically
 * from a local secret file (no startup passphrase) and holds:
 * <ul>
 *   <li>the AES-256 master key (wraps per-quiz data keys)</li>
 *   <li>the HMAC-SHA256 audit key</li>
 *   <li>the Ed25519 system signing seed</li>
 * </ul>
 * The system public key is stored beside the keystore and MAC'd with the
 * audit key, so replacing that file without the keystore is detected.
 * The teacher invite code lives in {@code config.properties} in the same
 * directory, not in the database.
 */
public final class AppKeyStore {

    private static final char[] INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();

    private static final String MASTER = "master-kek";
    private static final String AUDIT = "audit-hmac";
    private static final String SYSTEM = "system-ed25519-seed";

    private static volatile Keys keys;

    private AppKeyStore() {}

    public static final class Keys {
        public final SecretKey master;
        public final SecretKey auditMac;
        public final PrivateKey systemPrivate;
        public final PublicKey systemPublic;
        String teacherInvite;

        Keys(SecretKey master, SecretKey auditMac, PrivateKey systemPrivate,
             PublicKey systemPublic, String teacherInvite) {
            this.master = master;
            this.auditMac = auditMac;
            this.systemPrivate = systemPrivate;
            this.systemPublic = systemPublic;
            this.teacherInvite = teacherInvite;
        }
    }

    public static synchronized Keys get() {
        if (keys == null) keys = loadOrCreate();
        return keys;
    }

    public static synchronized void reset() {
        keys = null;
        pendingPublic = null;
    }

    public static byte[] hmac(byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(get().auditMac);
            return mac.doFinal(data == null ? new byte[0] : data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 is required.", e);
        }
    }

    public static byte[] signSystem(byte[] payload) {
        try {
            Signature sig = Signature.getInstance("Ed25519");
            sig.initSign(get().systemPrivate);
            sig.update(payload);
            return sig.sign();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Ed25519 signing failed.", e);
        }
    }

    public static boolean verifySystem(byte[] payload, byte[] signature) {
        try {
            Signature sig = Signature.getInstance("Ed25519");
            sig.initVerify(get().systemPublic);
            sig.update(payload);
            return sig.verify(signature);
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    private static Keys loadOrCreate() {
        try {
            char[] password = storePassword();
            KeyStore ks = KeyStore.getInstance("PKCS12");
            if (Files.exists(AppHome.keystore())) {
                try (InputStream in = Files.newInputStream(AppHome.keystore())) {
                    ks.load(in, password);
                }
            } else {
                ks.load(null, null);
                ks.setEntry(MASTER, entry(AesGcm.randomKey()), prot(password));
                ks.setEntry(AUDIT, entry(AesGcm.randomKey()), prot(password));
                ks.setEntry(SYSTEM, entry(newSecretSeed()), prot(password));
                try (OutputStream out = Files.newOutputStream(AppHome.keystore())) {
                    ks.store(out, password);
                }
                AppHome.restrict(AppHome.keystore());
            }
            SecretKey master = (SecretKey) ks.getKey(MASTER, password);
            SecretKey auditRaw = (SecretKey) ks.getKey(AUDIT, password);
            SecretKey seed = (SecretKey) ks.getKey(SYSTEM, password);
            SecurityUtil.wipe(password);
            if (master == null || auditRaw == null || seed == null) {
                throw new IllegalStateException("Keystore is missing a required key.");
            }
            SecretKey audit = new SecretKeySpec(auditRaw.getEncoded(), "HmacSHA256");
            PrivateKey systemPrivate = ed25519FromSeed(seed.getEncoded());
            PublicKey systemPublic = loadOrCreatePublic(systemPrivate, audit);
            return new Keys(master, audit, systemPrivate, systemPublic, readInvite());
        } catch (GeneralSecurityException | IOException e) {
            throw new IllegalStateException("Could not open the application keystore.", e);
        }
    }

    private static KeyStore.SecretKeyEntry entry(SecretKey key) {
        return new KeyStore.SecretKeyEntry(key);
    }

    private static KeyStore.PasswordProtection prot(char[] password) {
        return new KeyStore.PasswordProtection(password);
    }

    private static SecretKey newSecretSeed() throws GeneralSecurityException {
        java.security.KeyPairGenerator kpg = java.security.KeyPairGenerator.getInstance("Ed25519");
        java.security.KeyPair kp = kpg.generateKeyPair();
        byte[] seed = seedOf(kp.getPrivate());
        // Remember the matching public key until the MAC file is written.
        pendingPublic = kp.getPublic();
        return new SecretKeySpec(seed, "AES");
    }

    private static PublicKey pendingPublic;

    private static PublicKey loadOrCreatePublic(PrivateKey privateKey, SecretKey audit) throws IOException, GeneralSecurityException {
        if (Files.exists(AppHome.systemPublic())) {
            String[] lines = Files.readString(AppHome.systemPublic()).split("\n");
            byte[] pub = java.util.Base64.getDecoder().decode(lines[0].trim());
            byte[] mac = java.util.Base64.getDecoder().decode(lines[1].trim());
            byte[] expect = hmacWith(audit, new Canonical().putString("system-pub").putBytes(pub).toByteArray());
            if (!SecurityUtil.equal(expect, mac)) {
                throw new IllegalStateException("System public key file failed its MAC.");
            }
            pendingPublic = null;
            return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(pub));
        }
        PublicKey pub = pendingPublic;
        pendingPublic = null;
        if (pub == null) {
            throw new IllegalStateException("System public key is missing.");
        }
        // Confirm the seed we stored matches this public key.
        Signature sig = Signature.getInstance("Ed25519");
        sig.initSign(privateKey);
        sig.update(new byte[] {1, 2, 3});
        byte[] signature = sig.sign();
        sig.initVerify(pub);
        sig.update(new byte[] {1, 2, 3});
        if (!sig.verify(signature)) {
            throw new IllegalStateException("System key pair does not match.");
        }
        byte[] encoded = pub.getEncoded();
        byte[] mac = hmacWith(audit, new Canonical().putString("system-pub").putBytes(encoded).toByteArray());
        Files.writeString(AppHome.systemPublic(),
            java.util.Base64.getEncoder().encodeToString(encoded) + "\n"
                + java.util.Base64.getEncoder().encodeToString(mac) + "\n");
        AppHome.restrict(AppHome.systemPublic());
        return pub;
    }

    private static byte[] hmacWith(SecretKey key, byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(key);
        return mac.doFinal(data);
    }

    private static char[] storePassword() throws IOException {
        if (!Files.exists(AppHome.keystoreSecret())) {
            byte[] raw = SecurityUtil.randomBytes(32);
            Files.writeString(AppHome.keystoreSecret(), SecurityUtil.hex(raw));
            AppHome.restrict(AppHome.keystoreSecret());
        }
        String hex = Files.readString(AppHome.keystoreSecret()).trim();
        return hex.toCharArray();
    }

    private static String readInvite() throws IOException {
        Properties props = new Properties();
        if (Files.exists(AppHome.config())) {
            try (InputStream in = Files.newInputStream(AppHome.config())) {
                props.load(in);
            }
        }
        String invite = props.getProperty("teacher.invite");
        if (invite == null || invite.isBlank()) {
            invite = newInviteCode();
            props.setProperty("teacher.invite", invite);
            if (props.getProperty("teacher.invite.announced") == null) {
                props.setProperty("teacher.invite.announced", "false");
            }
            storeProps(props);
        }
        return invite;
    }

    /** Code for this install. Generated on first use and kept only in the app-data folder. */
    public static String currentInvite() {
        return get().teacherInvite;
    }

    public static boolean needsAnnouncement() {
        return !"true".equalsIgnoreCase(prop("teacher.invite.announced"));
    }

    public static void markAnnounced() {
        Properties props = loadProps();
        props.setProperty("teacher.invite.announced", "true");
        storeProps(props);
    }

    /** Replaces the invite. The caller writes the audit event and must not log the new code. */
    public static synchronized String regenerateInvite() {
        String code = newInviteCode();
        Properties props = loadProps();
        props.setProperty("teacher.invite", code);
        props.setProperty("teacher.invite.announced", "true");
        storeProps(props);
        get().teacherInvite = code;
        return code;
    }

    static String newInviteCode() {
        byte[] raw = SecurityUtil.randomBytes(12);
        StringBuilder sb = new StringBuilder(14);
        for (int i = 0; i < 12; i++) {
            if (i > 0 && i % 4 == 0) sb.append('-');
            sb.append(INVITE_ALPHABET[raw[i] & 31]);
        }
        return sb.toString();
    }

    private static String prop(String key) {
        return loadProps().getProperty(key);
    }

    private static Properties loadProps() {
        Properties props = new Properties();
        if (Files.exists(AppHome.config())) {
            try (InputStream in = Files.newInputStream(AppHome.config())) {
                props.load(in);
            } catch (IOException e) {
                throw new IllegalStateException("Could not read local configuration.", e);
            }
        }
        return props;
    }

    private static void storeProps(Properties props) {
        try (OutputStream out = Files.newOutputStream(AppHome.config())) {
            props.store(out, "QuizSecureX local configuration. Not stored in the database.");
        } catch (IOException e) {
            throw new IllegalStateException("Could not write local configuration.", e);
        }
        AppHome.restrict(AppHome.config());
    }

    /** Java's Ed25519 PKCS#8 ends with a 32-byte seed. */
    static byte[] seedOf(PrivateKey key) {
        byte[] enc = key.getEncoded();
        if (enc.length < 32) throw new IllegalStateException("Unexpected Ed25519 encoding.");
        return Arrays.copyOfRange(enc, enc.length - 32, enc.length);
    }

    static PrivateKey ed25519FromSeed(byte[] seed) throws GeneralSecurityException {
        if (seed.length != 32) throw new IllegalStateException("Ed25519 seed must be 32 bytes.");
        byte[] prefix = new byte[] {
            0x30, 0x2e,
            0x02, 0x01, 0x00,
            0x30, 0x05,
            0x06, 0x03, 0x2b, 0x65, 0x70,
            0x04, 0x22,
            0x04, 0x20
        };
        byte[] pkcs8 = new byte[prefix.length + seed.length];
        System.arraycopy(prefix, 0, pkcs8, 0, prefix.length);
        System.arraycopy(seed, 0, pkcs8, prefix.length, seed.length);
        return KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
    }

    /** Invite comparison that does not leak the code through a short-circuit. */
    public static boolean inviteMatches(String offered) {
        byte[] a = SecurityUtil.sha256((offered == null ? "" : offered).getBytes(StandardCharsets.UTF_8));
        byte[] b = SecurityUtil.sha256(get().teacherInvite.getBytes(StandardCharsets.UTF_8));
        return SecurityUtil.equal(a, b);
    }
}
