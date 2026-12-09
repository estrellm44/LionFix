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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import edu.psu.lionfix.dto.StaffMessageRequest;
import edu.psu.lionfix.dto.StaffStatusRequest;
import edu.psu.lionfix.service.StaffRequestsService;

// Handle HTTP requests for assigned staff reports.
@RestController
public class StaffRequestsController {

    private final StaffRequestsService service;

    public StaffRequestsController(StaffRequestsService service) {
        this.service = service;
    }

    @GetMapping("/api/staff/issues")
    public List<Map<String, Object>> getStaffIssues() {
        return service.getReports();
    }

    @GetMapping("/api/staff/issues/{id}")
    public Map<String, Object> getStaffIssue(
            @PathVariable("id") long id) {

        return service.getReport(id);
    }

    @PatchMapping("/api/staff/issues/{id}/status")
    public Map<String, String> updateStaffStatus(
            @PathVariable("id") long id,
            @RequestBody StaffStatusRequest input) {

        return service.updateStatus(id, input);
    }

    @PostMapping("/api/staff/issues/{id}/messages")
    public Map<String, String> postStaffMessage(
            @PathVariable("id") long id,
            @RequestBody StaffMessageRequest input) {

        return service.postMessage(id, input);
    }

    @GetMapping("/api/staff/issues/{id}/attachment")
    public ResponseEntity<Resource> getStaffAttachment(
            @PathVariable("id") long id) {

        StaffRequestsService.AttachmentFile attachment =
                service.getAttachment(id);

        Resource photo = new FileSystemResource(attachment.path());

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        attachment.mimeType()
                ))
                .header("X-Content-Type-Options", "nosniff")
                .header("Cache-Control", "private, no-store")
                .body(photo);
    }

    @ExceptionHandler(
            StaffRequestsService.StaffRequestException.class
    )
    public ResponseEntity<Map<String, String>> handleStaffRequestException(
            StaffRequestsService.StaffRequestException exception) {

        return ResponseEntity.status(exception.statusCode())
                .body(Map.of("detail", exception.getMessage()));
    }
}