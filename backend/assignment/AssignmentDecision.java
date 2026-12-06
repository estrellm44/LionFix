package assignment;

import workflow.IssueStatus;

/**
 * The outcome of an assignment request. The rules only decide: the caller
 * saves the new status and assignee when the outcome is ASSIGNED or PENDING.
 *
 * @param newStatus  ASSIGNED or PENDING, or null if the request was rejected
 * @param assigneeId the chosen staff member's user ID, or null if nobody is assigned
 * @param message    text to show the administrator; for PENDING it is the warning
 */
public record AssignmentDecision(
        Outcome outcome,
        IssueStatus newStatus,
        Long assigneeId,
        String message,
        int httpStatus) {

    public enum Outcome {
        /** A staff member was assigned; the report becomes Assigned. */
        ASSIGNED,
        /** No staff available (or kept on purpose); the report stays Pending. */
        PENDING,
        /** The request was not valid; nothing should change. */
        REJECTED
    }

    public boolean rejected() {
        return outcome == Outcome.REJECTED;
    }

    static AssignmentDecision assigned(long staffUserId, String message) {
        return new AssignmentDecision(
                Outcome.ASSIGNED, IssueStatus.ASSIGNED, staffUserId, message, 200);
    }

    static AssignmentDecision pending(String message) {
        return new AssignmentDecision(
                Outcome.PENDING, IssueStatus.PENDING, null, message, 200);
    }

    static AssignmentDecision rejected(String message, int httpStatus) {
        return new AssignmentDecision(Outcome.REJECTED, null, null, message, httpStatus);
    }
}
