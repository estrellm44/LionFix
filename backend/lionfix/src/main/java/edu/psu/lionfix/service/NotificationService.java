package edu.psu.lionfix.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import edu.psu.lionfix.repository.NotificationRepository;

// Coordinate notification loading and read tracking.
@Service
public class NotificationService {

    private static final String STUDENT_EMAIL = "katniss@example.com";
    private static final String STAFF_EMAIL = "haymitch@example.com";

    private final NotificationRepository repository;

    public NotificationService(NotificationRepository repository) {
        this.repository = repository;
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
        return repository.findNotifications(
                STUDENT_EMAIL,
                "Student"
        );
    }

    public List<Map<String, Object>> getStaffNotifications() {
        return repository.findNotifications(
                STAFF_EMAIL,
                "Staff"
        );
    }

    public Map<String, String> markStudentNotificationRead(long id) {
        return markNotificationRead(id, STUDENT_EMAIL, "Student");
    }

    public Map<String, String> markStaffNotificationRead(long id) {
        return markNotificationRead(id, STAFF_EMAIL, "Staff");
    }

    // Update only a notification belonging to the selected account.
    private Map<String, String> markNotificationRead(
            long id,
            String email,
            String role) {

        int updated = repository.markNotificationRead(id, email, role);

        if (updated != 1) {
            throw new NotificationException(
                    404,
                    "Notification not found"
            );
        }

        return Map.of("status", "Notification marked as read");
    }
}