package duplicate;

/**
 * The outcome of a review. When the outcome is UPDATED, save
 * {@link #record()} (its decision, reviewedBy and reviewedAt are new).
 * When it is REJECTED, nothing should change and {@code record} is null.
 */
public record ReviewResult(Outcome outcome, DuplicateRecord record, String message, int httpStatus) {

    public enum Outcome {
        UPDATED,
        REJECTED
    }

    public boolean rejected() {
        return outcome == Outcome.REJECTED;
    }

    static ReviewResult updated(DuplicateRecord record, String message) {
        return new ReviewResult(Outcome.UPDATED, record, message, 200);
    }

    static ReviewResult rejected(String message, int httpStatus) {
        return new ReviewResult(Outcome.REJECTED, null, message, httpStatus);
    }
}
