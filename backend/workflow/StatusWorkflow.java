package workflow;

import static workflow.IssueStatus.ASSIGNED;
import static workflow.IssueStatus.CLOSED;
import static workflow.IssueStatus.IN_PROGRESS;
import static workflow.IssueStatus.PENDING;
import static workflow.IssueStatus.RESOLVED;
import static workflow.IssueStatus.SUBMITTED;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The rules for changing a report's status (spec UC-04, tests T-11 to T-14).
 *
 * The code only answers whether a change is allowed. It does not save
 * anything, so the caller (Issue Service) applies the change when
 * {@link TransitionResult#allowed()} is true.
 *
 * Staff move work forward one step at a time. Only administrators assign,
 * close, or send a resolved report back for more work (spec R-2).
 */
public final class StatusWorkflow {

    // current status -> next status -> the role allowed to make that change.
    private static final Map<IssueStatus, Map<IssueStatus, Role>> RULES =
            new EnumMap<>(IssueStatus.class);

    static {
        allow(SUBMITTED, PENDING, Role.ADMINISTRATOR);     // keep pending
        allow(SUBMITTED, ASSIGNED, Role.ADMINISTRATOR);    // assign staff
        allow(PENDING, ASSIGNED, Role.ADMINISTRATOR);      // assign staff
        allow(ASSIGNED, IN_PROGRESS, Role.STAFF);          // start work
        allow(IN_PROGRESS, RESOLVED, Role.STAFF);          // resolve issue
        allow(RESOLVED, CLOSED, Role.ADMINISTRATOR);       // close report
        allow(RESOLVED, IN_PROGRESS, Role.ADMINISTRATOR);  // return for more work
    }

    private StatusWorkflow() {
    }

    private static void allow(IssueStatus from, IssueStatus to, Role role) {
        RULES.computeIfAbsent(from, key -> new EnumMap<>(IssueStatus.class)).put(to, role);
    }

    /**
     * Decide whether {@code actor} may move a report from {@code current} to
     * {@code requested}.
     *
     * @param assigneeId the user ID of the assigned staff member, or null if
     *                   the report has no assignee yet
     */
    public static TransitionResult check(
            IssueStatus current, IssueStatus requested, Actor actor, Long assigneeId) {

        Objects.requireNonNull(current, "current must not be null");
        Objects.requireNonNull(requested, "requested must not be null");
        Objects.requireNonNull(actor, "actor must not be null");

        return switch (evaluate(current, requested, actor, assigneeId)) {
            case ALLOWED -> new TransitionResult(
                    TransitionResult.Outcome.ALLOWED,
                    "Status changed from " + current.displayName()
                            + " to " + requested.displayName() + ".",
                    List.of());
            case INVALID_TRANSITION -> new TransitionResult(
                    TransitionResult.Outcome.INVALID_TRANSITION,
                    "Cannot change status from " + current.displayName()
                            + " to " + requested.displayName() + ".",
                    allowedNext(current, actor, assigneeId));
            case FORBIDDEN -> new TransitionResult(
                    TransitionResult.Outcome.FORBIDDEN,
                    forbiddenMessage(actor, assigneeId),
                    List.of());
        };
    }

    /** Every status this user could move the report to right now. */
    public static List<IssueStatus> allowedNext(
            IssueStatus current, Actor actor, Long assigneeId) {

        Objects.requireNonNull(current, "current must not be null");
        Objects.requireNonNull(actor, "actor must not be null");

        List<IssueStatus> result = new ArrayList<>();
        for (IssueStatus status : IssueStatus.values()) {
            if (evaluate(current, status, actor, assigneeId)
                    == TransitionResult.Outcome.ALLOWED) {
                result.add(status);
            }
        }
        return result;
    }

    // Permission is checked before the transition itself, so someone who may
    // not touch a report learns nothing about its status rules.
    private static TransitionResult.Outcome evaluate(
            IssueStatus current, IssueStatus requested, Actor actor, Long assigneeId) {

        if (actor.role() == Role.STUDENT) {
            return TransitionResult.Outcome.FORBIDDEN;
        }
        if (actor.role() == Role.STAFF && !isAssignee(actor, assigneeId)) {
            return TransitionResult.Outcome.FORBIDDEN;
        }

        Role required = RULES.getOrDefault(current, Map.of()).get(requested);
        if (required == null) {
            return TransitionResult.Outcome.INVALID_TRANSITION;
        }
        return required == actor.role()
                ? TransitionResult.Outcome.ALLOWED
                : TransitionResult.Outcome.FORBIDDEN;
    }

    private static boolean isAssignee(Actor actor, Long assigneeId) {
        return assigneeId != null && assigneeId == actor.userId();
    }

    private static String forbiddenMessage(Actor actor, Long assigneeId) {
        if (actor.role() == Role.STUDENT) {
            return "Students cannot change a report's status.";
        }
        if (actor.role() == Role.STAFF && !isAssignee(actor, assigneeId)) {
            return "Only the staff member assigned to this report can change its status.";
        }
        return "You do not have permission to make this change.";
    }
}
