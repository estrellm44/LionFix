package edu.psu.lionfix.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import edu.psu.lionfix.repository.NotificationRepository;

// Coordinate notification loading and read tracking.
@Service
public class NotificationService {

    private final NotificationRepository repository;
    private final CurrentUserService currentUser;

    public NotificationService(
            NotificationRepository repository,
            CurrentUserService currentUser) {

        this.repository = repository;
        this.currentUser = currentUser;
    }

    // Carry an operation failure back to the controller.
    public static class NotificationException extends RuntimeException {

        private final int statusCode;

        public NotificationException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }

        public int statusCode() {
            return statusCode;
        }
    }

    public List<Map<String, Object>> getStudentNotifications() {
        long accountId = currentUser.requireRole("Student").id();

        return repository.findNotifications(accountId, "Student");
    }

    public List<Map<String, Object>> getStaffNotifications() {
        long accountId = currentUser.requireRole("Staff").id();

        return repository.findNotifications(accountId, "Staff");
    }

    public Map<String, String> markStudentNotificationRead(long id) {
        long accountId = currentUser.requireRole("Student").id();

        return markNotificationRead(id, accountId, "Student");
    }

    public Map<String, String> markStaffNotificationRead(long id) {
        long accountId = currentUser.requireRole("Staff").id();

        return markNotificationRead(id, accountId, "Staff");
    }

    // Update only a notification belonging to the signed-in account.
    private Map<String, String> markNotificationRead(
            long id,
            long accountId,
            String role) {

        int updated = repository.markNotificationRead(id, accountId, role);

        if (updated != 1) {
            throw new NotificationException(
                    404,
                    "Notification not found"
            );
        }

        return Map.of("status", "Notification marked as read");
    }
}