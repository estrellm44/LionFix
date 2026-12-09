package edu.psu.lionfix;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import triage.DuplicateCandidate;
import triage.IClassifier;
import triage.Issue;
import triage.RuleBasedClassifier;
import workflow.IssueStatus;

// Find possible duplicates and save administrator decisions.
@RestController
public class DuplicatesController {

    private final JdbcTemplate jdbc;
    private final IClassifier classifier = new RuleBasedClassifier();

    public DuplicatesController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record DuplicateDecisionInput(String decision) {
    }

    // Find matching reports and return this report's duplicate candidates.
    @Transactional
    @PostMapping("/api/administrator/issues/{id}/duplicates")
    public List<Map<String, Object>> findDuplicates(
            @PathVariable("id") long id) {

        requireAdministrator();

        // Read the fields required by the existing duplicate detector.
        List<Issue> issues = jdbc.query("""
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

        Issue selectedIssue = issues.stream()
                .filter(issue -> issue.id() == id)
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Request not found"
                ));

        // Detect new candidates only while the selected report is open.
        if (selectedIssue.isOpen()) {
            List<DuplicateCandidate> candidates =
                    classifier.findDuplicateCandidates(
                            selectedIssue,
                            issues
                    );

            for (DuplicateCandidate candidate : candidates) {
                // Store each pair once without replacing a previous decision.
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
                        """,
                        candidate.issueReportId(),
                        candidate.candidateReportId()
                );
            }
        }

        // A saved pair can be viewed from either report.
        // Show pending suggestions first, followed by previous decisions.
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
                """, id, id, id);
    }

    // Confirm or dismiss a saved candidate without changing either report.
    @Transactional
    @PatchMapping(
            "/api/administrator/issues/{id}/duplicates/{candidateId}"
    )
    public Map<String, String> saveDuplicateDecision(
            @PathVariable("id") long id,
            @PathVariable("candidateId") long candidateId,
            @RequestBody DuplicateDecisionInput input) {

        requireAdministrator();

        if (!"Confirmed".equals(input.decision())
                && !"Dismissed".equals(input.decision())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Choose Confirmed or Dismissed."
            );
        }

        Long administratorId = jdbc.queryForObject("""
                SELECT id
                FROM users
                WHERE email = ?
                    AND role = 'Administrator'
                    AND active = 1
                """, Long.class, "plutarch@example.com");

        int updated = jdbc.update("""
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
                input.decision(),
                administratorId,
                candidateId,
                id,
                id
        );

        if (updated != 1) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Duplicate candidate not found"
            );
        }

        return Map.of(
                "decision", input.decision(),
                "message", "Confirmed".equals(input.decision())
                        ? "Reports linked. Both reports will continue."
                        : "Marked as not a duplicate."
        );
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