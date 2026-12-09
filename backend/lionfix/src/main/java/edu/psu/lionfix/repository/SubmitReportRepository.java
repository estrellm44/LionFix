package edu.psu.lionfix.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import notification.Notification;
import triage.Recommendation;
import validation.NewReport;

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

    public Optional<Long> findStudentId(String email) {
        return jdbc.queryForList("""
                SELECT id
                FROM users
                WHERE email = ?
                    AND role = 'Student'
                    AND active = 1
                """, Long.class, email)
                .stream()
                .findFirst();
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
}