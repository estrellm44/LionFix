package edu.psu.lionfix.repository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import triage.Issue;
import workflow.IssueStatus;

// Load reports and store duplicate candidate decisions.
@Repository
public class DuplicatesRepository {

    private final JdbcTemplate jdbc;

    public DuplicatesRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Long> findAdministratorId(String email) {
        List<Long> ids = jdbc.queryForList("""
                SELECT id
                FROM users
                WHERE email = ?
                    AND role = 'Administrator'
                    AND active = 1
                """, Long.class, email);

        return ids.stream().findFirst();
    }

    // Read the fields required by the existing duplicate detector.
    public List<Issue> findIssues() {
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

    // Store each pair once while preserving any previous decision.
    public void insertCandidate(
            long issueReportId,
            long candidateReportId) {

        jdbc.update("""
                INSERT INTO duplicate_candidates (
                    issue_report_id,
                    candidate_report_id
                )
                VALUES (?, ?)
                ON CONFLICT (
                    issue_report_id,
                    candidate_report_id
                ) DO NOTHING
                """, issueReportId, candidateReportId);
    }

    // Return saved pairs from either report's perspective.
    public List<Map<String, Object>> findCandidates(long reportId) {
        return jdbc.queryForList("""
                SELECT
                    duplicate.id AS candidateId,
                    duplicate.decision,
                    other.id AS requestId,
                    other.description,
                    other.additional_comments AS additionalComments,
                    other.status,
                    location.campus,
                    location.building,
                    location.specific_location,
                    COALESCE(
                        final_category.name,
                        student_category.name
                    ) AS category
                FROM duplicate_candidates AS duplicate
                JOIN issue_reports AS other
                    ON other.id = CASE
                        WHEN duplicate.issue_report_id = ?
                            THEN duplicate.candidate_report_id
                        ELSE duplicate.issue_report_id
                    END
                JOIN locations AS location
                    ON location.id = other.location_id
                JOIN categories AS student_category
                    ON student_category.id = other.student_category_id
                LEFT JOIN categories AS final_category
                    ON final_category.id = other.final_category_id
                WHERE duplicate.issue_report_id = ?
                    OR duplicate.candidate_report_id = ?
                ORDER BY
                    CASE duplicate.decision
                        WHEN 'Pending' THEN 0
                        WHEN 'Confirmed' THEN 1
                        ELSE 2
                    END,
                    duplicate.id DESC
                """, reportId, reportId, reportId);
    }

    public int updateDecision(
            long reportId,
            long candidateId,
            String decision,
            long administratorId) {

        return jdbc.update("""
                UPDATE duplicate_candidates
                SET decision = ?,
                    reviewed_by = ?,
                    reviewed_at = CURRENT_TIMESTAMP
                WHERE id = ?
                    AND (
                        issue_report_id = ?
                        OR candidate_report_id = ?
                    )
                """,
                decision,
                administratorId,
                candidateId,
                reportId,
                reportId
        );
    }
}