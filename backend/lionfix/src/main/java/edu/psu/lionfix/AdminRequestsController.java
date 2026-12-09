package edu.psu.lionfix;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import assignment.AssignmentDecision;
import assignment.AssignmentRules;
import assignment.StaffMember;
import notification.Notification;
import notification.NotificationMessages;
import workflow.Actor;
import workflow.IssueStatus;
import workflow.Role;
import workflow.StatusWorkflow;
import workflow.TransitionResult;

// Load reports and save administrator review decisions.
@RestController
public class AdminRequestsController {

    private final JdbcTemplate jdbc;

    public AdminRequestsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Receive the final classification and assignment choices.
    public record AssignmentInput(
            String category,
            String priority,
            String department,
            Long staffId,
            boolean keepPending) {
    }

    // Receive the resolution decision and review note.
    public record ResolutionInput(String status, String note) {
    }

    // Load reports with their recommendations and attachment URLs.
    @GetMapping("/api/administrator/issues")
    public List<Map<String, Object>> getAdministratorIssues() {
        requireAdministrator();

        // COALESCE keeps the existing database value when the submitted value is null
        List<Map<String, Object>> reports = jdbc.queryForList("""
                SELECT
                    report.id,
                    report.description,
                    student_category.name AS studentCategory,
                    final_category.name AS finalCategory,
                    COALESCE( 
                        final_category.name,
                        student_category.name
                    ) AS category,
                    location.campus,
                    location.building,
                    location.specific_location,
                    report.additional_comments AS additionalComments,
                    report.observed_at AS observedTime,
                    report.created_at AS createdTime,
                    report.updated_at AS updatedTime,
                    report.priority,
                    report.status,
                    report.resolution_note AS resolutionNote,
                    department.name AS department,
                    assignment.staff_user_id AS assignedStaffId
                FROM issue_reports AS report
                JOIN locations AS location
                    ON location.id = report.location_id
                JOIN categories AS student_category
                    ON student_category.id = report.student_category_id
                LEFT JOIN categories AS final_category
                    ON final_category.id = report.final_category_id
                LEFT JOIN departments AS department
                    ON department.id = report.department_id
                LEFT JOIN assignments AS assignment
                    ON assignment.issue_report_id = report.id
                    AND assignment.ended_at IS NULL
                ORDER BY report.created_at DESC, report.id DESC
                """);

        for (Map<String, Object> report : reports) {
            long reportId = ((Number) report.get("id")).longValue();

            // Keep recommendations separate from the final choices.
            report.put(
                    "aiRecommendation",
                    getLatestRecommendation(reportId)
            );

            // Supply a photo URL only when an attachment exists.
            Integer attachmentCount = jdbc.queryForObject("""
                    SELECT COUNT(*)
                    FROM attachments
                    WHERE issue_report_id = ?
                    """, Integer.class, reportId);

            if (attachmentCount != null && attachmentCount > 0) {
                report.put(
                        "attachmentUrl",
                        "/api/administrator/issues/"
                                + reportId
                                + "/attachment"
                );
            }
        }

        return reports;
    }

    // Load staff accounts and their departments for administrator use.
    @GetMapping("/api/administrator/staff")
    public List<Map<String, Object>> getStaffAccounts() {
        requireAdministrator();

        List<Map<String, Object>> staffAccounts = jdbc.queryForList("""
                SELECT
                    account.id,
                    account.name,
                    account.email,
                    department.name AS department,
                    staff.available,
                    account.active
                FROM staff_members AS staff
                JOIN users AS account
                    ON account.id = staff.user_id
                LEFT JOIN departments AS department
                    ON department.id = staff.department_id
                WHERE account.role = 'Staff'
                ORDER BY account.name COLLATE NOCASE, account.id
                """);

        // Convert SQLite's 0/1 values into booleans for the frontend.
        for (Map<String, Object> staff : staffAccounts) {
            Number available = (Number) staff.get("available");
            Number active = (Number) staff.get("active");

            staff.put("available", available.intValue() == 1);
            staff.put("active", active.intValue() == 1);
        }

        return staffAccounts;
    }

    // Save classification, assignment, and notifications together.
    @Transactional
    @PutMapping("/api/administrator/issues/{id}/assignment")
    public Map<String, String> assignReport(
            @PathVariable("id") long id,
            @RequestBody AssignmentInput input) {

        requireAdministrator();

        // Blank choices are allowed when keeping a report pending.
        String category = input.category() == null
                ? ""
                : input.category().trim();

        String priority = input.priority() == null
                ? ""
                : input.priority().trim();

        String department = input.department() == null
                ? ""
                : input.department().trim();

        if (!input.keepPending()
                && (category.isEmpty()
                        || priority.isEmpty()
                        || department.isEmpty())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Choose a category, priority, and department."
            );
        }

        // Validate any category supplied by the administrator.
        Long categoryId = null;

        if (!category.isEmpty()) {
            List<Long> categoryIds = jdbc.queryForList("""
                    SELECT id
                    FROM categories
                    WHERE name = ? COLLATE NOCASE
                        AND active = 1
                    """, Long.class, category);

            if (categoryIds.isEmpty()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Choose a valid category."
                );
            }

            categoryId = categoryIds.get(0);
        }

        // Validate any department supplied by the administrator.
        Long departmentId = null;

        if (!department.isEmpty()) {
            List<Long> departmentIds = jdbc.queryForList("""
                    SELECT id
                    FROM departments
                    WHERE name = ? COLLATE NOCASE
                    """, Long.class, department);

            if (departmentIds.isEmpty()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Choose a valid department."
                );
            }

            departmentId = departmentIds.get(0);
        }

        if (!priority.isEmpty()
                && !List.of("Low", "Medium", "High").contains(priority)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Choose Low, Medium, or High priority."
            );
        }
        
        List<Map<String, Object>> reports = jdbc.queryForList("""
                SELECT student_id, status
                FROM issue_reports
                WHERE id = ?
                """, id);

        if (reports.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Request not found"
            );
        }

        Map<String, Object> report = reports.get(0);
        String oldStatus = (String) report.get("status");
        long studentId = ((Number) report.get("student_id")).longValue();

        // A new assignment must not overwrite a current assignment.
        Integer currentAssignments = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM assignments
                WHERE issue_report_id = ?
                    AND ended_at IS NULL
                """, Integer.class, id);

        if (currentAssignments != null && currentAssignments > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This report already has a staff assignment."
            );
        }

        // Build the staff objects expected by the existing assignment rules.
        List<StaffMember> staff = jdbc.query("""
                SELECT
                    account.id,
                    account.name,
                    department.name AS department,
                    member.available,
                    account.active
                FROM staff_members AS member
                JOIN users AS account
                    ON account.id = member.user_id
                LEFT JOIN departments AS department
                    ON department.id = member.department_id
                WHERE account.role = 'Staff'
                """,
                (row, rowNumber) -> new StaffMember(
                        row.getLong("id"),
                        row.getString("name"),
                        row.getString("department"),
                        row.getInt("available") == 1,
                        row.getInt("active") == 1
                )
        );

        List<String> departments = jdbc.queryForList(
                "SELECT name FROM departments",
                String.class
        );

        AssignmentRules rules =
                new AssignmentRules(new HashSet<>(departments));

        IssueStatus currentStatus = IssueStatus.fromText(oldStatus);

        AssignmentDecision decision = input.keepPending()
                ? rules.keepPending(currentStatus)
                : rules.assign(
                        currentStatus,
                        input.department(),
                        input.staffId(),
                        staff
                );

        if (decision.rejected()) {
            throw new ResponseStatusException(
                    HttpStatus.valueOf(decision.httpStatus()),
                    decision.message()
            );
        }

        // Save entered choices while keeping saved values for blank fields.
        int updated = jdbc.update("""
                UPDATE issue_reports
                SET final_category_id = COALESCE(?, final_category_id),
                    priority = COALESCE(?, priority),
                    department_id = COALESCE(?, department_id),
                    status = ?,
                    updated_at = strftime('%Y-%m-%d %H:%M', 'now')
                WHERE id = ?
                    AND status = ?
                """,
                categoryId,
                priority.isEmpty() ? null : priority,
                departmentId,
                decision.newStatus().displayName(),
                id,
                oldStatus
        );

        if (updated != 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "The report changed. Refresh before trying again."
            );
        }

        // Create an assignment only when a staff member is being assigned.
        if (decision.assigneeId() != null) {
            Long administratorId = getAdministratorId();

            jdbc.update("""
                    INSERT INTO assignments (
                        issue_report_id,
                        staff_user_id,
                        assigned_by
                    )
                    VALUES (?, ?, ?)
                    """, id, decision.assigneeId(), administratorId);

            // Notify both the student and the assigned staff member.
            for (Notification notification :
                    NotificationMessages.reportAssigned(
                            studentId,
                            decision.assigneeId(),
                            id)) {

                saveNotification(notification);
            }
        }

        return Map.of(
                "status", decision.newStatus().displayName(),
                "message", decision.message()
        );
    }
    
    // Close resolved work or return it to the assigned staff member.
    @Transactional
    @PatchMapping("/api/administrator/issues/{id}/resolution")
    public Map<String, String> reviewResolution(
            @PathVariable("id") long id,
            @RequestBody ResolutionInput input) {

        requireAdministrator();

        if (!"Closed".equals(input.status())
                && !"In Progress".equals(input.status())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Choose Close report or Return for more work."
            );
        }

        String note = input.note() == null ? "" : input.note().trim();

        if (note.length() > 2000
                || ("In Progress".equals(input.status()) && note.isEmpty())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Use up to 2000 characters. Explain any return for more work."
            );
        }

        Long administratorId = getAdministratorId();

        List<Map<String, Object>> reports = jdbc.queryForList("""
                SELECT
                    report.student_id,
                    report.status,
                    assignment.staff_user_id AS assignedStaffId
                FROM issue_reports AS report
                LEFT JOIN assignments AS assignment
                    ON assignment.issue_report_id = report.id
                    AND assignment.ended_at IS NULL
                WHERE report.id = ?
                """, id);

        if (reports.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Request not found"
            );
        }

        Map<String, Object> report = reports.get(0);

        long studentId = ((Number) report.get("student_id")).longValue();
        Number assignedStaff = (Number) report.get("assignedStaffId");

        Long staffId = assignedStaff == null
                ? null
                : assignedStaff.longValue();

        IssueStatus current =
                IssueStatus.fromText((String) report.get("status"));

        IssueStatus requested = IssueStatus.fromText(input.status());

        // Only resolved reports belong in resolution review.
        if (current != IssueStatus.RESOLVED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This report is no longer awaiting resolution review."
            );
        }

        if (requested == IssueStatus.IN_PROGRESS && staffId == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This report has no current staff assignment."
            );
        }

        // Reuse the existing administrator workflow rules.
        TransitionResult decision = StatusWorkflow.check(
                current,
                requested,
                new Actor(administratorId, Role.ADMINISTRATOR),
                staffId
        );

        if (!decision.allowed()) {
            throw new ResponseStatusException(
                    HttpStatus.valueOf(decision.httpStatus()),
                    decision.message()
            );
        }

        int updated = jdbc.update("""
                UPDATE issue_reports
                SET status = ?,
                    updated_at = strftime('%Y-%m-%d %H:%M', 'now')
                WHERE id = ?
                    AND status = 'Resolved'
                """, requested.displayName(), id);

        if (updated != 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "The report changed. Refresh before trying again."
            );
        }

        // Preserve the repair note and record the administrator's decision.
        String updateText = requested == IssueStatus.CLOSED
                ? "Report closed." + (note.isEmpty() ? "" : " " + note)
                : "Returned for more work: " + note;

        jdbc.update("""
                INSERT INTO messages (
                    issue_report_id,
                    author_id,
                    type,
                    body
                )
                VALUES (?, ?, 'update', ?)
                """, id, administratorId, updateText);

        // Notify the student about the status change.
        Notification notification = NotificationMessages.statusChanged(
                studentId,
                id,
                current,
                requested
        );

        saveNotification(notification);

        // Tell the assigned staff member when further work is needed.
        if (requested == IssueStatus.IN_PROGRESS) {
            jdbc.update("""
                    INSERT INTO notifications (
                        recipient_id,
                        issue_report_id,
                        body
                    )
                    VALUES (?, ?, ?)
                    """,
                    staffId,
                    id,
                    "Report LF-" + id + " was returned for more work. " + note
            );
        }

        return Map.of(
                "status", requested.displayName(),
                "message", "Resolution review saved"
        );
    }

    // Serve an attached photo for administrator review.
    @GetMapping("/api/administrator/issues/{id}/attachment")
    public ResponseEntity<Resource> getReportAttachment(
            @PathVariable("id") long id) {

        requireAdministrator();

        List<Map<String, Object>> attachments = jdbc.queryForList("""
                SELECT storage_key, mime_type
                FROM attachments
                WHERE issue_report_id = ?
                """, id);

        if (attachments.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Attachment not found"
            );
        }

        Map<String, Object> attachment = attachments.get(0);

        Path uploadDirectory = Path.of("../../uploads")
                .toAbsolutePath()
                .normalize();

        Path photoPath = uploadDirectory
                .resolve((String) attachment.get("storage_key"))
                .normalize();

        if (!photoPath.startsWith(uploadDirectory)
                || !Files.isRegularFile(photoPath)
                || !Files.isReadable(photoPath)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Attachment not found"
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

    // Load the latest saved recommendation using the frontend's field names.
    private Map<String, Object> getLatestRecommendation(long reportId) {
        List<Map<String, Object>> recommendations = jdbc.queryForList("""
                SELECT
                    category.name AS category,
                    recommendation.suggested_priority AS priority,
                    department.name AS department,
                    recommendation.explanation
                FROM ai_recommendations AS recommendation
                JOIN categories AS category
                    ON category.id = recommendation.suggested_category_id
                LEFT JOIN departments AS department
                    ON department.id =
                        recommendation.suggested_department_id
                WHERE recommendation.issue_report_id = ?
                ORDER BY
                    recommendation.created_at DESC,
                    recommendation.id DESC
                LIMIT 1
                """, reportId);

        return recommendations.isEmpty()
                ? null
                : recommendations.get(0);
    }

    // Save a notification built by the existing notification module.
    private void saveNotification(Notification notification) {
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

    // Load the temporary administrator's ID.
    private Long getAdministratorId() {
        return jdbc.queryForObject("""
                SELECT id
                FROM users
                WHERE email = ?
                    AND role = 'Administrator'
                    AND active = 1
                """, Long.class, "plutarch@example.com");
    }

    // Check the temporary administrator until sign-in is connected.
    private void requireAdministrator() {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM users
                WHERE email = ?
                    AND role = 'Administrator'
                    AND active = 1
                """, Integer.class, "plutarch@example.com");

        if (count == null || count != 1) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Administrator account unavailable"
            );
        }
    }
}