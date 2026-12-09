package duplicate;

import java.util.Locale;

/** The three values allowed in duplicate_candidates.decision. */
public enum DuplicateDecision {
    PENDING("Pending"),
    CONFIRMED("Confirmed"),
    DISMISSED("Dismissed");

    private final String displayName;

    DuplicateDecision(String displayName) {
        this.displayName = displayName;
    }

    /** The text stored in the database ("Pending", "Confirmed", "Dismissed"). */
    public String displayName() {
        return displayName;
    }

    /** Accepts "Confirmed", "CONFIRMED" or "confirmed". */
    public static DuplicateDecision fromText(String text) {
        if (text == null) {
            throw new IllegalArgumentException("decision must not be null");
        }
        String key = text.trim().toUpperCase(Locale.ROOT);
        for (DuplicateDecision decision : values()) {
            if (decision.name().equals(key)) {
                return decision;
            }
        }
        throw new IllegalArgumentException("Unknown decision: " + text);
    }
}
