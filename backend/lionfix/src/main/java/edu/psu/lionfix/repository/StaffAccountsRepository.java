package edu.psu.lionfix.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

// Read and save staff account data.
@Repository
public class StaffAccountsRepository {

    private final JdbcTemplate jdbc;

    public StaffAccountsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record StaffAccount(Long departmentId) {
    }

    public Optional<StaffAccount> findStaff(long id) {
        List<StaffAccount> accounts = jdbc.query("""
                SELECT staff.department_id
                FROM staff_members AS staff
                JOIN users AS account
                    ON account.id = staff.user_id
                WHERE account.id = ?
                    AND account.role = 'Staff'
                """,
                (row, rowNumber) -> {
                    long departmentId = row.getLong("department_id");

                    return new StaffAccount(
                            row.wasNull() ? null : departmentId
                    );
                },
                id
        );

        return accounts.stream().findFirst();
    }

    public Optional<Long> findDepartmentId(String department) {
        List<Long> ids = jdbc.queryForList("""
                SELECT id
                FROM departments
                WHERE name = ? COLLATE NOCASE
                """, Long.class, department);

        return ids.stream().findFirst();
    }

    public List<Long> findAccountIdsByEmail(String email) {
        return jdbc.queryForList("""
                SELECT id
                FROM users
                WHERE email = ? COLLATE NOCASE
                """, Long.class, email);
    }

    // Resolved reports remain open until an administrator closes them.
    public boolean hasOpenAssignments(long staffId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM assignments AS assignment
                JOIN issue_reports AS report
                    ON report.id = assignment.issue_report_id
                WHERE assignment.staff_user_id = ?
                    AND assignment.ended_at IS NULL
                    AND report.status <> 'Closed'
                """, Integer.class, staffId);

        return count != null && count > 0;
    }

    // Receive an already encoded password from the service.
    public long insertAccount(
            String name,
            String email,
            String passwordHash) {

        Long id = jdbc.queryForObject("""
                INSERT INTO users (
                    name,
                    email,
                    password_hash,
                    role,
                    active
                )
                VALUES (?, ?, ?, 'Staff', 1)
                RETURNING id
                """, Long.class, name, email, passwordHash);

        if (id == null) {
            throw new IllegalStateException(
                    "The staff account ID was not returned."
            );
        }

        return id;
    }

    public void insertStaffMember(long userId, long departmentId) {
        jdbc.update("""
                INSERT INTO staff_members (
                    user_id,
                    department_id,
                    available
                )
                VALUES (?, ?, 1)
                """, userId, departmentId);
    }

    // Editing account details preserves the existing password.
    public void updateAccount(long id, String name, String email) {
        jdbc.update("""
                UPDATE users
                SET name = ?, email = ?
                WHERE id = ?
                    AND role = 'Staff'
                """, name, email, id);
    }

    public void updateDepartment(long id, long departmentId) {
        jdbc.update("""
                UPDATE staff_members
                SET department_id = ?
                WHERE user_id = ?
                """, departmentId, id);
    }

    public void updateActive(long id, boolean active) {
        jdbc.update("""
                UPDATE users
                SET active = ?
                WHERE id = ?
                    AND role = 'Staff'
                """, active ? 1 : 0, id);
    }

    // Change availability without changing account access or assignments.
    public int updateAvailability(long id, boolean available) {
        return jdbc.update("""
                UPDATE staff_members
                SET available = ?
                WHERE user_id = ?
                    AND EXISTS (
                        SELECT 1
                        FROM users
                        WHERE users.id = staff_members.user_id
                            AND users.role = 'Staff'
                    )
                """, available ? 1 : 0, id);
    }
}