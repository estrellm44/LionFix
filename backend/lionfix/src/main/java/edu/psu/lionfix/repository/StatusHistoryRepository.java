package edu.psu.lionfix.repository;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

// Store status changes within the calling service's transaction.
@Repository
public class StatusHistoryRepository {

    private final JdbcTemplate jdbc;

    public StatusHistoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void recordChange(
            long reportId,
            String previousStatus,
            String newStatus,
            long changedBy) {

        jdbc.update("""
                INSERT INTO status_history (
                    issue_report_id,
                    previous_status,
                    new_status,
                    changed_by
                )
                VALUES (?, ?, ?, ?)
                """,
                reportId,
                previousStatus,
                newStatus,
                changedBy
        );
    }

    // Return status changes without exposing account details.
    public List<Map<String, Object>> findHistory(long reportId) {
        return jdbc.queryForList("""
                SELECT
                    history.id,
                    history.previous_status AS previousStatus,
                    history.new_status AS newStatus,
                    strftime(
                        '%Y-%m-%dT%H:%M:%SZ',
                        history.changed_at
                    ) AS changedAt
                FROM status_history AS history
                WHERE history.issue_report_id = ?
                ORDER BY history.id
                """, reportId);
    }

}

