package edu.psu.lionfix.service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.psu.lionfix.dto.AccountActiveRequest;
import edu.psu.lionfix.dto.StudentRequest;
import edu.psu.lionfix.repository.StudentAccountsRepository;

// Apply student account creation, editing, and activation rules.
@Service
public class StudentAccountsService {

    private final StudentAccountsRepository repository;
    private final CurrentUserService currentUser;
    private final PasswordEncoder passwordEncoder;

    public StudentAccountsService(
            StudentAccountsRepository repository,
            CurrentUserService currentUser,
            PasswordEncoder passwordEncoder) {

        this.repository = repository;
        this.currentUser = currentUser;
        this.passwordEncoder = passwordEncoder;
    }

    public static class StudentAccountException extends RuntimeException {

        private final int statusCode;

        public StudentAccountException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }

        public int statusCode() {
            return statusCode;
        }
    }

    public List<Map<String, Object>> getStudents() {
        requireAdministrator();

        List<Map<String, Object>> students = repository.findStudents();

        // Convert SQLite's 0/1 values into frontend booleans.
        for (Map<String, Object> student : students) {
            Number active = (Number) student.get("active");
            student.put("active", active.intValue() == 1);
        }

        return students;
    }

    // Save the account with its encoded initial password.
    @Transactional
    public Map<String, Object> createStudent(StudentRequest input) {
        requireAdministrator();
        checkEmailAvailable(input.email(), null);

        String password = input.password();

        if (password == null
                || password.isBlank()
                || password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {

            throw new StudentAccountException(
                    400,
                    "Enter a password of at least 12 characters "
                            + "and no more than 72 UTF-8 bytes."
            );
        }

        String passwordHash = passwordEncoder.encode(password);

        try {
            long studentId = repository.insertStudent(
                    input.name(),
                    input.email(),
                    passwordHash
            );

            return Map.of(
                    "id", studentId,
                    "message", "Student account created"
            );
        } catch (DuplicateKeyException exception) {
            throw new StudentAccountException(
                    409,
                    "An account already uses this email."
            );
        }
    }

    // Update account details while preserving the role and password.
    @Transactional
    public Map<String, String> updateStudent(
            long id,
            StudentRequest input) {

        requireAdministrator();
        requireStudent(id);
        checkEmailAvailable(input.email(), id);

        try {
            repository.updateStudent(
                    id,
                    input.name(),
                    input.email()
            );
        } catch (DuplicateKeyException exception) {
            throw new StudentAccountException(
                    409,
                    "An account already uses this email."
            );
        }

        return Map.of("message", "Student account updated");
    }

    // Preserve existing reports and conversations when account status changes.
    @Transactional
    public Map<String, String> setStudentActive(
            long id,
            AccountActiveRequest input) {

        requireAdministrator();
        requireStudent(id);

        if (input.active() == null) {
            throw new StudentAccountException(
                    400,
                    "Choose an active account status."
            );
        }

        repository.updateActive(id, input.active());

        return Map.of(
                "message", input.active()
                        ? "Student account activated"
                        : "Student account deactivated"
        );
    }

    private void requireStudent(long id) {
        if (!repository.studentExists(id)) {
            throw new StudentAccountException(
                    404,
                    "Student account not found"
            );
        }
    }

    // Email addresses must be unique across every account role.
    private void checkEmailAvailable(String email, Long excludedId) {
        boolean alreadyUsed = repository.findAccountIdsByEmail(email)
                .stream()
                .anyMatch(id -> !id.equals(excludedId));

        if (alreadyUsed) {
            throw new StudentAccountException(
                    409,
                    "An account already uses this email."
            );
        }
    }

    // Verify the signed-in administrator's current role and account status.
    private void requireAdministrator() {
        currentUser.requireRole("Administrator");
    }
}