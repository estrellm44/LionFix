package edu.psu.lionfix.controller;

import java.util.List;
import java.util.Map;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import edu.psu.lionfix.dto.ReplyRequest;
import edu.psu.lionfix.service.StudentRequestsService;

// Handle HTTP requests for student reports, photos, and replies.
@RestController
public class StudentRequestsController {

    private final StudentRequestsService service;

    public StudentRequestsController(StudentRequestsService service) {
        this.service = service;
    }

    @GetMapping("/api/student/issues")
    public List<Map<String, Object>> getStudentIssues() {
        return service.getReports();
    }

    @GetMapping("/api/student/issues/{id}")
    public Map<String, Object> getStudentIssue(
            @PathVariable("id") long id) {

        return service.getReport(id);
    }

    @PostMapping("/api/student/issues/{id}/messages/{messageId}/replies")
    public Map<String, String> replyToInquiry(
            @PathVariable("id") long id,
            @PathVariable("messageId") long messageId,
            @RequestBody ReplyRequest input) {

        return service.replyToInquiry(id, messageId, input);
    }

    @GetMapping("/api/student/issues/{id}/attachment")
    public ResponseEntity<Resource> getStudentAttachment(
            @PathVariable("id") long id) {

        StudentRequestsService.AttachmentFile attachment =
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
            StudentRequestsService.StudentRequestException.class
    )
    public ResponseEntity<Map<String, String>> handleStudentRequestException(
            StudentRequestsService.StudentRequestException exception) {

        return ResponseEntity.status(exception.statusCode())
                .body(Map.of("detail", exception.getMessage()));
    }
}