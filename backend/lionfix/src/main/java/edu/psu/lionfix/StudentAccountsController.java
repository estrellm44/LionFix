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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.PostMapping;

// Load and update student accounts stored in SQLite.
@RestController
public class StudentAccountsController {

    private final JdbcTemplate jdbc;

    public StudentAccountsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Trim account details before validating and saving them.
    public record StudentInput(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 254) String email) {

        public StudentInput {
            name = name == null ? "" : name.trim();

            email = email == null
                    ? ""
                    : email.trim().toLowerCase(Locale.ROOT);
        }
    }

    public record ActiveInput(Boolean active) {
    }

    // Return student accounts for the administrator's table.
    @GetMapping("/api/administrator/students")
    public List<Map<String, Object>> getStudents() {
        requireAdministrator();

        List<Map<String, Object>> students = jdbc.queryForList("""
                SELECT id, name, email, active
                FROM users
                WHERE role = 'Student'
                ORDER BY name COLLATE NOCASE, id
                """);

        // Convert SQLite's 0/1 values into frontend booleans.
        for (Map<String, Object> student : students) {
            Number active = (Number) student.get("active");
            student.put("active", active.intValue() == 1);
        }

        return students;
    }

    // Create an active student account without affecting existing reports.
    @Transactional
    @PostMapping("/api/administrator/students")
    public Map<String, Object> createStudent(
            @Valid @RequestBody StudentInput input) {

        requireAdministrator();

        List<Long> matchingAccounts = jdbc.queryForList("""
                SELECT id
                FROM users
                WHERE email = ? COLLATE NOCASE
                """, Long.class, input.email());

        if (!matchingAccounts.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An account already uses this email."
            );
        }

        try {
            Long studentId = jdbc.queryForObject("""
                    INSERT INTO users (name, email, role, active)
                    VALUES (?, ?, 'Student', 1)
                    RETURNING id
                    """, Long.class, input.name(), input.email());

            return Map.of(
                    "id", studentId,
                    "message", "Student account created"
            );
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An account already uses this email."
            );
        }
    }

    // Update the student's details without changing their role or reports.
    @Transactional
    @PutMapping("/api/administrator/students/{id}")
    public Map<String, String> updateStudent(
            @PathVariable("id") long id,
            @Valid @RequestBody StudentInput input) {

        requireAdministrator();
        requireStudent(id);

        // Check email uniqueness across every account role.
        List<Long> matchingAccounts = jdbc.queryForList("""
                SELECT id
                FROM users
                WHERE email = ? COLLATE NOCASE
                    AND id <> ?
                """, Long.class, input.email(), id);

        if (!matchingAccounts.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An account already uses this email."
            );
        }

        try {
            jdbc.update("""
                    UPDATE users
                    SET name = ?, email = ?
                    WHERE id = ?
                        AND role = 'Student'
                    """, input.name(), input.email(), id);
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An account already uses this email."
            );
        }

        return Map.of("message", "Student account updated");
    }

    // Change account status while preserving reports and conversation history.
    @Transactional
    @PatchMapping("/api/administrator/students/{id}/active")
    public Map<String, String> setStudentActive(
            @PathVariable("id") long id,
            @RequestBody ActiveInput input) {

        requireAdministrator();
        requireStudent(id);

        if (input.active() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Choose an active account status."
            );
        }

        jdbc.update("""
                UPDATE users
                SET active = ?
                WHERE id = ?
                    AND role = 'Student'
                """, input.active() ? 1 : 0, id);

        return Map.of(
                "message", input.active()
                        ? "Student account activated"
                        : "Student account deactivated"
        );
    }

    // Confirm that the selected account belongs to a student.
    private void requireStudent(long id) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM users
                WHERE id = ?
                    AND role = 'Student'
                """, Integer.class, id);

        if (count == null || count != 1) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Student account not found"
            );
        }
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