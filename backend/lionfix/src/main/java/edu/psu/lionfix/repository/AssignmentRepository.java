package edu.psu.lionfix.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import assignment.StaffMember;
import notification.Notification;

@Repository
public class AssignmentRepository {

    private final JdbcTemplate jdbc;

    public AssignmentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record ReportData(long studentId, String status) {
    }

    // Find the temporary active administrator.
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

    public Optional<Long> findActiveCategoryId(String name) {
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

    public Optional<ReportData> findReport(long id) {
        return jdbc.query("""
                SELECT student_id, status
                FROM issue_reports
                WHERE id = ?
                """,
                (row, rowNumber) -> new ReportData(
                        row.getLong("student_id"),
                        row.getString("status")
                ),
                id
        ).stream().findFirst();
    }

    // Find the primary report when this report is a confirmed duplicate.
    public Optional<Long> findConfirmedPrimaryId(long reportId) {
        return jdbc.queryForList("""
                SELECT issue_report_id
                FROM duplicate_candidates
                WHERE candidate_report_id = ?
                    AND decision = 'Confirmed'
                ORDER BY id
                LIMIT 1
                """, Long.class, reportId)
                .stream()
                .findFirst();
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

    public List<StaffMember> findStaffMembers() {
        return jdbc.query("""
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
    }

    public List<String> findDepartmentNames() {
        return jdbc.queryForList(
                "SELECT name FROM departments",
                String.class
        );
    }

    // Preserve saved classification values when a submitted choice is blank.
    public int updateReport(
            long reportId,
            Long categoryId,
            String priority,
            Long departmentId,
            String newStatus,
            String oldStatus) {

        return jdbc.update("""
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
                priority,
                departmentId,
                newStatus,
                reportId,
                oldStatus
        );
    }

    public void insertAssignment(
            long reportId,
            long staffId,
            long administratorId) {

        jdbc.update("""
                INSERT INTO assignments (
                    issue_report_id,
                    staff_user_id,
                    assigned_by
                )
                VALUES (?, ?, ?)
                """, reportId, staffId, administratorId);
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
}