package assignment;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import workflow.IssueStatus;

/**
 * The rules for assigning a report to a staff member (spec UC-03, alternative
 * flow A1, tests T-09, T-10 and T-28). They match what the administrator page
 * already does, so the server and the page agree.
 *
 * Only staff who are in the chosen department, available, and active can
 * receive a report. If nobody qualifies, the report stays Pending with a
 * warning, and the administrator may choose another department.
 *
 * The code only decides. It does not save anything, and it does not send
 * notifications (the caller does both when the decision is not rejected).
 */
public final class AssignmentRules {

    private final Set<String> departments;

    /** @param departments the names in the departments table */
    public AssignmentRules(Set<String> departments) {
        this.departments = new HashSet<>();
        for (String name : departments) {
            this.departments.add(key(name));
        }
    }

    /** The three departments from schema.sql and seed.sql. */
    public static AssignmentRules withDefaults() {
        return new AssignmentRules(Set.of("Facilities", "Technology", "Campus Safety"));
    }

    /**
     * Staff who can take a report from this department right now, sorted by
     * name. This fills the staff dropdown and is the spec's
     * UserService.findAvailableStaff.
     */
    public List<StaffMember> findAvailableStaff(String department, List<StaffMember> allStaff) {
        Objects.requireNonNull(allStaff, "allStaff must not be null");

        String wanted = key(department == null ? "" : department);
        List<StaffMember> result = new ArrayList<>();
        for (StaffMember staff : allStaff) {
            if (staff != null && staff.active() && staff.available()
                    && key(staff.department()).equals(wanted)) {
                result.add(staff);
            }
        }
        result.sort(Comparator
                .comparing((StaffMember staff) -> staff.name().toLowerCase(Locale.ROOT))
                .thenComparingLong(StaffMember::userId));
        return result;
    }

    /**
     * Decide the result of "Assign staff" for one report.
     *
     * @param reportStatus the report's current status; must be SUBMITTED or PENDING
     * @param department   the department the administrator chose
     * @param staffUserId  the staff member the administrator chose, or null
     * @param allStaff     all staff accounts
     */
    public AssignmentDecision assign(
            IssueStatus reportStatus, String department, Long staffUserId, List<StaffMember> allStaff) {

        Objects.requireNonNull(reportStatus, "reportStatus must not be null");
        Objects.requireNonNull(allStaff, "allStaff must not be null");

        if (!canBeAssigned(reportStatus)) {
            return statusConflict(reportStatus);
        }

        String chosenDepartment = department == null ? "" : department.trim();
        if (chosenDepartment.isEmpty()) {
            return AssignmentDecision.rejected("Select a department.", 400);
        }
        if (!departments.contains(key(chosenDepartment))) {
            return AssignmentDecision.rejected("Choose a valid department.", 400);
        }

        List<StaffMember> available = findAvailableStaff(chosenDepartment, allStaff);

        // Spec A1 / T-10: nobody can take it, so it stays pending.
        if (available.isEmpty()) {
            return AssignmentDecision.pending("No staff are available in "
                    + chosenDepartment + ". The report stays pending. "
                    + "You can choose another department.");
        }

        if (staffUserId == null) {
            return AssignmentDecision.rejected("Select a staff member.", 400);
        }

        // The chosen person must be one of the available staff in this
        // department; this also catches someone who became unavailable
        // after the page was loaded.
        for (StaffMember staff : available) {
            if (staff.userId() == staffUserId) {
                return AssignmentDecision.assigned(staff.userId(),
                        "Assigned to " + staff.name() + " (" + staff.department() + ").");
            }
        }
        return AssignmentDecision.rejected(
                "Select an available staff member in " + chosenDepartment + ".", 400);
    }

    /**
     * Decide the result of "Keep pending", which saves the review without
     * choosing a staff member.
     */
    public AssignmentDecision keepPending(IssueStatus reportStatus) {
        Objects.requireNonNull(reportStatus, "reportStatus must not be null");

        if (!canBeAssigned(reportStatus)) {
            return statusConflict(reportStatus);
        }
        return AssignmentDecision.pending("The report is pending staff assignment.");
    }

    // Spec UC-03 precondition: only Submitted or Pending reports are handled here.
    private static boolean canBeAssigned(IssueStatus status) {
        return status == IssueStatus.SUBMITTED || status == IssueStatus.PENDING;
    }

    private static AssignmentDecision statusConflict(IssueStatus status) {
        return AssignmentDecision.rejected(
                "Only submitted or pending reports can be assigned (this report is "
                        + status.displayName() + ").", 409);
    }

    // "Campus Safety", "campus safety" and "Campus-Safety" all become "campus safety".
    private static String key(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }
}
