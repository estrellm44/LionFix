package edu.psu.lionfix.repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import notification.Notification;

// Database access for student reports and replies.
@Repository
public class StudentRequestsRepository {

    private final JdbcTemplate jdbc;

    public StudentRequestsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Check existence without returning another student's report details.
    public boolean reportExists(long reportId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM issue_reports
                WHERE id = ?
                """, Integer.class, reportId);

        return count != null && count > 0;
    }

    // Load the student's reports using the primary report's progress when linked.
    public List<Map<String, Object>> findReports(String studentEmail) {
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
                    progress.status AS status,
                    progress.primary_report_id AS primaryReportId,
                    report.created_at AS createdTime
                FROM issue_reports AS report
                JOIN report_progress AS progress
                    ON progress.report_id = report.id
                JOIN users AS student
                    ON student.id = report.student_id
                JOIN locations AS location
                    ON location.id = report.location_id
                JOIN categories AS student_category
                    ON student_category.id = report.student_category_id
                LEFT JOIN categories AS final_category
                    ON final_category.id = report.final_category_id
                WHERE student.email = ?
                    AND student.role = 'Student'
                    AND student.active = 1
                ORDER BY
                    CASE WHEN progress.status = 'Closed' THEN 1 ELSE 0 END,
                    report.created_at DESC,
                    report.id DESC
                """, studentEmail);
    }

    // Preserve ownership while displaying the linked primary report's progress.
    public Optional<Map<String, Object>> findReport(
            long reportId,
            String studentEmail) {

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
                    progress.status AS status,
                    progress.primary_report_id AS primaryReportId,
                    report.additional_comments AS additionalComments,
                    report.observed_at AS observedTime,
                    report.created_at AS createdTime,
                    progress.updated_at AS updatedTime,
                    progress.resolution_note AS resolutionNote
                FROM issue_reports AS report
                JOIN report_progress AS progress
                    ON progress.report_id = report.id
                JOIN users AS student
                    ON student.id = report.student_id
                JOIN locations AS location
                    ON location.id = report.location_id
                JOIN categories AS student_category
                    ON student_category.id = report.student_category_id
                LEFT JOIN categories AS final_category
                    ON final_category.id = report.final_category_id
                WHERE report.id = ?
                    AND student.email = ?
                    AND student.role = 'Student'
                    AND student.active = 1
                """, reportId, studentEmail)
                .stream()
                .findFirst();
    }

    // Keep conversations associated with the student's original report.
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

    // Check report ownership when loading an attachment.
    public Optional<AttachmentData> findAttachment(
            long reportId,
            String studentEmail) {

        return jdbc.query("""
                SELECT attachment.storage_key, attachment.mime_type
                FROM attachments AS attachment
                JOIN issue_reports AS report
                    ON report.id = attachment.issue_report_id
                JOIN users AS student
                    ON student.id = report.student_id
                WHERE report.id = ?
                    AND student.email = ?
                    AND student.role = 'Student'
                    AND student.active = 1
                """,
                (row, rowNumber) -> new AttachmentData(
                        row.getString("storage_key"),
                        row.getString("mime_type")
                ),
                reportId,
                studentEmail
        ).stream().findFirst();
    }

    // Claim an unanswered inquiry only when the current student owns the report.
    public int markInquiryAnswered(
            long reportId,
            long messageId,
            String studentEmail) {

        return jdbc.update("""
                UPDATE messages
                SET needs_reply = 0
                WHERE id = ?
                    AND issue_report_id = ?
                    AND type = 'inquiry'
                    AND needs_reply = 1
                    AND EXISTS (
                        SELECT 1
                        FROM issue_reports AS report
                        JOIN users AS student
                            ON student.id = report.student_id
                        WHERE report.id = messages.issue_report_id
                            AND student.email = ?
                            AND student.role = 'Student'
                            AND student.active = 1
                    )
                """, messageId, reportId, studentEmail);
    }

    public void insertReply(
            long reportId,
            long messageId,
            String text) {

        jdbc.update("""
                INSERT INTO message_replies (
                    message_id,
                    author_id,
                    body
                )
                SELECT ?, report.student_id, ?
                FROM issue_reports AS report
                WHERE report.id = ?
                """, messageId, text, reportId);
    }

    public void updateReportTimestamp(long reportId) {
        jdbc.update("""
                UPDATE issue_reports
                SET updated_at = strftime('%Y-%m-%d %H:%M', 'now')
                WHERE id = ?
                """, reportId);
    }

    public List<Long> findAssignedActiveStaff(long reportId) {
        return jdbc.queryForList("""
                SELECT assignment.staff_user_id
                FROM assignments AS assignment
                JOIN users AS staff
                    ON staff.id = assignment.staff_user_id
                WHERE assignment.issue_report_id = ?
                    AND assignment.ended_at IS NULL
                    AND staff.role = 'Staff'
                    AND staff.active = 1
                """, Long.class, reportId);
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
}