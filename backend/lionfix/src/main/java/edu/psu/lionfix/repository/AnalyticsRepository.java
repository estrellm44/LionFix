package edu.psu.lionfix.repository;

import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

// Read report counts and time from submission to the first staff start.
@Repository
public class AnalyticsRepository {

    private final JdbcTemplate jdbc;

    public AnalyticsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Object> findOverview(
            String monthStart,
            String nextMonthStart) {

        return jdbc.queryForMap("""
                WITH history_times AS (
                    SELECT
                        issue_report_id,
                        MIN(
                            CASE WHEN new_status = 'Submitted'
                                AND previous_status IS NULL
                                THEN unixepoch(changed_at)
                            END
                        ) AS submitted_at,
                        MIN(
                            CASE WHEN new_status = 'In Progress'
                                THEN unixepoch(changed_at)
                            END
                        ) AS first_response_at
                    FROM status_history
                    GROUP BY issue_report_id
                ),
                report_data AS (
                    SELECT
                        report.id,
                        report.created_at,
                        progress.status,
                        progress.primary_report_id,
                        COALESCE(
                            history.submitted_at,
                            unixepoch(report.created_at)
                        ) AS submitted_at,
                        history.first_response_at
                    FROM issue_reports AS report
                    JOIN report_progress AS progress
                        ON progress.report_id = report.id
                    LEFT JOIN history_times AS history
                        ON history.issue_report_id = report.id
                )
                SELECT
                    COUNT(*) AS totalReports,
                    COALESCE(SUM(
                        CASE WHEN created_at >= ?
                            AND created_at < ?
                            THEN 1 ELSE 0
                        END
                    ), 0) AS reportsThisMonth,
                    COALESCE(SUM(
                        CASE WHEN primary_report_id IS NULL
                            THEN 1 ELSE 0
                        END
                    ), 0) AS primaryReports,
                    COALESCE(SUM(
                        CASE WHEN primary_report_id IS NULL
                            AND status IN ('Resolved', 'Closed')
                            THEN 1 ELSE 0
                        END
                    ), 0) AS resolvedReports,
                    COUNT(
                        CASE WHEN primary_report_id IS NULL
                            AND first_response_at >= submitted_at
                            THEN 1
                        END
                    ) AS responseSampleSize,
                    AVG(
                        CASE WHEN primary_report_id IS NULL
                            AND first_response_at >= submitted_at
                            THEN (first_response_at - submitted_at) / 3600.0
                        END
                    ) AS averageResponseHours
                FROM report_data
                """,
                monthStart,
                nextMonthStart
        );
    }
}