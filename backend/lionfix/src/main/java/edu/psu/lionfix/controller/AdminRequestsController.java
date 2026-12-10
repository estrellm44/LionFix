package edu.psu.lionfix.controller;

import java.util.List;
import java.util.Map;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import edu.psu.lionfix.dto.AssignmentRequest;
import edu.psu.lionfix.dto.ResolutionRequest;
import edu.psu.lionfix.service.AdminRequestsService;
import edu.psu.lionfix.service.AssignmentService;

// Handle HTTP requests; services coordinate the operations.
@RestController
public class AdminRequestsController {

    private final AdminRequestsService adminRequestsService;
    private final AssignmentService assignmentService;

    public AdminRequestsController(
            AdminRequestsService adminRequestsService,
            AssignmentService assignmentService) {

        this.adminRequestsService = adminRequestsService;
        this.assignmentService = assignmentService;
    }

    @GetMapping("/api/administrator/issues")
    public List<Map<String, Object>> getAdministratorIssues() {
        return adminRequestsService.getReports();
    }

    @GetMapping("/api/administrator/staff")
    public List<Map<String, Object>> getStaffAccounts() {
        return adminRequestsService.getStaffAccounts();
    }

    @PutMapping("/api/administrator/issues/{id}/assignment")
    public Map<String, String> assignReport(
            @PathVariable("id") long id,
            @RequestBody AssignmentRequest input) {

        AssignmentService.AssignmentResult result =
                assignmentService.assignReport(id, input);

        return Map.of(
                "status", result.status(),
                "message", result.message()
        );
    }

    @PatchMapping("/api/administrator/issues/{id}/resolution")
    public Map<String, String> reviewResolution(
            @PathVariable("id") long id,
            @RequestBody ResolutionRequest input) {

        return adminRequestsService.reviewResolution(id, input);
    }

    @GetMapping("/api/administrator/issues/{id}/attachment")
    public ResponseEntity<Resource> getReportAttachment(
            @PathVariable("id") long id) {

        AdminRequestsService.AttachmentFile attachment =
                adminRequestsService.getAttachment(id);

        Resource photo = new FileSystemResource(attachment.path());

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        attachment.mimeType()
                ))
                .header("X-Content-Type-Options", "nosniff")
                .header("Cache-Control", "private, no-store")
                .body(photo);
    }

    // Return the specific assignment failure to the frontend.
    @ExceptionHandler(AssignmentService.AssignmentException.class)
    public ResponseEntity<Map<String, String>> handleAssignmentException(
            AssignmentService.AssignmentException exception) {

        return ResponseEntity.status(exception.statusCode())
                .body(Map.of("detail", exception.getMessage()));
    }

    // Return the specific resolution review failure to the frontend.
    @ExceptionHandler(AdminRequestsService.ReviewException.class)
    public ResponseEntity<Map<String, String>> handleReviewException(
            AdminRequestsService.ReviewException exception) {

        return ResponseEntity.status(exception.statusCode())
                .body(Map.of("detail", exception.getMessage()));
    }
}