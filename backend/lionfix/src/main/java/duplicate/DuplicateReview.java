package duplicate;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.OptionalLong;

import workflow.Actor;
import workflow.IssueStatus;
import workflow.Role;

/**
 * The rules for reviewing a possible duplicate (spec UC-05, requirement R-6,
 * test T-19). The classifier only suggests candidates; nothing is linked
 * until an administrator chooses Confirm and link, or Not a duplicate.
 *
 * The code only decides. It does not save anything: when the result is
 * UPDATED, the caller saves the returned record.
 *
 * A confirmed duplicate is kept for audit, gets no separate assignment, and
 * its status follows the primary request (UC-05 postconditions). The helper
 * methods at the bottom tell the rest of the system when that applies.
 */
public final class DuplicateReview {

    private DuplicateReview() {
    }

    /**
     * "Confirm and link": mark the candidate CONFIRMED.
     *
     * @param duplicateStatus the current status of the possible duplicate; it
     *                        must still be Submitted or Pending, because a
     *                        confirmed duplicate receives no separate assignment
     */
    public static ReviewResult confirm(
            DuplicateRecord record, IssueStatus duplicateStatus, Actor reviewer, Instant now) {

        Objects.requireNonNull(record, "record must not be null");
        Objects.requireNonNull(duplicateStatus, "duplicateStatus must not be null");
        Objects.requireNonNull(reviewer, "reviewer must not be null");
        Objects.requireNonNull(now, "now must not be null");

        ReviewResult problem = checkReviewer(record, reviewer);
        if (problem != null) {
            return problem;
        }

        if (duplicateStatus != IssueStatus.SUBMITTED && duplicateStatus != IssueStatus.PENDING) {
            return ReviewResult.rejected(label(record.duplicateReportId())
                    + " is already " + duplicateStatus.displayName()
                    + ", so it cannot be linked as a duplicate.", 409);
        }

        DuplicateRecord confirmed = decided(record, DuplicateDecision.CONFIRMED, reviewer, now);
        return ReviewResult.updated(confirmed, label(record.duplicateReportId())
                + " is linked to " + label(record.primaryReportId()) + " as a duplicate.");
    }

    /** "Not a duplicate": mark the candidate DISMISSED. */
    public static ReviewResult dismiss(DuplicateRecord record, Actor reviewer, Instant now) {

        Objects.requireNonNull(record, "record must not be null");
        Objects.requireNonNull(reviewer, "reviewer must not be null");
        Objects.requireNonNull(now, "now must not be null");

        ReviewResult problem = checkReviewer(record, reviewer);
        if (problem != null) {
            return problem;
        }

        DuplicateRecord dismissed = decided(record, DuplicateDecision.DISMISSED, reviewer, now);
        return ReviewResult.updated(dismissed, label(record.duplicateReportId())
                + " was marked as not a duplicate of " + label(record.primaryReportId()) + ".");
    }

    /**
     * True if this report has been confirmed as a duplicate of another. Such a
     * report must not be assigned to staff on its own.
     */
    public static boolean isConfirmedDuplicate(long reportId, List<DuplicateRecord> records) {
        return primaryOf(reportId, records).isPresent();
    }

    /**
     * The primary report this report was confirmed as a duplicate of, if any.
     * The duplicate's status follows the primary's, so show the primary's
     * status for it.
     */
    public static OptionalLong primaryOf(long reportId, List<DuplicateRecord> records) {
        Objects.requireNonNull(records, "records must not be null");

        for (DuplicateRecord record : records) {
            if (record != null
                    && record.decision() == DuplicateDecision.CONFIRMED
                    && record.duplicateReportId() == reportId) {
                return OptionalLong.of(record.primaryReportId());
            }
        }
        return OptionalLong.empty();
    }

    // Only administrators review, and only a Pending candidate can be decided.
    private static ReviewResult checkReviewer(DuplicateRecord record, Actor reviewer) {
        if (reviewer.role() != Role.ADMINISTRATOR) {
            return ReviewResult.rejected("Only administrators can review duplicates.", 403);
        }
        if (!record.pending()) {
            return ReviewResult.rejected("This candidate was already "
                    + record.decision().displayName().toLowerCase() + ".", 409);
        }
        return null;
    }

    private static DuplicateRecord decided(
            DuplicateRecord record, DuplicateDecision decision, Actor reviewer, Instant now) {

        return new DuplicateRecord(record.id(), record.primaryReportId(),
                record.duplicateReportId(), decision, reviewer.userId(), now);
    }

    private static String label(long reportId) {
        return "LF-" + reportId;
    }
}
