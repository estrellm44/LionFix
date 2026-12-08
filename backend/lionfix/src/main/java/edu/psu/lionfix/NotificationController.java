package edu.psu.lionfix;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

// Load notifications and save read status for the temporary current student.
@RestController
public class NotificationController {

    private final JdbcTemplate jdbc;

    public NotificationController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Return only notifications addressed to the current student.
    @GetMapping("/api/student/notifications")
    public List<Map<String, Object>> getNotifications() {
        String studentEmail = "katniss@example.com";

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
                WHERE recipient.email = ?
                    AND recipient.role = 'Student'
                    AND recipient.active = 1
                ORDER BY
                    notification.created_at DESC,
                    notification.id DESC
                """, studentEmail);
    }

    // Mark only the current student's notification as read.
    @PatchMapping("/api/student/notifications/{id}/read")
    public Map<String, String> markNotificationRead(
            @PathVariable("id") long id) {

        String studentEmail = "katniss@example.com";

        int updated = jdbc.update("""
                UPDATE notifications
                SET read_at = COALESCE(read_at, CURRENT_TIMESTAMP)
                WHERE id = ?
                    AND recipient_id IN (
                        SELECT id
                        FROM users
                        WHERE email = ?
                            AND role = 'Student'
                            AND active = 1
                    )
                """, id, studentEmail);

        if (updated != 1) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Notification not found"
            );
        }

        return Map.of("status", "Notification marked as read");
    }

// Load notifications for the temporary current staff member.
@GetMapping("/api/staff/notifications")
public List<Map<String, Object>> getStaffNotifications() {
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
            WHERE recipient.email = ?
                AND recipient.role = 'Staff'
                AND recipient.active = 1
            ORDER BY
                notification.created_at DESC,
                notification.id DESC
            """, "haymitch@example.com");
}

// Mark only this staff member's notification as read.
@PatchMapping("/api/staff/notifications/{id}/read")
public Map<String, String> markStaffNotificationRead(
        @PathVariable("id") long id) {

    int updated = jdbc.update("""
            UPDATE notifications
            SET read_at = COALESCE(read_at, CURRENT_TIMESTAMP)
            WHERE id = ?
                AND recipient_id IN (
                    SELECT id
                    FROM users
                    WHERE email = ?
                        AND role = 'Staff'
                        AND active = 1
                )
            """, id, "haymitch@example.com");

    if (updated != 1) {
        throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Notification not found"
        );
    }

    return Map.of("status", "Notification marked as read");
}
}