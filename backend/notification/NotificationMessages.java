package notification;

import java.util.List;
import java.util.Objects;

import workflow.IssueStatus;

/**
 * Builds the notifications for each event in the spec (tests T-01, T-08,
 * T-09 and T-11). Each method returns the notification, or notifications,
 * for the right people; it does not save or send anything. The caller saves
 * them in the notifications table, and the bell shows them.
 *
 * Notifications appear only inside the application (spec limitation L-5).
 */
public final class NotificationMessages {

    private NotificationMessages() {
    }

    /** The report ID as users see it on the pages: LF-1, LF-12, ... */
    public static String reportLabel(long reportId) {
        return "LF-" + reportId;
    }

    /** The student is told their report was received (UC-01 step 8, T-01). */
    public static Notification reportSubmitted(long studentId, long reportId) {
        return new Notification(studentId, reportId, NotificationType.REPORT_SUBMITTED,
                "Your report " + reportLabel(reportId) + " has been submitted.");
    }

    /**
     * An administrator assigned the report: both the student and the staff
     * member are told (UC-03 step 6, T-09). The student comes first.
     */
    public static List<Notification> reportAssigned(
            long studentId, long staffId, long reportId) {

        String label = reportLabel(reportId);
        return List.of(
                new Notification(studentId, reportId, NotificationType.REPORT_ASSIGNED,
                        "Your report " + label + " has been assigned to a staff member."),
                new Notification(staffId, reportId, NotificationType.REPORT_ASSIGNED,
                        "You have been assigned report " + label + "."));
    }

    /**
     * The status changed, so the student is told (UC-04 step 5, T-11).
     * The wording depends on where the report came from and where it went.
     *
     * @throws IllegalArgumentException if the status did not actually change
     */
    public static Notification statusChanged(
            long studentId, long reportId, IssueStatus from, IssueStatus to) {

        Objects.requireNonNull(from, "from must not be null");
        Objects.requireNonNull(to, "to must not be null");
        if (from == to) {
            throw new IllegalArgumentException("The status did not change.");
        }

        String label = reportLabel(reportId);
        String body = switch (to) {
            case IN_PROGRESS -> from == IssueStatus.RESOLVED
                    ? "Your report " + label + " needs more work and is back in progress."
                    : "Work has started on your report " + label + ".";
            case RESOLVED -> "Your report " + label
                    + " has been resolved and is awaiting final review.";
            case CLOSED -> "Your report " + label + " has been closed.";
            default -> "The status of your report " + label
                    + " is now " + to.displayName() + ".";
        };

        return new Notification(studentId, reportId, NotificationType.STATUS_CHANGED, body);
    }

    /** Staff asked the student for more information (UC-04 A3). */
    public static Notification infoRequested(long studentId, long reportId) {
        return new Notification(studentId, reportId, NotificationType.INFO_REQUESTED,
                "Staff requested more information about your report "
                        + reportLabel(reportId) + ".");
    }

    /** The student replied, so the assigned staff member is told (UC-02 A3, T-08). */
    public static Notification replyReceived(long staffId, long reportId) {
        return new Notification(staffId, reportId, NotificationType.REPLY_RECEIVED,
                "The student replied to your question on report "
                        + reportLabel(reportId) + ".");
    }
}
