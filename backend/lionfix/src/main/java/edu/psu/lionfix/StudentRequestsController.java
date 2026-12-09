package edu.psu.lionfix;

import java.util.List;
import java.util.Map;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import notification.Notification;
import notification.NotificationMessages;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;


// Load the sample student's reports from SQLite for the dashboard.
@RestController
public class StudentRequestsController {

    private final JdbcTemplate jdbc;

    public StudentRequestsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/student/issues")
    public List<Map<String, Object>> getStudentIssues() {
        // Use Katniss temporarily until sign-in identifies the current student.
        String studentEmail = "katniss@example.com";

        String sql = """
                SELECT
                    report.id,
                    report.description,
                    COALESCE(final_category.name, student_category.name) AS category,
                    location.campus,
                    location.building,
                    location.specific_location,
                    report.status,
                    report.created_at AS createdTime
                FROM issue_reports AS report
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
                    CASE WHEN report.status = 'Closed' THEN 1 ELSE 0 END,
                    report.created_at DESC,
                    report.id DESC
                """;

        return jdbc.queryForList(sql, studentEmail);
    }

    // Load one report belonging to the temporary current student.
@GetMapping("/api/student/issues/{id}")
public Map<String, Object> getStudentIssue(@PathVariable("id") long id) {
    String studentEmail = "katniss@example.com";

    String sql = """
            SELECT
                report.id,
                report.description,
                COALESCE(final_category.name, student_category.name) AS category,
                location.campus,
                location.building,
                location.specific_location,
                report.status,
                report.additional_comments AS additionalComments,
                report.observed_at AS observedTime,
                report.created_at AS createdTime,
                report.updated_at AS updatedTime,
                report.resolution_note AS resolutionNote
            FROM issue_reports AS report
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
            """;

    List<Map<String, Object>> reports =
            jdbc.queryForList(sql, id, studentEmail);

    if (reports.isEmpty()) {
        throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Request not found"
        );
    }

    Map<String, Object> report = reports.get(0);

// Load updates and inquiries belonging to this report.
String messagesSql = """
        SELECT
            message.id,
            message.type,
            author.name AS author,
            message.body AS text,
            message.needs_reply AS needsReply,
            strftime('%Y-%m-%dT%H:%M:%SZ', message.posted_at) AS postedAt
        FROM messages AS message
        JOIN users AS author
            ON author.id = message.author_id
        WHERE message.issue_report_id = ?
        ORDER BY message.posted_at DESC, message.id DESC
        """;

List<Map<String, Object>> messages =
        jdbc.queryForList(messagesSql, id);

// Keep each inquiry's replies attached to its original message.
String repliesSql = """
        SELECT
            reply.id,
            author.name AS author,
            reply.body AS text,
            strftime('%Y-%m-%dT%H:%M:%SZ', reply.posted_at) AS postedAt
        FROM message_replies AS reply
        JOIN users AS author
            ON author.id = reply.author_id
        WHERE reply.message_id = ?
        ORDER BY reply.posted_at ASC, reply.id ASC
        """;

for (Map<String, Object> message : messages) {
    // Convert SQLite's 0 or 1 into a JavaScript-friendly boolean.
    Number needsReply = (Number) message.get("needsReply");
    message.put("needsReply", needsReply.intValue() == 1);

    List<Map<String, Object>> replies =
            jdbc.queryForList(repliesSql, message.get("id"));

    message.put("replies", replies);
}

report.put("messages", messages);

// Include a photo URL when this report has an attachment.
Integer attachmentCount = jdbc.queryForObject(
        "SELECT COUNT(*) FROM attachments WHERE issue_report_id = ?",
        Integer.class,
        id
);

if (attachmentCount != null && attachmentCount > 0) {
    report.put(
            "attachmentUrl",
            "/api/student/issues/" + id + "/attachment"
    );
}

return report;
}

// Receive the student's reply text.
public record ReplyInput(String text) {
}

// Save a reply only for an unanswered inquiry on the student's own report.
@Transactional
@PostMapping("/api/student/issues/{id}/messages/{messageId}/replies")
public Map<String, String> replyToInquiry(
        @PathVariable("id") long id,
        @PathVariable("messageId") long messageId,
        @RequestBody ReplyInput input) {

    String replyText = input.text() == null ? "" : input.text().trim();

    if (replyText.isEmpty() || replyText.length() > 2000) {
        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Enter a reply between 1 and 2000 characters."
        );
    }

    // Use the same temporary student as the dashboard.
    String studentEmail = "katniss@example.com";

    // Check ownership and mark the inquiry answered within this transaction.
    int updated = jdbc.update("""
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
            """, messageId, id, studentEmail);

    if (updated != 1) {
        throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "This inquiry is unavailable or no longer needs a reply."
        );
    }

    // Save the reply using the report owner's account.
    jdbc.update("""
            INSERT INTO message_replies (message_id, author_id, body)
            SELECT ?, report.student_id, ?
            FROM issue_reports AS report
            WHERE report.id = ?
            """, messageId, replyText, id);

    jdbc.update("""
            UPDATE issue_reports
            SET updated_at = strftime('%Y-%m-%d %H:%M', 'now')
            WHERE id = ?
            """, id);

    // Notify the active staff member currently assigned to this report.
List<Long> assignedStaffIds = jdbc.queryForList("""
    SELECT assignment.staff_user_id
    FROM assignments AS assignment
    JOIN users AS staff
        ON staff.id = assignment.staff_user_id
    WHERE assignment.issue_report_id = ?
        AND assignment.ended_at IS NULL
        AND staff.role = 'Staff'
        AND staff.active = 1
    """, Long.class, id);

for (Long staffId : assignedStaffIds) {
Notification notification =
        NotificationMessages.replyReceived(staffId, id);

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

    return Map.of("status", "Reply saved");
}

// Load the photo belonging to the temporary student's report.
@GetMapping("/api/student/issues/{id}/attachment")
public ResponseEntity<Resource> getStudentAttachment(
        @PathVariable("id") long id) {

    List<Map<String, Object>> attachments = jdbc.queryForList("""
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
            """, id, "katniss@example.com");

    if (attachments.isEmpty()) {
        throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Photo not found"
        );
    }

    Map<String, Object> attachment = attachments.get(0);

    Path uploadDirectory =
            Path.of("../../uploads").toAbsolutePath().normalize();

    Path photoPath = uploadDirectory
            .resolve((String) attachment.get("storage_key"))
            .normalize();

    if (!photoPath.startsWith(uploadDirectory)
            || !Files.isRegularFile(photoPath)
            || !Files.isReadable(photoPath)) {

        throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Photo not found"
        );
    }

    Resource photo = new FileSystemResource(photoPath);

    return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(
                    (String) attachment.get("mime_type")
            ))
            .header("X-Content-Type-Options", "nosniff")
            .header("Cache-Control", "private, no-store")
            .body(photo);
}

}