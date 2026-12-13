package main.security.auth;

import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.SecretKey;
import main.db.DatabaseManager;
import main.exceptions.DatabaseException;
import main.security.Canonical;
import main.security.authz.RiskLevel;
import main.security.crypto.AesGcm;
import main.security.crypto.AppKeyStore;

/**
 * Scaled-Manhattan risk signal over dwell and flight statistics.
 * Only means and second moments are stored, and the blob is encrypted
 * under the master key. It never replaces the password check.
 */
public final class KeystrokeDynamics {

    static final int ENROL_SAMPLES = 5;
    static final double LOW_MAX = 3.5;
    static final double MEDIUM_MAX = 7.0;
    /** Floor so a tiny enrolled variance cannot explode the score. */
    static final double STD_FLOOR_MS = 8.0;

    public RiskLevel assessAndUpdate(int userId, KeystrokeSample sample) {
        if (sample == null || sample.kind == KeystrokeSample.Kind.ABSENT) return RiskLevel.LOW;
        if (sample.kind == KeystrokeSample.Kind.PASTED) return RiskLevel.MEDIUM;
        Profile profile = load(userId);
        if (profile.samples < ENROL_SAMPLES) {
            merge(profile, sample);
            save(userId, profile);
            return RiskLevel.LOW;
        }
        double distance = distance(profile, sample);
        if (Double.isNaN(distance) || distance < LOW_MAX) {
            merge(profile, sample);
            save(userId, profile);
            return RiskLevel.LOW;
        }
        if (distance < MEDIUM_MAX) return RiskLevel.MEDIUM;
        return RiskLevel.HIGH;
    }

    static double distance(Profile profile, KeystrokeSample sample) {
        double sum = 0;
        int used = 0;
        for (Map.Entry<String, Double> e : sample.features.entrySet()) {
            Feat feat = profile.feats.get(e.getKey());
            if (feat == null || feat.n < 2) continue;
            double var = feat.m2 / (feat.n - 1);
            double std = Math.sqrt(Math.max(var, 0));
            if (std < STD_FLOOR_MS) std = STD_FLOOR_MS;
            sum += Math.abs(e.getValue() - feat.mean) / std;
            used++;
        }
        if (used == 0) return Double.NaN;
        return sum / used;
    }

    private static void merge(Profile profile, KeystrokeSample sample) {
        profile.samples++;
        for (Map.Entry<String, Double> e : sample.features.entrySet()) {
            Feat feat = profile.feats.computeIfAbsent(e.getKey(), k -> new Feat());
            feat.n++;
            double delta = e.getValue() - feat.mean;
            feat.mean += delta / feat.n;
            feat.m2 += delta * (e.getValue() - feat.mean);
        }
    }

    private Profile load(int userId) {
        String sql = "SELECT stats_enc FROM keystroke_profiles WHERE user_id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return new Profile();
                byte[] packed = rs.getBytes(1);
                String text = new String(AesGcm.decrypt(master(), packed, aad(userId)), StandardCharsets.UTF_8);
                return Profile.parse(text);
            }
        } catch (Exception e) {
            throw DatabaseException.safe("load keystroke profile", e);
        }
    }

    private void save(int userId, Profile profile) {
        byte[] enc = AesGcm.encrypt(master(), profile.serialize().getBytes(StandardCharsets.UTF_8), aad(userId));
        String sql = "INSERT INTO keystroke_profiles (user_id, samples, stats_enc) VALUES (?, ?, ?) "
            + "ON CONFLICT(user_id) DO UPDATE SET samples = excluded.samples, stats_enc = excluded.stats_enc";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setInt(2, profile.samples);
            ps.setBytes(3, enc);
            ps.executeUpdate();
        } catch (Exception e) {
            throw DatabaseException.safe("save keystroke profile", e);
        }
    }

    private static SecretKey master() {
        return AppKeyStore.get().master;
    }

    private static byte[] aad(int userId) {
        return new Canonical().putString("keystroke").putInt(userId).toByteArray();
    }

    static final class Feat {
        double mean;
        double m2;
        int n;
    }

    static final class Profile {
        int samples;
        final Map<String, Feat> feats = new LinkedHashMap<>();

        String serialize() {
            StringBuilder sb = new StringBuilder();
            sb.append(samples).append('\n');
            for (Map.Entry<String, Feat> e : feats.entrySet()) {
                Feat f = e.getValue();
                sb.append(e.getKey()).append('\t')
                    .append(f.mean).append('\t')
                    .append(f.m2).append('\t')
                    .append(f.n).append('\n');
            }
            return sb.toString();
        }

        static Profile parse(String text) {
            Profile p = new Profile();
            String[] lines = text.split("\n");
            p.samples = Integer.parseInt(lines[0].trim());
            for (int i = 1; i < lines.length; i++) {
                if (lines[i].isBlank()) continue;
                String[] parts = lines[i].split("\t");
                Feat f = new Feat();
                f.mean = Double.parseDouble(parts[1]);
                f.m2 = Double.parseDouble(parts[2]);
                f.n = Integer.parseInt(parts[3]);
                p.feats.put(parts[0], f);
            }
            return p;
        }
    }
}
