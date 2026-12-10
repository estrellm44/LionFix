package edu.psu.lionfix.repository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import duplicate.DuplicateDecision;
import duplicate.DuplicateRecord;
import triage.Issue;
import workflow.IssueStatus;

// Load reports and store duplicate candidate decisions.
@Repository
public class DuplicatesRepository {

    private final JdbcTemplate jdbc;

    public DuplicatesRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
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
                    duplicate.similarity,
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
                    duplicate.similarity DESC,
                    duplicate.id DESC
                """, reportId, reportId, reportId);
    }

    // Load the saved record expected by the teammate's review rules.
    public Optional<DuplicateRecord> findCandidate(
            long reportId,
            long candidateId) {

        List<DuplicateRecord> candidates = jdbc.query("""
                SELECT
                    id,
                    issue_report_id,
                    candidate_report_id,
                    decision,
                    reviewed_by,
                    strftime(
                        '%Y-%m-%dT%H:%M:%fZ',
                        reviewed_at
                    ) AS reviewedAt
                FROM duplicate_candidates
                WHERE id = ?
                    AND (
                        issue_report_id = ?
                        OR candidate_report_id = ?
                    )
                """,
                (row, rowNumber) -> {
                    long reviewerId = row.getLong("reviewed_by");
                    Long reviewedBy = row.wasNull() ? null : reviewerId;

                    String reviewedAt = row.getString("reviewedAt");

                    return new DuplicateRecord(
                            row.getLong("id"),
                            row.getLong("issue_report_id"),
                            row.getLong("candidate_report_id"),
                            DuplicateDecision.fromText(
                                    row.getString("decision")
                            ),
                            reviewedBy,
                            reviewedAt == null
                                    ? null
                                    : Instant.parse(reviewedAt)
                    );
                },
                candidateId,
                reportId,
                reportId
        );

        return candidates.stream().findFirst();
    }

    public Optional<IssueStatus> findReportStatus(long reportId) {
        List<String> statuses = jdbc.queryForList("""
                SELECT status
                FROM issue_reports
                WHERE id = ?
                """, String.class, reportId);

        return statuses.stream()
                .findFirst()
                .map(IssueStatus::fromText);
    }

    public boolean hasCurrentAssignment(long reportId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM assignments
                WHERE issue_report_id = ?
                    AND ended_at IS NULL
                """, Integer.class, reportId);

        return count != null && count > 0;
    }

    public boolean hasConfirmedPrimary(long reportId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM duplicate_candidates
                WHERE candidate_report_id = ?
                    AND decision = 'Confirmed'
                """, Integer.class, reportId);

        return count != null && count > 0;
    }

    // Save the reviewed record only while its decision remains Pending.
    public int saveDecision(DuplicateRecord record) {
        return jdbc.update("""
                UPDATE duplicate_candidates
                SET decision = ?,
                    reviewed_by = ?,
                    reviewed_at = ?
                WHERE id = ?
                    AND issue_report_id = ?
                    AND candidate_report_id = ?
                    AND decision = 'Pending'
                """,
                record.decision().displayName(),
                record.reviewedBy(),
                record.reviewedAt().toString(),
                record.id(),
                record.primaryReportId(),
                record.duplicateReportId()
        );
    }
}
