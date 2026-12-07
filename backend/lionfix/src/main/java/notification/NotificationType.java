package notification;

/**
 * The kinds of in-app notification. The spec names STATUS_CHANGED and
 * INFO_REQUESTED; the others cover the remaining events it describes.
 * The notifications table has no type column, so the type only decides the
 * wording and is not stored.
 */
public enum NotificationType {
    /** The student's report was received (UC-01). */
    REPORT_SUBMITTED,
    /** An administrator assigned the report; goes to the student and the staff member (UC-03). */
    REPORT_ASSIGNED,
    /** The report's status changed (UC-04). */
    STATUS_CHANGED,
    /** Staff asked the student for more information (UC-04 A3). */
    INFO_REQUESTED,
    /** The student answered a staff question; goes to the staff member (UC-02 A3). */
    REPLY_RECEIVED
}
