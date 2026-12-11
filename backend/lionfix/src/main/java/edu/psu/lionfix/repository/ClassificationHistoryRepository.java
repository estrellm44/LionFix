package edu.psu.lionfix.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

// Preserve the saved classification after each administrator review.
@Repository
public class ClassificationHistoryRepository {

    private final JdbcTemplate jdbc;

    public ClassificationHistoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void recordDecision(
            long reportId,
            long administratorId,
            String source) {

        int inserted = jdbc.update("""
                INSERT INTO classification_history (
                    issue_report_id,
                    category_id,
                    priority,
                    department_id,
                    reviewed_by,
                    source
                )
                SELECT
                    id,
                    final_category_id,
                    priority,
                    department_id,
                    ?,
                    ?
                FROM issue_reports
                WHERE id = ?
                """,
                administratorId,
                source,
                reportId
        );

        if (inserted != 1) {
            throw new IllegalStateException(
                    "The classification decision could not be recorded."
            );
        }
    }
}