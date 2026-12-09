package edu.psu.lionfix.service;

import java.util.Map;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.psu.lionfix.dto.AccountActiveRequest;
import edu.psu.lionfix.dto.StaffRequest;
import edu.psu.lionfix.repository.StaffAccountsRepository;

// Apply staff account creation, editing, and activation rules.
@Service
public class StaffAccountsService {

    private final StaffAccountsRepository repository;

    public StaffAccountsService(StaffAccountsRepository repository) {
        this.repository = repository;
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

    // Save the shared account and staff details together.
    @Transactional
    public Map<String, Object> createStaff(StaffRequest input) {
        requireAdministrator();

        long departmentId = requireDepartmentId(input.department());
        checkEmailAvailable(input.email(), null);

        try {
            long userId = repository.insertAccount(
                    input.name(),
                    input.email()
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

    private void requireAdministrator() {
        if (!repository.administratorExists("plutarch@example.com")) {
            throw new StaffAccountException(
                    403,
                    "Administrator account unavailable"
            );
        }
    }
}