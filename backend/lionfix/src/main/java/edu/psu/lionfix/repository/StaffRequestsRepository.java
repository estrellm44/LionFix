package edu.psu.lionfix.repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import notification.Notification;

import edu.psu.lionfix.repository.StatusHistoryRepository;


// Database access for reports assigned to staff.
@Repository
public class StaffRequestsRepository {

    private final JdbcTemplate jdbc;

    public StaffRequestsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> findReports(String staffEmail) {
        return jdbc.queryForList("""
                SELECT
                    report.id,
                    report.description,
                    COALESCE(
                        final_category.name,
                        student_category.name
                    ) AS category,
                    location.campus,
                    location.building,
                    location.specific_location,
                    report.priority,
                    report.status,
                    report.created_at AS createdTime,
                    assignment.staff_user_id AS assignedStaffId,
                    EXISTS (
                        SELECT 1
                        FROM messages
                        WHERE issue_report_id = report.id AND needs_reply = 1
                    ) AS waitingForStudent,
                    CASE WHEN report.status = 'Assigned' THEN COALESCE(
                        (SELECT MIN(unixepoch(changed_at))
                         FROM status_history
                         WHERE issue_report_id = report.id
                             AND new_status = 'Submitted'
                             AND previous_status IS NULL),
                        unixepoch(report.created_at)
                    ) END AS submittedAtForSla
                FROM issue_reports AS report
                JOIN assignments AS assignment
                    ON assignment.issue_report_id = report.id
                    AND assignment.ended_at IS NULL
                JOIN staff_members AS staff
                    ON staff.user_id = assignment.staff_user_id
                JOIN users AS staff_account
                    ON staff_account.id = staff.user_id
                JOIN locations AS location
                    ON location.id = report.location_id
                JOIN categories AS student_category
                    ON student_category.id = report.student_category_id
                LEFT JOIN categories AS final_category
                    ON final_category.id = report.final_category_id
                WHERE staff_account.email = ?
                    AND staff_account.role = 'Staff'
                    AND staff_account.active = 1
                    AND report.status <> 'Closed'
                ORDER BY
                    CASE WHEN report.status = 'Resolved' THEN 1 ELSE 0 END,
                    report.created_at DESC,
                    report.id DESC
                """, staffEmail);
    }

    public Optional<Map<String, Object>> findReport(
            long reportId,
            String staffEmail) {

        return jdbc.queryForList("""
                SELECT
                    report.id,
                    report.description,
                    COALESCE(
                        final_category.name,
                        student_category.name
                    ) AS category,
                    location.campus,
                    location.building,
                    location.specific_location,
                    report.priority,
                    report.status,
                    report.additional_comments AS additionalComments,
                    report.observed_at AS observedTime,
                    report.created_at AS createdTime,
                    report.updated_at AS updatedTime,
                    report.resolution_note AS resolutionNote
                FROM issue_reports AS report
                JOIN assignments AS assignment
                    ON assignment.issue_report_id = report.id
                    AND assignment.ended_at IS NULL
                JOIN staff_members AS staff
                    ON staff.user_id = assignment.staff_user_id
                JOIN users AS staff_account
                    ON staff_account.id = staff.user_id
                JOIN locations AS location
                    ON location.id = report.location_id
                JOIN categories AS student_category
                    ON student_category.id = report.student_category_id
                LEFT JOIN categories AS final_category
                    ON final_category.id = report.final_category_id
                WHERE report.id = ?
                    AND staff_account.email = ?
                    AND staff_account.role = 'Staff'
                    AND staff_account.active = 1
                """, reportId, staffEmail)
                .stream()
                .findFirst();
    }

    public record AssignedReport(
            long studentId,
            long staffId,
            String status) {
    }

    // Verify the current assignment before changing status or posting a message.
    public Optional<AssignedReport> findAssignedReport(
            long reportId,
            String staffEmail) {

        return jdbc.query("""
                SELECT
                    report.student_id,
                    report.status,
                    assignment.staff_user_id
                FROM issue_reports AS report
                JOIN assignments AS assignment
                    ON assignment.issue_report_id = report.id
                    AND assignment.ended_at IS NULL
                JOIN staff_members AS staff
                    ON staff.user_id = assignment.staff_user_id
                JOIN users AS staff_account
                    ON staff_account.id = staff.user_id
                WHERE report.id = ?
                    AND staff_account.email = ?
                    AND staff_account.role = 'Staff'
                    AND staff_account.active = 1
                """,
                (row, rowNumber) -> new AssignedReport(
                        row.getLong("student_id"),
                        row.getLong("staff_user_id"),
                        row.getString("status")
                ),
                reportId,
                staffEmail
        ).stream().findFirst();
    }

    public List<Map<String, Object>> findMessages(long reportId) {
        return jdbc.queryForList("""
                SELECT
                    message.id,
                    message.type,
                    author.name AS author,
                    message.body AS text,
                    message.needs_reply AS needsReply,
                    strftime(
                        '%Y-%m-%dT%H:%M:%SZ',
                        message.posted_at
                    ) AS postedAt
                FROM messages AS message
                JOIN users AS author
                    ON author.id = message.author_id
                WHERE message.issue_report_id = ?
                ORDER BY message.posted_at DESC, message.id DESC
                """, reportId);
    }

    public List<Map<String, Object>> findReplies(long messageId) {
        return jdbc.queryForList("""
                SELECT
                    reply.id,
                    author.name AS author,
                    reply.body AS text,
                    strftime(
                        '%Y-%m-%dT%H:%M:%SZ',
                        reply.posted_at
                    ) AS postedAt
                FROM message_replies AS reply
                JOIN users AS author
                    ON author.id = reply.author_id
                WHERE reply.message_id = ?
                ORDER BY reply.posted_at ASC, reply.id ASC
                """, messageId);
    }

    public boolean hasAttachment(long reportId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM attachments
                WHERE issue_report_id = ?
                """, Integer.class, reportId);

        return count != null && count > 0;
    }

    public record AttachmentData(String storageKey, String mimeType) {
    }

    public Optional<AttachmentData> findAttachment(
            long reportId,
            String staffEmail) {

        return jdbc.query("""
                SELECT attachment.storage_key, attachment.mime_type
                FROM attachments AS attachment
                JOIN issue_reports AS report
                    ON report.id = attachment.issue_report_id
                JOIN assignments AS assignment
                    ON assignment.issue_report_id = report.id
                    AND assignment.ended_at IS NULL
                JOIN staff_members AS staff
                    ON staff.user_id = assignment.staff_user_id
                JOIN users AS staff_account
                    ON staff_account.id = staff.user_id
                WHERE report.id = ?
                    AND staff_account.email = ?
                    AND staff_account.role = 'Staff'
                    AND staff_account.active = 1
                """,
                (row, rowNumber) -> new AttachmentData(
                        row.getString("storage_key"),
                        row.getString("mime_type")
                ),
                reportId,
                staffEmail
        ).stream().findFirst();
    }

    // Check the previous status again when saving.
    public int updateStatus(
            long reportId,
            String oldStatus,
            String newStatus,
            String resolutionNote) {

        return jdbc.update("""
                UPDATE issue_reports
                SET status = ?,
                    resolution_note = CASE
                        WHEN ? = 'Resolved' THEN ?
                        ELSE resolution_note
                    END,
                    updated_at = strftime('%Y-%m-%d %H:%M', 'now')
                WHERE id = ?
                    AND status = ?
                """,
                newStatus,
                newStatus,
                resolutionNote,
                reportId,
                oldStatus
        );
    }

    public void insertMessage(
            long reportId,
            long staffId,
            String type,
            String text,
            boolean needsReply) {

        jdbc.update("""
                INSERT INTO messages (
                    issue_report_id,
                    author_id,
                    type,
                    body,
                    needs_reply
                )
                VALUES (?, ?, ?, ?, ?)
                """,
                reportId,
                staffId,
                type,
                text,
                needsReply ? 1 : 0
        );
    }

    public void updateReportTimestamp(long reportId) {
        jdbc.update("""
                UPDATE issue_reports
                SET updated_at = strftime('%Y-%m-%d %H:%M', 'now')
                WHERE id = ?
                """, reportId);
    }

    public void insertNotification(Notification notification) {
        jdbc.update("""
                INSERT INTO notifications (
                    recipient_id,
                    issue_report_id,
                    body
                )
                VALUES (?, ?, ?)
                """,
                notification.recipientId(),
                notification.issueReportId(),
                notification.body()
        );
    }

    // Check existence without returning another staff member's report details.
    public boolean reportExists(long reportId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM issue_reports
                WHERE id = ?
                """, Integer.class, reportId);

        return count != null && count > 0;
    }
}
