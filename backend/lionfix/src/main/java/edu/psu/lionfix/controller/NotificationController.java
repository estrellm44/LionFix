package edu.psu.lionfix.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import edu.psu.lionfix.service.NotificationService;

// Handle notification requests from student and staff pages.
@RestController
public class NotificationController {

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping("/api/student/notifications")
    public List<Map<String, Object>> getStudentNotifications() {
        return service.getStudentNotifications();
    }

    @PatchMapping("/api/student/notifications/{id}/read")
    public Map<String, String> markStudentNotificationRead(
            @PathVariable("id") long id) {

        return service.markStudentNotificationRead(id);
    }

    @GetMapping("/api/staff/notifications")
    public List<Map<String, Object>> getStaffNotifications() {
        return service.getStaffNotifications();
    }

    @PatchMapping("/api/staff/notifications/{id}/read")
    public Map<String, String> markStaffNotificationRead(
            @PathVariable("id") long id) {

        return service.markStaffNotificationRead(id);
    }

    @ExceptionHandler(NotificationService.NotificationException.class)
    public ResponseEntity<Map<String, String>> handleNotificationException(
            NotificationService.NotificationException exception) {

        return ResponseEntity
                .status(exception.statusCode())
                .body(Map.of("detail", exception.getMessage()));
    }
}