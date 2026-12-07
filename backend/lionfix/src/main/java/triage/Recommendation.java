package triage;

/**
 * A suggested category, priority and department with a confidence value
 * between 0 and 1. Maps to a row in the ai_recommendations table
 * (the explanation goes in its explanation column).
 *
 * When needsReview is true the suggestion fields are null and the
 * administrator classifies the report manually.
 */
public record Recommendation(
        String category,
        String priority,
        String department,
        double confidence,
        String explanation,
        boolean needsReview) {

    /** A result with no suggestion, for the "Needs review" fallback. */
    public static Recommendation flagForReview(String reason) {
        return new Recommendation(null, null, null, 0.0, reason, true);
    }
}
