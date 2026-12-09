package edu.psu.lionfix;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

// Create and update staff accounts stored in SQLite.
@RestController
public class StaffAccountsController {

    private final JdbcTemplate jdbc;

    public StaffAccountsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Trim input before validating or saving it.
    public record StaffInput(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank String department) {

        public StaffInput {
            name = name == null ? "" : name.trim();

            email = email == null
                    ? ""
                    : email.trim().toLowerCase(Locale.ROOT);

            department = department == null ? "" : department.trim();
        }
    }

    public record ActiveInput(Boolean active) {
    }

    // Save the shared account and staff details together.
    @Transactional
    @PostMapping("/api/administrator/staff")
    public Map<String, Object> createStaff(
            @Valid @RequestBody StaffInput input) {

        requireAdministrator();

        long departmentId = findDepartmentId(input.department());
        checkEmailAvailable(input.email(), null);

        try {
            Long userId = jdbc.queryForObject("""
                    INSERT INTO users (name, email, role, active)
                    VALUES (?, ?, 'Staff', 1)
                    RETURNING id
                    """, Long.class, input.name(), input.email());

            jdbc.update("""
                    INSERT INTO staff_members (
                        user_id,
                        department_id,
                        available
                    )
                    VALUES (?, ?, 1)
                    """, userId, departmentId);

            return Map.of(
                    "id", userId,
                    "message", "Staff account created"
            );
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An account already uses this email."
            );
        }
    }

    // Update an existing staff member without changing their role.
    @Transactional
    @PutMapping("/api/administrator/staff/{id}")
    public Map<String, String> updateStaff(
            @PathVariable("id") long id,
            @Valid @RequestBody StaffInput input) {

        requireAdministrator();

        Map<String, Object> staff = requireStaff(id);
        long departmentId = findDepartmentId(input.department());

        Number currentDepartment =
                (Number) staff.get("department_id");

        boolean departmentChanged = currentDepartment == null
                || currentDepartment.longValue() != departmentId;

        if (departmentChanged && hasOpenAssignments(id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This staff member has open assignments. "
                            + "Complete those reports before changing departments."
            );
        }

        checkEmailAvailable(input.email(), id);

        try {
            jdbc.update("""
                    UPDATE users
                    SET name = ?, email = ?
                    WHERE id = ?
                        AND role = 'Staff'
                    """, input.name(), input.email(), id);

            jdbc.update("""
                    UPDATE staff_members
                    SET department_id = ?
                    WHERE user_id = ?
                    """, departmentId, id);
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An account already uses this email."
            );
        }

        return Map.of("message", "Staff account updated");
    }

    // Activate or deactivate an account without deleting its history.
    @Transactional
    @PatchMapping("/api/administrator/staff/{id}/active")
    public Map<String, String> setStaffActive(
            @PathVariable("id") long id,
            @RequestBody ActiveInput input) {

        requireAdministrator();
        requireStaff(id);

        if (input.active() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Choose an active account status."
            );
        }

        if (!input.active() && hasOpenAssignments(id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This staff member has open assignments. "
                            + "Complete those reports before deactivating the account."
            );
        }

        jdbc.update("""
                UPDATE users
                SET active = ?
                WHERE id = ?
                    AND role = 'Staff'
                """, input.active() ? 1 : 0, id);

        return Map.of(
                "message", input.active()
                        ? "Staff account activated"
                        : "Staff account deactivated"
        );
    }

    // Confirm that this ID belongs to an existing staff account.
    private Map<String, Object> requireStaff(long id) {
        List<Map<String, Object>> accounts = jdbc.queryForList("""
                SELECT staff.department_id
                FROM staff_members AS staff
                JOIN users AS account
                    ON account.id = staff.user_id
                WHERE account.id = ?
                    AND account.role = 'Staff'
                """, id);

        if (accounts.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Staff account not found"
            );
        }

        return accounts.get(0);
    }

    private long findDepartmentId(String department) {
        List<Long> ids = jdbc.queryForList("""
                SELECT id
                FROM departments
                WHERE name = ? COLLATE NOCASE
                """, Long.class, department);

        if (ids.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Choose a valid department."
            );
        }

        return ids.get(0);
    }

    // Email addresses must be unique across students, staff, and administrators.
    private void checkEmailAvailable(String email, Long excludedId) {
        List<Long> ids = jdbc.queryForList("""
                SELECT id
                FROM users
                WHERE email = ? COLLATE NOCASE
                """, Long.class, email);

        boolean alreadyUsed = ids.stream().anyMatch(
                id -> !id.equals(excludedId)
        );

        if (alreadyUsed) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An account already uses this email."
            );
        }
    }

    // Resolved reports still count as open until an administrator closes them.
    private boolean hasOpenAssignments(long staffId) {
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