package edu.psu.lionfix.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import notification.Notification;
import triage.DuplicateCandidate;
import triage.Issue;
import triage.Recommendation;
import validation.NewReport;
import workflow.IssueStatus;

// Database access for report submission.
@Repository
public class SubmitReportRepository {

    private final JdbcTemplate jdbc;

    public SubmitReportRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<String> findActiveCategories() {
        return jdbc.queryForList(
                "SELECT name FROM categories WHERE active = 1",
                String.class
        );
    }

    public Optional<Long> findCategoryId(String name) {
        return jdbc.queryForList("""
                SELECT id
                FROM categories
                WHERE name = ? COLLATE NOCASE
                    AND active = 1
                """, Long.class, name)
                .stream()
                .findFirst();
    }

    public Optional<Long> findDepartmentId(String name) {
        return jdbc.queryForList("""
                SELECT id
                FROM departments
                WHERE name = ? COLLATE NOCASE
                """, Long.class, name)
                .stream()
                .findFirst();
    }

    public Long findOrCreateLocation(
            String campus,
            String building,
            String specificLocation) {

        jdbc.update("""
                INSERT INTO locations (
                    campus,
                    building,
                    specific_location
                )
                VALUES (?, ?, ?)
                ON CONFLICT (
                    campus, building, specific_location
                ) DO NOTHING
                """, campus, building, specificLocation);

        return jdbc.queryForObject("""
                SELECT id
                FROM locations
                WHERE campus = ?
                    AND building = ?
                    AND specific_location = ?
                """,
                Long.class,
                campus,
                building,
                specificLocation
        );
    }

    public Long insertReport(
            long studentId,
            long locationId,
            NewReport report,
            String observedAt,
            long categoryId) {

        return jdbc.queryForObject("""
                INSERT INTO issue_reports (
                    student_id,
                    location_id,
                    description,
                    additional_comments,
                    observed_at,
                    student_category_id,
                    created_at,
                    updated_at
                )
                VALUES (
                    ?, ?, ?, ?, ?, ?,
                    strftime('%Y-%m-%d %H:%M', 'now'),
                    strftime('%Y-%m-%d %H:%M', 'now')
                )
                RETURNING id
                """,
                Long.class,
                studentId,
                locationId,
                report.description(),
                report.comments(),
                observedAt,
                categoryId
        );
    }

    public void insertAttachment(
            long reportId,
            String filename,
            String storageKey,
            String mimeType,
            long sizeBytes) {

        jdbc.update("""
                INSERT INTO attachments (
                    issue_report_id,
                    original_filename,
                    storage_key,
                    mime_type,
                    size_bytes
                )
                VALUES (?, ?, ?, ?, ?)
                """,
                reportId,
                filename,
                storageKey,
                mimeType,
                sizeBytes
        );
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

    public void insertRecommendation(
            long reportId,
            long categoryId,
            Long departmentId,
            Recommendation recommendation) {

        jdbc.update("""
                INSERT INTO ai_recommendations (
                    issue_report_id,
                    suggested_category_id,
                    suggested_priority,
                    suggested_department_id,
                    explanation
                )
                VALUES (?, ?, ?, ?, ?)
                """,
                reportId,
                categoryId,
                recommendation.priority(),
                departmentId,
                recommendation.explanation()
        );
    }

    // Compare against open reports that are not already confirmed duplicates.
    public List<Issue> findOpenPrimaryIssues() {
        return jdbc.query("""
                SELECT
                    report.id,
                    report.description,
                    report.additional_comments,
                    location.building,
                    COALESCE(
                        final_category.name,
                        student_category.name
                    ) AS category,
                    report.status,
                    strftime(
                        '%Y-%m-%dT%H:%M:%fZ',
                        report.created_at
                    ) AS createdAt
                FROM issue_reports AS report
                JOIN locations AS location
                    ON location.id = report.location_id
                JOIN categories AS student_category
                    ON student_category.id = report.student_category_id
                LEFT JOIN categories AS final_category
                    ON final_category.id = report.final_category_id
                WHERE report.status IN (
                    'Submitted',
                    'Pending',
                    'Assigned',
                    'In Progress'
                )
                AND NOT EXISTS (
                    SELECT 1
                    FROM duplicate_candidates AS duplicate
                    WHERE duplicate.candidate_report_id = report.id
                        AND duplicate.decision = 'Confirmed'
                )
                """,
                (row, rowNumber) -> new Issue(
                        row.getLong("id"),
                        row.getString("description"),
                        row.getString("additional_comments"),
                        row.getString("building"),
                        row.getString("category"),
                        IssueStatus.fromText(row.getString("status")),
                        Instant.parse(row.getString("createdAt"))
                )
        );
    }

    // Store the score without replacing an existing review decision.
    public void insertDuplicateCandidate(DuplicateCandidate candidate) {
        jdbc.update("""
                INSERT INTO duplicate_candidates (
                    issue_report_id,
                    candidate_report_id,
                    similarity
                )
                VALUES (?, ?, ?)
                ON CONFLICT (
                    issue_report_id,
                    candidate_report_id
                ) DO UPDATE SET
                    similarity = COALESCE(
                        duplicate_candidates.similarity,
                        excluded.similarity
                    )
                """,
                candidate.issueReportId(),
                candidate.candidateReportId(),
                candidate.similarity()
        );
    }

    // Clear the flag only after a usable recommendation is saved.
    public void markRecommendationAvailable(long reportId) {
        int updated = jdbc.update("""
                UPDATE issue_reports
                SET classifier_needs_review = 0
                WHERE id = ?
                """, reportId);

        if (updated != 1) {
            throw new IllegalStateException(
                    "The report's classification review flag could not be updated."
            );
        }
    }
}