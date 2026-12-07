package notification;

import java.util.ArrayList;
import java.util.List;

import workflow.IssueStatus;

/**
 * Dependency-free tests: run the main method in a terminal (it needs the
 * workflow folder's IssueStatus.java; see the README). It prints each result
 * and exits with code 1 if anything fails.
 * Covers spec test cases T-01, T-08, T-09 and T-11.
 */
public final class NotificationTests {

    private static int passed = 0;
    private static int failed = 0;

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

    public static void main(String[] args) {
        final long student = 5;
        final long staff = 7;
        final long report = 12;

        // T-01: the student is told their report was submitted.
        Notification submitted = NotificationMessages.reportSubmitted(student, report);
        check("T-01 goes to the student", submitted.recipientId() == student);
        check("T-01 points at the report", submitted.issueReportId() == report);
        check("T-01 type is REPORT_SUBMITTED",
                submitted.type() == NotificationType.REPORT_SUBMITTED);
        check("T-01 text names the report", submitted.body().contains("LF-12"));

        // T-09: assigning notifies the student and the staff member.
        List<Notification> assigned = NotificationMessages.reportAssigned(student, staff, report);
        check("T-09 two notifications are produced", assigned.size() == 2);
        check("T-09 the student is notified first",
                assigned.get(0).recipientId() == student
                        && assigned.get(0).body().contains("assigned to a staff member"));
        check("T-09 the staff member is notified",
                assigned.get(1).recipientId() == staff
                        && assigned.get(1).body().contains("You have been assigned"));
        check("T-09 both point at the same report",
                assigned.get(0).issueReportId() == report
                        && assigned.get(1).issueReportId() == report);
        check("T-09 both are REPORT_ASSIGNED",
                assigned.get(0).type() == NotificationType.REPORT_ASSIGNED
                        && assigned.get(1).type() == NotificationType.REPORT_ASSIGNED);

        // T-11: a status change tells the student.
        Notification started = NotificationMessages.statusChanged(
                student, report, IssueStatus.ASSIGNED, IssueStatus.IN_PROGRESS);
        check("T-11 goes to the student", started.recipientId() == student);
        check("T-11 type is STATUS_CHANGED", started.type() == NotificationType.STATUS_CHANGED);
        check("T-11 Assigned -> In Progress says work has started",
                started.body().contains("Work has started") && started.body().contains("LF-12"));

        Notification resolved = NotificationMessages.statusChanged(
                student, report, IssueStatus.IN_PROGRESS, IssueStatus.RESOLVED);
        check("In Progress -> Resolved says it awaits final review",
                resolved.body().contains("resolved")
                        && resolved.body().contains("awaiting final review"));

        Notification closed = NotificationMessages.statusChanged(
                student, report, IssueStatus.RESOLVED, IssueStatus.CLOSED);
        check("Resolved -> Closed says the report is closed",
                closed.body().contains("has been closed"));

        Notification returned = NotificationMessages.statusChanged(
                student, report, IssueStatus.RESOLVED, IssueStatus.IN_PROGRESS);
        check("Resolved -> In Progress says it needs more work",
                returned.body().contains("needs more work"));
        check("returned wording differs from the first start of work",
                !returned.body().equals(started.body()));

        Notification other = NotificationMessages.statusChanged(
                student, report, IssueStatus.SUBMITTED, IssueStatus.PENDING);
        check("any other change uses the status name",
                other.body().contains("is now Pending"));

        check("a change to the same status is rejected",
                throwsBadInput(() -> NotificationMessages.statusChanged(
                        student, report, IssueStatus.ASSIGNED, IssueStatus.ASSIGNED)));
        check("a missing status is rejected",
                throwsBadInput(() -> NotificationMessages.statusChanged(
                        student, report, null, IssueStatus.CLOSED)));

        // Information request and reply.
        Notification asked = NotificationMessages.infoRequested(student, report);
        check("staff question goes to the student",
                asked.recipientId() == student
                        && asked.type() == NotificationType.INFO_REQUESTED);
        check("staff question says more information was requested",
                asked.body().contains("requested more information"));

        // T-08: the student's reply goes to the staff member.
        Notification reply = NotificationMessages.replyReceived(staff, report);
        check("T-08 goes to the assigned staff member", reply.recipientId() == staff);
        check("T-08 type is REPLY_RECEIVED", reply.type() == NotificationType.REPLY_RECEIVED);
        check("T-08 text names the report", reply.body().contains("LF-12"));

        // Every message is usable.
        List<Notification> all = new ArrayList<>(List.of(
                submitted, started, resolved, closed, returned, other, asked, reply));
        all.addAll(assigned);
        for (IssueStatus from : IssueStatus.values()) {
            for (IssueStatus to : IssueStatus.values()) {
                if (from != to) {
                    all.add(NotificationMessages.statusChanged(student, report, from, to));
                }
            }
        }
        check("every message has text and names its report",
                all.stream().allMatch(n -> !n.body().isBlank() && n.body().contains("LF-12")));
        check("every status change type is STATUS_CHANGED and goes to the student",
                all.stream().filter(n -> n.type() == NotificationType.STATUS_CHANGED)
                        .allMatch(n -> n.recipientId() == student));
        check("a report label looks like the pages show it",
                NotificationMessages.reportLabel(1).equals("LF-1"));

        // Bad input.
        check("a recipient ID of 0 is rejected",
                throwsBadInput(() -> NotificationMessages.reportSubmitted(0, report)));
        check("a negative report ID is rejected",
                throwsBadInput(() -> NotificationMessages.replyReceived(staff, -3)));
        check("a blank body is rejected",
                throwsBadInput(() -> new Notification(
                        student, report, NotificationType.STATUS_CHANGED, "   ")));
        check("a missing type is rejected",
                throwsBadInput(() -> new Notification(student, report, null, "Hello")));

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
