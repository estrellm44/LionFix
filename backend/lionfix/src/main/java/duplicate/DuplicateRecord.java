package duplicate;

import java.time.Instant;
import java.util.Objects;

/**
 * One row of the duplicate_candidates table, with the same checks the table
 * makes, so an invalid row cannot be built.
 *
 * Which report is which: the table stores the smaller report ID first, and a
 * new request always has the larger ID, so the smaller one is the existing
 * (primary) request and the larger one is the possible duplicate.
 *
 * @param primaryReportId   issue_report_id: the existing request
 * @param duplicateReportId candidate_report_id: the newer request that may duplicate it
 * @param reviewedBy        the administrator's user ID; null while Pending
 * @param reviewedAt        when the decision was made; null while Pending
 */
public record DuplicateRecord(
        long id,
        long primaryReportId,
        long duplicateReportId,
        DuplicateDecision decision,
        Long reviewedBy,
        Instant reviewedAt) {

    public DuplicateRecord {
        if (id <= 0) {
            throw new IllegalArgumentException("id must be positive");
        }
        // CHECK (issue_report_id < candidate_report_id): smaller first, never itself.
        if (primaryReportId >= duplicateReportId) {
            throw new IllegalArgumentException(
                    "primaryReportId must be smaller than duplicateReportId");
        }
        Objects.requireNonNull(decision, "decision must not be null");

        // The table's CHECK: reviewed decisions need a reviewer and a time,
        // and Pending ones must have neither.
        boolean reviewed = decision != DuplicateDecision.PENDING;
        if (reviewed && (reviewedBy == null || reviewedAt == null)) {
            throw new IllegalArgumentException(
                    "A confirmed or dismissed candidate needs a reviewer and a review time");
        }
        if (!reviewed && (reviewedBy != null || reviewedAt != null)) {
            throw new IllegalArgumentException(
                    "A pending candidate cannot have a reviewer or review time");
        }
    }

    public boolean pending() {
        return decision == DuplicateDecision.PENDING;
    }
}
