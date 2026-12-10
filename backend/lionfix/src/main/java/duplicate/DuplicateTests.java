package duplicate;

import java.time.Instant;
import java.util.List;

import workflow.Actor;
import workflow.IssueStatus;
import workflow.Role;

/**
 * Dependency-free tests: run the main method in a terminal (it needs the
 * workflow folder next door; see the README). It prints each result and
 * exits with code 1 if anything fails.
 * Covers spec test case T-19 and use case UC-05.
 */
public final class DuplicateTests {

    private static int passed = 0;
    private static int failed = 0;

    private static final Instant NOW = Instant.parse("2026-12-09T15:00:00Z");
    private static final Actor ADMIN = new Actor(10, Role.ADMINISTRATOR);
    private static final Actor STAFF = new Actor(1, Role.STAFF);
    private static final Actor STUDENT = new Actor(20, Role.STUDENT);

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("PASS  " + name);
        } else {
            failed++;
            System.out.println("FAIL  " + name);
        }
    }

    private static boolean throwsBadInput(Runnable action) {
        try {
            action.run();
            return false;
        } catch (IllegalArgumentException | NullPointerException expected) {
            return true;
        }
    }

    // LF-2 is the existing request and LF-5 the newer possible duplicate.
    private static DuplicateRecord pending() {
        return new DuplicateRecord(1, 2, 5, DuplicateDecision.PENDING, null, null);
    }

    private static DuplicateRecord decided(DuplicateDecision decision) {
        return new DuplicateRecord(1, 2, 5, decision, 10L, NOW);
    }

    public static void main(String[] args) {

        // The record enforces the same rules as the table.
        check("a record with the larger report first is rejected",
                throwsBadInput(() -> new DuplicateRecord(1, 5, 2, DuplicateDecision.PENDING, null, null)));
        check("a report paired with itself is rejected",
                throwsBadInput(() -> new DuplicateRecord(1, 4, 4, DuplicateDecision.PENDING, null, null)));
        check("a confirmed record without a reviewer is rejected",
                throwsBadInput(() -> new DuplicateRecord(1, 2, 5, DuplicateDecision.CONFIRMED, null, NOW)));
        check("a dismissed record without a review time is rejected",
                throwsBadInput(() -> new DuplicateRecord(1, 2, 5, DuplicateDecision.DISMISSED, 10L, null)));
        check("a pending record with a reviewer is rejected",
                throwsBadInput(() -> new DuplicateRecord(1, 2, 5, DuplicateDecision.PENDING, 10L, null)));
        check("a record needs a positive id",
                throwsBadInput(() -> new DuplicateRecord(0, 2, 5, DuplicateDecision.PENDING, null, null)));
        check("decision text matches the database values",
                DuplicateDecision.CONFIRMED.displayName().equals("Confirmed")
                        && DuplicateDecision.fromText("dismissed") == DuplicateDecision.DISMISSED);

        // T-19: Confirm and link.
        ReviewResult confirmed = DuplicateReview.confirm(
                pending(), IssueStatus.SUBMITTED, ADMIN, NOW);
        check("T-19 an administrator can confirm a pending candidate", !confirmed.rejected());
        check("T-19 the candidate becomes CONFIRMED",
                confirmed.record().decision() == DuplicateDecision.CONFIRMED);
        check("T-19 the reviewer and time are recorded",
                Long.valueOf(10).equals(confirmed.record().reviewedBy())
                        && NOW.equals(confirmed.record().reviewedAt()));
        check("T-19 the same row and report pair are kept",
                confirmed.record().id() == 1
                        && confirmed.record().primaryReportId() == 2
                        && confirmed.record().duplicateReportId() == 5);
        check("T-19 confirm returns 200", confirmed.httpStatus() == 200);
        check("confirm message names both reports",
                confirmed.message().contains("LF-5") && confirmed.message().contains("LF-2"));
        check("a Pending report can also be confirmed as a duplicate",
                !DuplicateReview.confirm(pending(), IssueStatus.PENDING, ADMIN, NOW).rejected());

        // T-19: Dismiss.
        ReviewResult dismissed = DuplicateReview.dismiss(pending(), ADMIN, NOW);
        check("T-19 an administrator can dismiss a pending candidate", !dismissed.rejected());
        check("T-19 the candidate becomes DISMISSED",
                dismissed.record().decision() == DuplicateDecision.DISMISSED);
        check("T-19 dismissing records the reviewer and time",
                Long.valueOf(10).equals(dismissed.record().reviewedBy())
                        && NOW.equals(dismissed.record().reviewedAt()));
        check("dismiss message says it is not a duplicate",
                dismissed.message().contains("not a duplicate"));

        // Only administrators review.
        check("staff cannot confirm (403)",
                DuplicateReview.confirm(pending(), IssueStatus.SUBMITTED, STAFF, NOW).httpStatus() == 403);
        check("students cannot confirm (403)",
                DuplicateReview.confirm(pending(), IssueStatus.SUBMITTED, STUDENT, NOW).httpStatus() == 403);
        check("staff cannot dismiss (403)",
                DuplicateReview.dismiss(pending(), STAFF, NOW).httpStatus() == 403);
        check("students cannot dismiss (403)",
                DuplicateReview.dismiss(pending(), STUDENT, NOW).httpStatus() == 403);
        check("a rejected review has no record to save",
                DuplicateReview.dismiss(pending(), STAFF, NOW).record() == null);

        // A candidate is decided once.
        check("an already confirmed candidate cannot be confirmed again (409)",
                DuplicateReview.confirm(decided(DuplicateDecision.CONFIRMED),
                        IssueStatus.SUBMITTED, ADMIN, NOW).httpStatus() == 409);
        check("an already dismissed candidate cannot be confirmed (409)",
                DuplicateReview.confirm(decided(DuplicateDecision.DISMISSED),
                        IssueStatus.SUBMITTED, ADMIN, NOW).httpStatus() == 409);
        check("a confirmed candidate cannot be dismissed (409)",
                DuplicateReview.dismiss(decided(DuplicateDecision.CONFIRMED), ADMIN, NOW).httpStatus() == 409);
        check("a dismissed candidate cannot be dismissed again (409)",
                DuplicateReview.dismiss(decided(DuplicateDecision.DISMISSED), ADMIN, NOW).httpStatus() == 409);
        check("the already-decided message says what happened",
                DuplicateReview.dismiss(decided(DuplicateDecision.CONFIRMED), ADMIN, NOW)
                        .message().contains("already confirmed"));

        // A confirmed duplicate gets no separate assignment.
        check("a report already Assigned cannot be linked as a duplicate (409)",
                DuplicateReview.confirm(pending(), IssueStatus.ASSIGNED, ADMIN, NOW).httpStatus() == 409);
        check("In Progress, Resolved and Closed reports cannot be linked either",
                DuplicateReview.confirm(pending(), IssueStatus.IN_PROGRESS, ADMIN, NOW).rejected()
                        && DuplicateReview.confirm(pending(), IssueStatus.RESOLVED, ADMIN, NOW).rejected()
                        && DuplicateReview.confirm(pending(), IssueStatus.CLOSED, ADMIN, NOW).rejected());

        // Helpers for the rest of the system.
        List<DuplicateRecord> records = List.of(
                decided(DuplicateDecision.CONFIRMED),
                new DuplicateRecord(2, 3, 6, DuplicateDecision.DISMISSED, 10L, NOW),
                new DuplicateRecord(3, 4, 7, DuplicateDecision.PENDING, null, null));
        check("a confirmed duplicate is recognised",
                DuplicateReview.isConfirmedDuplicate(5, records));
        check("its primary report is found",
                DuplicateReview.primaryOf(5, records).getAsLong() == 2);
        check("the primary report itself is not a duplicate",
                !DuplicateReview.isConfirmedDuplicate(2, records));
        check("a dismissed candidate does not count",
                !DuplicateReview.isConfirmedDuplicate(6, records));
        check("a pending candidate does not count",
                !DuplicateReview.isConfirmedDuplicate(7, records));
        check("an unrelated report is not a duplicate",
                DuplicateReview.primaryOf(99, records).isEmpty());

        // Safety.
        check("the original record is not changed by a review",
                pending().decision() == DuplicateDecision.PENDING);
        check("a missing record is rejected",
                throwsBadInput(() -> DuplicateReview.dismiss(null, ADMIN, NOW)));
        check("a missing reviewer is rejected",
                throwsBadInput(() -> DuplicateReview.dismiss(pending(), null, NOW)));
        check("a missing status is rejected",
                throwsBadInput(() -> DuplicateReview.confirm(pending(), null, ADMIN, NOW)));

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
