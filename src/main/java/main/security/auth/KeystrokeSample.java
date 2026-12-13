package main.security.auth;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One login's timing features. Only dwell and flight statistics are kept;
 * the password itself is never part of the sample.
 */
public final class KeystrokeSample {

    public enum Kind { TYPED, PASTED, ABSENT }

    public final Kind kind;
    public final Map<String, Double> features;

    private KeystrokeSample(Kind kind, Map<String, Double> features) {
        this.kind = kind;
        this.features = features;
    }

    /** Non-GUI callers. The risk signal is not applied. */
    public static KeystrokeSample absent() {
        return new KeystrokeSample(Kind.ABSENT, Map.of());
    }

    public static KeystrokeSample pasted() {
        return new KeystrokeSample(Kind.PASTED, Map.of());
    }

    /**
     * @param events each entry is {@code [keyCode, pressNanos, releaseNanos]}
     *               in the order keys were pressed
     */
    public static KeystrokeSample typed(List<long[]> events) {
        if (events == null || events.size() < 2) {
            return pasted();
        }
        Map<String, Double> features = new LinkedHashMap<>();
        for (int i = 0; i < events.size(); i++) {
            long[] ev = events.get(i);
            if (ev[2] <= ev[1]) continue;
            double dwell = (ev[2] - ev[1]) / 1_000_000.0;
            features.put("d:" + ev[0], dwell);
            if (i + 1 < events.size()) {
                long[] next = events.get(i + 1);
                double flight = (next[1] - ev[2]) / 1_000_000.0;
                if (flight >= 0 && flight < 10_000) {
                    features.put("f:" + ev[0] + "-" + next[0], flight);
                }
            }
        }
        if (features.isEmpty()) return pasted();
        return new KeystrokeSample(Kind.TYPED, Collections.unmodifiableMap(features));
    }
}
