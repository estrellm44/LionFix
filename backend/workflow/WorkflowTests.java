package workflow;

import static workflow.IssueStatus.ASSIGNED;
import static workflow.IssueStatus.CLOSED;
import static workflow.IssueStatus.IN_PROGRESS;
import static workflow.IssueStatus.PENDING;
import static workflow.IssueStatus.RESOLVED;
import static workflow.IssueStatus.SUBMITTED;

import java.util.List;

/**
 * Dependency-free tests: run the main method (or the Run button in VS Code).
 * It prints each result and exits with code 1 if anything fails.
 * Covers spec test cases T-11, T-12, T-13 and T-14.
 */
public final class WorkflowTests {

    private static int passed = 0;
    private static int failed = 0;

    private static final Actor STAFF_ASSIGNEE = new Actor(1, Role.STAFF);
    private static final Actor OTHER_STAFF = new Actor(2, Role.STAFF);
    private static final Actor ADMIN = new Actor(10, Role.ADMINISTRATOR);
    private static final Actor STUDENT = new Actor(20, Role.STUDENT);
    private static final Long ASSIGNEE_ID = 1L;

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("PASS  " + name);
        } else {
            failed++;
            System.out.println("FAIL  " + name);
        }
    }

    private static void expectThrows(String name, Runnable action) {
        try {
            action.run();
            check(name, false);
        } catch (IllegalArgumentException | NullPointerException expected) {
            check(name, true);
        }
    }

    private static TransitionResult run(
            IssueStatus from, IssueStatus to, Actor actor, Long assignee) {
        return StatusWorkflow.check(from, to, actor, assignee);
    }

    public static void main(String[] args) {

        // T-11: the assigned staff member starts work.
        TransitionResult start = run(ASSIGNED, IN_PROGRESS, STAFF_ASSIGNEE, ASSIGNEE_ID);
        check("T-11 assignee: Assigned -> In Progress is allowed", start.allowed());
        check("T-11 allowed change returns 200", start.httpStatus() == 200);

        // T-12: skipping steps is rejected with the allowed statuses.
        TransitionResult skip = run(ASSIGNED, CLOSED, STAFF_ASSIGNEE, ASSIGNEE_ID);
        check("T-12 Assigned -> Closed is an invalid transition",
                skip.outcome() == TransitionResult.Outcome.INVALID_TRANSITION);
        check("T-12 invalid transition returns 409", skip.httpStatus() == 409);
        check("T-12 the allowed statuses are listed",
                skip.allowedNext().equals(List.of(IN_PROGRESS)));

        // T-13: another staff member cannot update the report.
        TransitionResult other = run(ASSIGNED, IN_PROGRESS, OTHER_STAFF, ASSIGNEE_ID);
        check("T-13 staff who is not the assignee is forbidden",
                other.outcome() == TransitionResult.Outcome.FORBIDDEN);
        check("T-13 forbidden returns 403", other.httpStatus() == 403);
        check("T-13 forbidden result shows no allowed statuses",
                other.allowedNext().isEmpty());
        check("staff cannot update a report with no assignee",
                run(PENDING, ASSIGNED, STAFF_ASSIGNEE, null).httpStatus() == 403);
        check("permission is checked before the transition (no rule leak)",
                run(ASSIGNED, CLOSED, OTHER_STAFF, ASSIGNEE_ID).httpStatus() == 403);

        // T-14: staff resolve, the administrator closes.
        check("T-14 assignee: In Progress -> Resolved is allowed",
                run(IN_PROGRESS, RESOLVED, STAFF_ASSIGNEE, ASSIGNEE_ID).allowed());
        check("T-14 administrator: Resolved -> Closed is allowed",
                run(RESOLVED, CLOSED, ADMIN, ASSIGNEE_ID).allowed());
        check("staff cannot close a report",
                run(RESOLVED, CLOSED, STAFF_ASSIGNEE, ASSIGNEE_ID).httpStatus() == 403);

        // Return for more work (the administrator's second choice on a resolved report).
        check("administrator can return a resolved report to In Progress",
                run(RESOLVED, IN_PROGRESS, ADMIN, ASSIGNEE_ID).allowed());
        check("staff cannot send a resolved report back",
                run(RESOLVED, IN_PROGRESS, STAFF_ASSIGNEE, ASSIGNEE_ID).httpStatus() == 403);

        // Administrator routing steps.
        check("administrator: Submitted -> Assigned",
                run(SUBMITTED, ASSIGNED, ADMIN, null).allowed());
        check("administrator: Submitted -> Pending (keep pending)",
                run(SUBMITTED, PENDING, ADMIN, null).allowed());
        check("administrator: Pending -> Assigned",
                run(PENDING, ASSIGNED, ADMIN, null).allowed());
        check("administrator cannot do staff work (Assigned -> In Progress)",
                run(ASSIGNED, IN_PROGRESS, ADMIN, ASSIGNEE_ID).httpStatus() == 403);
        check("administrator cannot skip steps (Submitted -> In Progress)",
                run(SUBMITTED, IN_PROGRESS, ADMIN, null).httpStatus() == 409);

        // Edge cases.
        check("students can never change a status",
                run(SUBMITTED, ASSIGNED, STUDENT, null).httpStatus() == 403
                        && run(RESOLVED, CLOSED, STUDENT, null).httpStatus() == 403);
        check("changing to the same status is invalid",
                run(ASSIGNED, ASSIGNED, STAFF_ASSIGNEE, ASSIGNEE_ID).httpStatus() == 409);
        check("a closed report cannot change",
                StatusWorkflow.allowedNext(CLOSED, ADMIN, ASSIGNEE_ID).isEmpty()
                        && run(CLOSED, IN_PROGRESS, ADMIN, ASSIGNEE_ID).httpStatus() == 409);

        // allowedNext (used to fill status dropdowns and buttons).
        check("allowedNext: staff on Assigned -> [In Progress]",
                StatusWorkflow.allowedNext(ASSIGNED, STAFF_ASSIGNEE, ASSIGNEE_ID)
                        .equals(List.of(IN_PROGRESS)));
        check("allowedNext: administrator on Resolved -> [In Progress, Closed]",
                StatusWorkflow.allowedNext(RESOLVED, ADMIN, ASSIGNEE_ID)
                        .equals(List.of(IN_PROGRESS, CLOSED)));
        check("allowedNext: staff on Resolved -> nothing",
                StatusWorkflow.allowedNext(RESOLVED, STAFF_ASSIGNEE, ASSIGNEE_ID).isEmpty());

        // Text conversion (database values and spec wording).
        check("fromText accepts 'In Progress', 'IN_PROGRESS' and 'in progress'",
                IssueStatus.fromText("In Progress") == IN_PROGRESS
                        && IssueStatus.fromText("IN_PROGRESS") == IN_PROGRESS
                        && IssueStatus.fromText("in progress") == IN_PROGRESS);
        check("displayName matches the database value",
                IN_PROGRESS.displayName().equals("In Progress"));
        check("Role.fromText accepts the database value",
                Role.fromText("Administrator") == Role.ADMINISTRATOR);
        expectThrows("unknown status is rejected", () -> IssueStatus.fromText("Done"));
        expectThrows("null current status is rejected",
                () -> StatusWorkflow.check(null, ASSIGNED, ADMIN, null));
        expectThrows("null actor is rejected",
                () -> StatusWorkflow.check(ASSIGNED, IN_PROGRESS, null, null));

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
