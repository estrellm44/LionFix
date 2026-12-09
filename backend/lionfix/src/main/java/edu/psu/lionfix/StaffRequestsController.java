package edu.psu.lionfix;

import java.util.List;
import java.util.Map;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PostMapping;

import notification.Notification;
import notification.NotificationMessages;
import workflow.Actor;
import workflow.IssueStatus;
import workflow.Role;
import workflow.StatusWorkflow;
import workflow.TransitionResult;

// Load reports assigned to the temporary current staff member.
@RestController
public class StaffRequestsController {

    private final JdbcTemplate jdbc;

    public StaffRequestsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/staff/issues")
    public List<Map<String, Object>> getStaffIssues() {
        // Use Haymitch until sign-in identifies the current staff member.
        String staffEmail = "haymitch@example.com";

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
                    assignment.staff_user_id AS assignedStaffId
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

    // Load one report currently assigned to the temporary staff member.
@GetMapping("/api/staff/issues/{id}")
public Map<String, Object> getStaffIssue(@PathVariable("id") long id) {
    String staffEmail = "haymitch@example.com";

    List<Map<String, Object>> reports = jdbc.queryForList("""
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
            """, id, staffEmail);

    if (reports.isEmpty()) {
        throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Request not found"
        );
    }

    Map<String, Object> report = reports.get(0);

    // Load updates and questions after checking the staff assignment.
    List<Map<String, Object>> messages = jdbc.queryForList("""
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
            """, id);

    // Keep the student's saved replies inside their original inquiry.
    for (Map<String, Object> message : messages) {
        Number needsReply = (Number) message.get("needsReply");
        message.put("needsReply", needsReply.intValue() == 1);

        List<Map<String, Object>> replies = jdbc.queryForList("""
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
                """, message.get("id"));

        message.put("replies", replies);
    }

    report.put("messages", messages);

        // Include a photo URL when the assigned report has an attachment.
        Integer attachmentCount = jdbc.queryForObject(
            "SELECT COUNT(*) FROM attachments WHERE issue_report_id = ?",
            Integer.class,
            id
        );

        if (attachmentCount != null && attachmentCount > 0) {
            report.put(
                "attachmentUrl",
                "/api/staff/issues/" + id + "/attachment"
            );
        }

        return report;
    }

    // Receive the requested status and optional resolution note.
public record StatusInput(String status, String resolutionNote) {
}

// Save a permitted status change and notify the student.
@Transactional
@PatchMapping("/api/staff/issues/{id}/status")
public Map<String, String> updateStaffStatus(
        @PathVariable("id") long id,
        @RequestBody StatusInput input) {

    // Find the report and verify the current staff assignment.
    List<Map<String, Object>> reports = jdbc.queryForList("""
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
            """, id, "haymitch@example.com");

    if (reports.isEmpty()) {
        throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Request not found"
        );
    }

    Map<String, Object> report = reports.get(0);

    long staffId = ((Number) report.get("staff_user_id")).longValue();
    long studentId = ((Number) report.get("student_id")).longValue();

    IssueStatus current =
            IssueStatus.fromText((String) report.get("status"));

    // Staff can request only these two statuses.
    if (!"In Progress".equals(input.status())
            && !"Resolved".equals(input.status())) {

        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Choose In Progress or Resolved."
        );
    }

    IssueStatus requested = IssueStatus.fromText(input.status());

    // Reuse the existing workflow permission and transition checks.
    TransitionResult decision = StatusWorkflow.check(
            current,
            requested,
            new Actor(staffId, Role.STAFF),
            staffId
    );

    if (!decision.allowed()) {
        throw new ResponseStatusException(
                HttpStatus.valueOf(decision.httpStatus()),
                decision.message()
        );
    }

    String note = input.resolutionNote() == null
            ? ""
            : input.resolutionNote().trim();

    if (requested == IssueStatus.RESOLVED
            && (note.isEmpty() || note.length() > 2000)) {

        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Describe the repair using 1 to 2000 characters."
        );
    }

    // Check the old status again when saving.
    int updated = jdbc.update("""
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
            requested.displayName(),
            requested.displayName(),
            note,
            id,
            current.displayName()
    );

    if (updated != 1) {
        throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "The report changed. Refresh before trying again."
        );
    }

    // Record the repair as an update in the conversation.
    if (requested == IssueStatus.RESOLVED) {
        jdbc.update("""
                INSERT INTO messages (
                    issue_report_id,
                    author_id,
                    type,
                    body
                )
                VALUES (?, ?, 'update', ?)
                """, id, staffId, "Resolved: " + note);
    }

    Notification notification = NotificationMessages.statusChanged(
            studentId,
            id,
            current,
            requested
    );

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

    return Map.of("status", requested.displayName());
}

// Receive a staff update or question.
public record StaffMessageInput(String type, String text) {
}

// Save a message only on a report assigned to the current staff member.
@Transactional
@PostMapping("/api/staff/issues/{id}/messages")
public Map<String, String> postStaffMessage(
        @PathVariable("id") long id,
        @RequestBody StaffMessageInput input) {

    String text = input.text() == null ? "" : input.text().trim();

    if (text.isEmpty() || text.length() > 2000) {
        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Enter a message between 1 and 2000 characters."
        );
    }

    if (!"update".equals(input.type())
            && !"inquiry".equals(input.type())) {

        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Choose an update or a request for information."
        );
    }

    // Verify the staff account and current assignment.
    List<Map<String, Object>> reports = jdbc.queryForList("""
            SELECT
                report.student_id,
                report.status,
                staff_account.id AS staffId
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
            """, id, "haymitch@example.com");

    if (reports.isEmpty()) {
        throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Request not found"
        );
    }

    Map<String, Object> report = reports.get(0);

    if ("Closed".equals(report.get("status"))) {
        throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Closed reports cannot receive new staff messages."
        );
    }

    long staffId = ((Number) report.get("staffId")).longValue();
    long studentId = ((Number) report.get("student_id")).longValue();
    boolean inquiry = "inquiry".equals(input.type());

    jdbc.update("""
            INSERT INTO messages (
                issue_report_id,
                author_id,
                type,
                body,
                needs_reply
            )
            VALUES (?, ?, ?, ?, ?)
            """, id, staffId, input.type(), text, inquiry ? 1 : 0);

    jdbc.update("""
            UPDATE issue_reports
            SET updated_at = strftime('%Y-%m-%d %H:%M', 'now')
            WHERE id = ?
            """, id);

    // Use the existing notification builder for questions.
    if (inquiry) {
        Notification notification =
                NotificationMessages.infoRequested(studentId, id);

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

    return Map.of("status", "Message saved");
}

// Load a photo only for a report assigned to the current staff member.
@GetMapping("/api/staff/issues/{id}/attachment")
public ResponseEntity<Resource> getStaffAttachment(
        @PathVariable("id") long id) {

    List<Map<String, Object>> attachments = jdbc.queryForList("""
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
            """, id, "haymitch@example.com");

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