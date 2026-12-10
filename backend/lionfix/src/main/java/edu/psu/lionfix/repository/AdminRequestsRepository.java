package edu.psu.lionfix.repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import notification.Notification;

// Database access for administrator report review.
@Repository
public class AdminRequestsRepository {

    private final JdbcTemplate jdbc;

    public AdminRequestsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Long> findAdministratorId(String email) {
        return jdbc.queryForList("""
                SELECT id
                FROM users
                WHERE email = ?
                    AND role = 'Administrator'
                    AND active = 1
                """, Long.class, email)
                .stream()
                .findFirst();
    }

    public List<Map<String, Object>> findReports() {
        return jdbc.queryForList("""
                SELECT
                    report.id,
                    report.description,
                    report.classifier_needs_review AS classifierNeedsReview,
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
                    progress.updated_at AS updatedTime,
                    report.priority,
                    progress.status AS status,
                    progress.resolution_note AS resolutionNote,
                    progress.primary_report_id AS primaryReportId,
                    department.name AS department,
                    assignment.staff_user_id AS assignedStaffId
                FROM issue_reports AS report
                JOIN report_progress AS progress
                    ON progress.report_id = report.id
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
    }

    public List<Map<String, Object>> findStaffAccounts() {
        return jdbc.queryForList("""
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
    }

    public Map<String, Object> findLatestRecommendation(long reportId) {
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

    public Optional<AttachmentData> findAttachment(long reportId) {
        return jdbc.query("""
                SELECT storage_key, mime_type
                FROM attachments
                WHERE issue_report_id = ?
                """,
                (row, rowNumber) -> new AttachmentData(
                        row.getString("storage_key"),
                        row.getString("mime_type")
                ),
                reportId
        ).stream().findFirst();
    }

    public record ResolutionData(
            long studentId,
            String status,
            Long staffId) {
    }

    public Optional<ResolutionData> findResolutionData(long reportId) {
        return jdbc.query("""
                SELECT
                    report.student_id,
                    report.status,
                    assignment.staff_user_id AS assignedStaffId
                FROM issue_reports AS report
                LEFT JOIN assignments AS assignment
                    ON assignment.issue_report_id = report.id
                    AND assignment.ended_at IS NULL
                    WHERE report.id = ?
                    AND NOT EXISTS (
                        SELECT 1
                        FROM duplicate_candidates AS duplicate
                        WHERE duplicate.candidate_report_id = report.id
                            AND duplicate.decision = 'Confirmed'
                    )    
                """,
                (row, rowNumber) -> {
                    Number staffId =
                            (Number) row.getObject("assignedStaffId");

                    return new ResolutionData(
                            row.getLong("student_id"),
                            row.getString("status"),
                            staffId == null ? null : staffId.longValue()
                    );
                },
                reportId
        ).stream().findFirst();
    }

    public int updateResolvedStatus(long reportId, String status) {
        return jdbc.update("""
                UPDATE issue_reports
                SET status = ?,
                    updated_at = strftime('%Y-%m-%d %H:%M', 'now')
                WHERE id = ?
                    AND status = 'Resolved'
                    AND NOT EXISTS (
                        SELECT 1
                        FROM duplicate_candidates AS duplicate
                        WHERE duplicate.candidate_report_id = issue_reports.id
                            AND duplicate.decision = 'Confirmed'
                    )        
                """, status, reportId);
    }

    public void insertUpdate(
            long reportId,
            long authorId,
            String text) {

        jdbc.update("""
                INSERT INTO messages (
                    issue_report_id,
                    author_id,
                    type,
                    body
                )
                VALUES (?, ?, 'update', ?)
                """, reportId, authorId, text);
    }

    public void insertNotification(Notification notification) {
        insertNotification(
                notification.recipientId(),
                notification.issueReportId(),
                notification.body()
        );
    }

    public void insertNotification(
            long recipientId,
            long reportId,
            String body) {

        jdbc.update("""
                INSERT INTO notifications (
                    recipient_id,
                    issue_report_id,
                    body
                )
                VALUES (?, ?, ?)
                """, recipientId, reportId, body);
    }
}