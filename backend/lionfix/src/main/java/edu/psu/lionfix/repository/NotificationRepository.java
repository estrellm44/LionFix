package edu.psu.lionfix.repository;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

// Read notifications and update their saved read status.
@Repository
public class NotificationRepository {

    private final JdbcTemplate jdbc;

    public NotificationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Find notifications belonging to one active account and role.
    public List<Map<String, Object>> findNotifications(
            long accountId,
            String role) {

        return jdbc.queryForList("""
                SELECT
                    notification.id,
                    notification.issue_report_id AS requestId,
                    notification.body AS text,
                    strftime(
                        '%Y-%m-%dT%H:%M:%SZ',
                        notification.created_at
                    ) AS createdAt,
                    strftime(
                        '%Y-%m-%dT%H:%M:%SZ',
                        notification.read_at
                    ) AS readAt
                FROM notifications AS notification
                JOIN users AS recipient
                    ON recipient.id = notification.recipient_id
                WHERE recipient.id = ?
                    AND recipient.role = ?
                    AND recipient.active = 1
                ORDER BY
                    notification.created_at DESC,
                    notification.id DESC
                """, accountId, role);
    }

    // Preserve the original read time if the notification is already read.
    public int markNotificationRead(
            long notificationId,
            long accountId,
            String role) {

        return jdbc.update("""
                UPDATE notifications
                SET read_at = COALESCE(read_at, CURRENT_TIMESTAMP)
                WHERE id = ?
                    AND recipient_id IN (
                        SELECT id
                        FROM users
                        WHERE id = ?
                            AND role = ?
                            AND active = 1
                    )
                """, notificationId, accountId, role);
    }
}