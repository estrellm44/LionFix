package assignment;

import java.util.List;
import java.util.Set;

import workflow.IssueStatus;

/**
 * Dependency-free tests: run the main method (or the Run button in VS Code).
 * It prints each result and exits with code 1 if anything fails.
 * Covers spec test cases T-09, T-10 and T-28.
 */
public final class AssignmentTests {

    private static int passed = 0;
    private static int failed = 0;

    // The same sample staff the administrator page uses, plus a few extra cases.
    private static final List<StaffMember> STAFF = List.of(
            new StaffMember(1, "Jordan Lee", "Facilities", true, true),
            new StaffMember(2, "Casey Smith", "Technology", true, true),
            new StaffMember(3, "Morgan Davis", "Campus Safety", false, true),
            new StaffMember(4, "Alex Rivera", "Facilities", true, true),
            new StaffMember(5, "Sam Patel", "Facilities", false, true),
            new StaffMember(6, "Robin Cho", "Facilities", true, false));

    private static final AssignmentRules RULES = new AssignmentRules(
            Set.of("Facilities", "Technology", "Campus Safety"));

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("PASS  " + name);
        } else {
            failed++;
            System.out.println("FAIL  " + name);
        }
    }

    private static List<Long> ids(List<StaffMember> staff) {
        return staff.stream().map(StaffMember::userId).toList();
    }

    public static void main(String[] args) {

        // T-09: a department with an available staff member.
        AssignmentDecision assigned = RULES.assign(IssueStatus.SUBMITTED, "Technology", 2L, STAFF);
        check("T-09 assigns the chosen available staff member",
                assigned.outcome() == AssignmentDecision.Outcome.ASSIGNED);
        check("T-09 the new status is Assigned", assigned.newStatus() == IssueStatus.ASSIGNED);
        check("T-09 the assignee is recorded", Long.valueOf(2).equals(assigned.assigneeId()));
        check("T-09 returns 200", assigned.httpStatus() == 200);
        check("assigned message names the person and department",
                assigned.message().contains("Casey Smith")
                        && assigned.message().contains("Technology"));

        // T-28: the correct person is saved when a department has several.
        AssignmentDecision second = RULES.assign(IssueStatus.PENDING, "Facilities", 4L, STAFF);
        check("T-28 the chosen person is the one assigned (not just the first)",
                second.outcome() == AssignmentDecision.Outcome.ASSIGNED
                        && Long.valueOf(4).equals(second.assigneeId()));
        check("a Pending report can be assigned", !second.rejected());

        // T-10: nobody available in the department.
        AssignmentDecision none = RULES.assign(IssueStatus.SUBMITTED, "Campus Safety", null, STAFF);
        check("T-10 no available staff keeps the report pending",
                none.outcome() == AssignmentDecision.Outcome.PENDING);
        check("T-10 the new status is Pending", none.newStatus() == IssueStatus.PENDING);
        check("T-10 nobody is assigned", none.assigneeId() == null);
        check("T-10 returns 200 with a warning message",
                none.httpStatus() == 200 && none.message().contains("No staff are available"));
        check("T-10 the warning suggests choosing another department",
                none.message().contains("another department"));
        check("T-10 still pending even if the chosen person is unavailable",
                RULES.assign(IssueStatus.SUBMITTED, "Campus Safety", 3L, STAFF).outcome()
                        == AssignmentDecision.Outcome.PENDING);

        // Who counts as available.
        check("findAvailableStaff keeps only available, active staff in the department",
                ids(RULES.findAvailableStaff("Facilities", STAFF)).equals(List.of(4L, 1L)));
        check("findAvailableStaff is sorted by name (Alex before Jordan)",
                RULES.findAvailableStaff("Facilities", STAFF).get(0).name().equals("Alex Rivera"));
        check("an unavailable person is not offered",
                !ids(RULES.findAvailableStaff("Facilities", STAFF)).contains(5L));
        check("an inactive account is not offered",
                !ids(RULES.findAvailableStaff("Facilities", STAFF)).contains(6L));
        check("department matching ignores case and punctuation",
                ids(RULES.findAvailableStaff("technology", STAFF)).equals(List.of(2L))
                        && RULES.assign(IssueStatus.SUBMITTED, "campus-safety", null, STAFF).outcome()
                        == AssignmentDecision.Outcome.PENDING);
        check("unknown department has no available staff",
                RULES.findAvailableStaff("Library", STAFF).isEmpty());

        // Bad selections are rejected and nothing changes.
        AssignmentDecision unavailable = RULES.assign(IssueStatus.SUBMITTED, "Facilities", 5L, STAFF);
        check("choosing an unavailable person is rejected (400)",
                unavailable.rejected() && unavailable.httpStatus() == 400
                        && unavailable.newStatus() == null && unavailable.assigneeId() == null);
        check("choosing an inactive person is rejected",
                RULES.assign(IssueStatus.SUBMITTED, "Facilities", 6L, STAFF).rejected());
        check("choosing someone from another department is rejected",
                RULES.assign(IssueStatus.SUBMITTED, "Facilities", 2L, STAFF).rejected());
        check("choosing a staff ID that does not exist is rejected",
                RULES.assign(IssueStatus.SUBMITTED, "Facilities", 99L, STAFF).rejected());
        AssignmentDecision noPick = RULES.assign(IssueStatus.SUBMITTED, "Facilities", null, STAFF);
        check("available staff exist but none was chosen: rejected",
                noPick.rejected() && noPick.message().contains("Select a staff member"));
        check("a blank department is rejected",
                RULES.assign(IssueStatus.SUBMITTED, "  ", 1L, STAFF).rejected()
                        && RULES.assign(IssueStatus.SUBMITTED, null, 1L, STAFF).httpStatus() == 400);
        check("an unknown department is rejected",
                RULES.assign(IssueStatus.SUBMITTED, "Library", 1L, STAFF).rejected());

        // Only Submitted or Pending reports can be assigned (UC-03 precondition).
        check("an Assigned report cannot be assigned again (409)",
                RULES.assign(IssueStatus.ASSIGNED, "Facilities", 1L, STAFF).httpStatus() == 409);
        check("In Progress, Resolved and Closed reports are rejected too",
                RULES.assign(IssueStatus.IN_PROGRESS, "Facilities", 1L, STAFF).rejected()
                        && RULES.assign(IssueStatus.RESOLVED, "Facilities", 1L, STAFF).rejected()
                        && RULES.assign(IssueStatus.CLOSED, "Facilities", 1L, STAFF).rejected());
        check("a Submitted report can be assigned",
                !RULES.assign(IssueStatus.SUBMITTED, "Facilities", 1L, STAFF).rejected());

        // Keep pending.
        check("keep pending on a Submitted report",
                RULES.keepPending(IssueStatus.SUBMITTED).outcome() == AssignmentDecision.Outcome.PENDING
                        && RULES.keepPending(IssueStatus.SUBMITTED).newStatus() == IssueStatus.PENDING);
        check("keep pending on a Pending report",
                !RULES.keepPending(IssueStatus.PENDING).rejected());
        check("keep pending on an Assigned report is rejected (409)",
                RULES.keepPending(IssueStatus.ASSIGNED).httpStatus() == 409);

        // Safety.
        check("the staff list is not changed",
                STAFF.size() == 6 && STAFF.get(0).userId() == 1);
        check("withDefaults knows the three departments",
                AssignmentRules.withDefaults().assign(IssueStatus.SUBMITTED, "Technology", 2L, STAFF).outcome()
                        == AssignmentDecision.Outcome.ASSIGNED);
        check("StaffMember trims names and departments",
                new StaffMember(9, "  Pat  ", " Facilities ", true, true).name().equals("Pat"));

        boolean threw = false;
        try {
            RULES.assign(IssueStatus.SUBMITTED, "Facilities", 1L, null);
        } catch (NullPointerException expected) {
            threw = true;
        }
        check("a missing staff list is rejected", threw);

        threw = false;
        try {
            RULES.assign(null, "Facilities", 1L, STAFF);
        } catch (NullPointerException expected) {
            threw = true;
        }
        check("a missing status is rejected", threw);

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
