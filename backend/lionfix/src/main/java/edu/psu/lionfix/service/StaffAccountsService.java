package edu.psu.lionfix.service;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.psu.lionfix.dto.AccountActiveRequest;
import edu.psu.lionfix.dto.StaffRequest;
import edu.psu.lionfix.repository.StaffAccountsRepository;
import edu.psu.lionfix.dto.StaffAvailabilityRequest;

// Apply staff account creation, editing, and activation rules.
@Service
public class StaffAccountsService {

    private final StaffAccountsRepository repository;
    private final CurrentUserService currentUser;
    private final PasswordEncoder passwordEncoder;

    public StaffAccountsService(
            StaffAccountsRepository repository,
            CurrentUserService currentUser,
            PasswordEncoder passwordEncoder) {

        this.repository = repository;
        this.currentUser = currentUser;
        this.passwordEncoder = passwordEncoder;
    }

    public static class StaffAccountException extends RuntimeException {

        private final int statusCode;

        public StaffAccountException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }

        public int statusCode() {
            return statusCode;
        }
    }

    // Save the account, password hash, and staff details together.
    @Transactional
    public Map<String, Object> createStaff(StaffRequest input) {
        requireAdministrator();

        long departmentId = requireDepartmentId(input.department());
        checkEmailAvailable(input.email(), null);

        String password = input.password();

        if (password == null
                || password.isBlank()
                || password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {

            throw new StaffAccountException(
                    400,
                    "Enter a password of at least 12 characters "
                            + "and no more than 72 UTF-8 bytes."
            );
        }

        String passwordHash = passwordEncoder.encode(password);

        try {
            long userId = repository.insertAccount(
                    input.name(),
                    input.email(),
                    passwordHash
            );

            repository.insertStaffMember(userId, departmentId);

            return Map.of(
                    "id", userId,
                    "message", "Staff account created"
            );
        } catch (DuplicateKeyException exception) {
            throw new StaffAccountException(
                    409,
                    "An account already uses this email."
            );
        }
    }

    // Update account details while preserving the role and password.
    @Transactional
    public Map<String, String> updateStaff(
            long id,
            StaffRequest input) {

        requireAdministrator();

        StaffAccountsRepository.StaffAccount staff = requireStaff(id);
        long departmentId = requireDepartmentId(input.department());

        boolean departmentChanged = staff.departmentId() == null
                || staff.departmentId().longValue() != departmentId;

        if (departmentChanged && repository.hasOpenAssignments(id)) {
            throw new StaffAccountException(
                    409,
                    "This staff member has open assignments. "
                            + "Complete those reports before changing departments."
            );
        }

        checkEmailAvailable(input.email(), id);

        try {
            repository.updateAccount(id, input.name(), input.email());
            repository.updateDepartment(id, departmentId);
        } catch (DuplicateKeyException exception) {
            throw new StaffAccountException(
                    409,
                    "An account already uses this email."
            );
        }

        return Map.of("message", "Staff account updated");
    }

    // Change account status while preserving reports and history.
    @Transactional
    public Map<String, String> setStaffActive(
            long id,
            AccountActiveRequest input) {

        requireAdministrator();
        requireStaff(id);

        if (input.active() == null) {
            throw new StaffAccountException(
                    400,
                    "Choose an active account status."
            );
        }

        if (!input.active() && repository.hasOpenAssignments(id)) {
            throw new StaffAccountException(
                    409,
                    "This staff member has open assignments. "
                            + "Complete those reports before deactivating the account."
            );
        }

        repository.updateActive(id, input.active());

        return Map.of(
                "message", input.active()
                        ? "Staff account activated"
                        : "Staff account deactivated"
        );
    }

    // Unavailable staff retain access to their current reports.
    @Transactional
    public Map<String, String> setStaffAvailability(
            long id,
            StaffAvailabilityRequest input) {

        requireAdministrator();
        requireStaff(id);

        if (input == null || input.available() == null) {
            throw new StaffAccountException(
                    400,
                    "Choose an availability status."
            );
        }

        int updated = repository.updateAvailability(
                id,
                input.available()
        );

        if (updated != 1) {
            throw new StaffAccountException(
                    409,
                    "The staff account changed. Refresh before trying again."
            );
        }

        return Map.of(
                "message", input.available()
                        ? "Staff member is available for new assignments"
                        : "Staff member is unavailable for new assignments"
        );
    }    

    private StaffAccountsRepository.StaffAccount requireStaff(long id) {
        return repository.findStaff(id)
                .orElseThrow(() -> new StaffAccountException(
                        404,
                        "Staff account not found"
                ));
    }

    private long requireDepartmentId(String department) {
        return repository.findDepartmentId(department)
                .orElseThrow(() -> new StaffAccountException(
                        400,
                        "Choose a valid department."
                ));
    }

    // Email addresses must be unique across every account role.
    private void checkEmailAvailable(String email, Long excludedId) {
        boolean alreadyUsed = repository.findAccountIdsByEmail(email)
                .stream()
                .anyMatch(id -> !id.equals(excludedId));

        if (alreadyUsed) {
            throw new StaffAccountException(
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