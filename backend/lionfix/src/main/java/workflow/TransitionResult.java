package workflow;

import java.util.List;

/**
 * The answer to "may this user make this status change?".
 *
 * @param allowedNext when the change is an invalid transition, the statuses
 *                    this user could choose instead (spec UC-04 A1: the system
 *                    "shows the allowed statuses"); empty otherwise
 */
public record TransitionResult(Outcome outcome, String message, List<IssueStatus> allowedNext) {

    public enum Outcome {
        /** The change may go ahead. */
        ALLOWED,
        /** The status change itself is not a valid step. */
        INVALID_TRANSITION,
        /** This user is not permitted to make the change. */
        FORBIDDEN
    }

    public TransitionResult {
        allowedNext = List.copyOf(allowedNext);
    }

    public boolean allowed() {
        return outcome == Outcome.ALLOWED;
    }

    /** The REST status code from the spec: 200, 409 or 403. */
    public int httpStatus() {
        return switch (outcome) {
            case ALLOWED -> 200;
            case INVALID_TRANSITION -> 409;
            case FORBIDDEN -> 403;
        };
    }
}
