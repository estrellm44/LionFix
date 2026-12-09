package edu.psu.lionfix.controller;

import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import edu.psu.lionfix.dto.ReportPhoto;
import edu.psu.lionfix.service.SubmitReportService;

import validation.NewReport;
import validation.Photo;
import validation.ReportValidator;

// Receive multipart report submissions and return HTTP responses.
@RestController
public class SubmitReportController {

    private final SubmitReportService service;

    public SubmitReportController(SubmitReportService service) {
        this.service = service;
    }

    @PostMapping(
            value = "/api/student/issues",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<?> submitReport(
            @RequestParam Map<String, String> fields,
            @RequestParam(value = "photo", required = false)
            List<MultipartFile> photos) throws IOException {

        // Ignore the empty file input when no photo was selected.
        List<MultipartFile> selectedPhotos = photos == null
                ? List.of()
                : photos.stream()
                        .filter(file -> file.getOriginalFilename() != null
                                && !file.getOriginalFilename().isBlank())
                        .toList();

        if (selectedPhotos.size() > 1) {
            return fieldError("photo", "Attach only one photo.");
        }

        MultipartFile file = selectedPhotos.isEmpty()
                ? null
                : selectedPhotos.get(0);

        // Check size before reading the uploaded bytes into memory.
        if (file != null
                && file.getSize() > ReportValidator.MAX_PHOTO_BYTES) {

            return fieldError(
                    "photo",
                    "The photo must be 10 MB or smaller."
            );
        }

        ReportPhoto upload = file == null
                ? null
                : new ReportPhoto(
                        file.getOriginalFilename(),
                        file.getContentType(),
                        file.getBytes()
                );

        Photo photo = upload == null
                ? null
                : new Photo(
                        upload.filename(),
                        upload.contentType(),
                        upload.bytes().length,
                        Arrays.copyOf(
                                upload.bytes(),
                                Math.min(upload.bytes().length, 8)
                        )
                );

        Instant observedAt;

        try {
            observedAt = Instant.parse(
                    fields.getOrDefault("timeObserved", "")
            );
        } catch (DateTimeParseException exception) {
            return fieldError(
                    "timeObserved",
                    "Enter a valid time observed."
            );
        }

        NewReport report = new NewReport(
                fields.get("description"),
                fields.get("category"),
                fields.get("campus"),
                fields.get("building"),
                fields.get("specificLocation"),
                observedAt,
                fields.get("comments"),
                photo
        );

        long reportId = service.submitReport(report, upload);

        return ResponseEntity.status(HttpStatus.CREATED).body(
                Map.of(
                        "id", reportId,
                        "status", "Submitted"
                )
        );
    }

    private ResponseEntity<?> fieldError(String field, String message) {
        return ResponseEntity.badRequest().body(
                Map.of("errors", Map.of(field, message))
        );
    }

    @ExceptionHandler(SubmitReportService.SubmissionException.class)
    public ResponseEntity<?> handleSubmissionException(
            SubmitReportService.SubmissionException exception) {

        if (!exception.errors().isEmpty()) {
            return ResponseEntity.status(exception.statusCode()).body(
                    Map.of("errors", exception.errors())
            );
        }

        return ResponseEntity.status(exception.statusCode()).body(
                Map.of("detail", exception.getMessage())
        );
    }
}