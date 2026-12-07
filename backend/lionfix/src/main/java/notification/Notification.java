package notification;

import java.util.Objects;

/**
 * One notification for one person, shaped like a notifications row:
 * recipient_id, issue_report_id and body. The database fills in created_at,
 * and read_at stays empty until the person opens it.
 *
 * The type is kept so the caller knows what happened, but it is not stored.
 */
public record Notification(
        long recipientId,
        long issueReportId,
        NotificationType type,
        String body) {

    public Notification {
        if (recipientId <= 0) {
            throw new IllegalArgumentException("recipientId must be positive");
        }
        if (issueReportId <= 0) {
            throw new IllegalArgumentException("issueReportId must be positive");
        }
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(body, "body must not be null");
        // The table rejects empty text (CHECK length(trim(body)) > 0).
        if (body.trim().isEmpty()) {
            throw new IllegalArgumentException("body must not be blank");
        }
    }
}
