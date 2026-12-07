package triage;

/**
 * A possible duplicate pair, shaped like a duplicate_candidates row: the
 * smaller report ID always comes first, and a report is never paired with
 * itself. New candidates start as Pending; only an administrator confirms
 * or dismisses them (spec R-6).
 *
 * @param similarity text similarity between 0 and 1 (0.86 shows as 86%)
 */
public record DuplicateCandidate(long issueReportId, long candidateReportId, double similarity) {

    public DuplicateCandidate {
        if (issueReportId >= candidateReportId) {
            throw new IllegalArgumentException(
                    "issueReportId must be smaller than candidateReportId");
        }
        if (similarity < 0.0 || similarity > 1.0) {
            throw new IllegalArgumentException("similarity must be between 0 and 1");
        }
    }

    /** Build a pair from two report IDs in either order. */
    public static DuplicateCandidate between(long firstId, long secondId, double similarity) {
        return new DuplicateCandidate(
                Math.min(firstId, secondId), Math.max(firstId, secondId), similarity);
    }
}
