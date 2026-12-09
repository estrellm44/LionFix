package edu.psu.lionfix;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import notification.Notification;
import notification.NotificationMessages;
import triage.IClassifier;
import triage.Issue;
import triage.Recommendation;
import triage.RuleBasedClassifier;
import validation.NewReport;
import validation.Photo;
import validation.ReportValidator;
import validation.ValidationResult;
import workflow.IssueStatus;

// Validate and save reports submitted by the temporary current student.
@RestController
public class SubmitReportController {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    // Keep the classifier replaceable through its interface.
    private final IClassifier classifier = new RuleBasedClassifier();

    // Resolve this path when running from backend/lionfix/.
    private final Path uploadDirectory =
            Path.of("../../uploads").toAbsolutePath().normalize();

    public SubmitReportController(
            JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager) {

        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    // Receive the report fields and optional photo.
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
            return ResponseEntity.badRequest().body(
                    Map.of("errors", Map.of(
                            "photo", "Attach only one photo."
                    ))
            );
        }

        MultipartFile upload = selectedPhotos.isEmpty()
                ? null
                : selectedPhotos.get(0);

        if (upload != null
                && upload.getSize() > ReportValidator.MAX_PHOTO_BYTES) {

            return ResponseEntity.badRequest().body(
                    Map.of("errors", Map.of(
                            "photo", "The photo must be 10 MB or smaller."
                    ))
            );
        }

        byte[] photoBytes = upload == null ? null : upload.getBytes();

        Photo photo = upload == null
                ? null
                : new Photo(
                        upload.getOriginalFilename(),
                        upload.getContentType(),
                        upload.getSize(),
                        Arrays.copyOf(
                                photoBytes,
                                Math.min(photoBytes.length, 8)
                        )
                );

        // Read the ISO timestamp sent by the frontend.
        Instant observedAt;

        try {
            observedAt = Instant.parse(
                    fields.getOrDefault("timeObserved", "")
            );
        } catch (DateTimeParseException exception) {
            return ResponseEntity.badRequest().body(
                    Map.of("errors", Map.of(
                            "timeObserved", "Enter a valid time observed."
                    ))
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

        // Validate using the active categories stored in the database.
        List<String> categories = jdbc.queryForList(
                "SELECT name FROM categories WHERE active = 1",
                String.class
        );

        ReportValidator validator = new ReportValidator(
                new HashSet<>(categories),
                Set.of("Main Campus"),
                Clock.systemUTC()
        );

        ValidationResult validation = validator.validate(report);

        if (!validation.valid()) {
            return ResponseEntity.badRequest().body(
                    Map.of("errors", validation.errorsByField())
            );
        }

        // Use Katniss until sign-in supplies the current student's identity.
        List<Long> students = jdbc.queryForList("""
                SELECT id
                FROM users
                WHERE email = ?
                    AND role = 'Student'
                    AND active = 1
                """, Long.class, "katniss@example.com");

        if (students.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "The student account is unavailable."
            );
        }

        Long studentId = students.get(0);

        Long categoryId = jdbc.queryForObject("""
                SELECT id
                FROM categories
                WHERE name = ? COLLATE NOCASE
                    AND active = 1
                """, Long.class, report.category());

        // Generate a filename for the optional photo.
        String storageKey = upload == null
                ? null
                : UUID.randomUUID()
                        + ("image/png".equalsIgnoreCase(upload.getContentType())
                                ? ".png"
                                : ".jpg");

        Path photoPath = storageKey == null
                ? null
                : uploadDirectory.resolve(storageKey);

        try {
            if (photoPath != null) {
                Files.createDirectories(uploadDirectory);
                Files.write(photoPath, photoBytes);
            }

            // Save all database changes in one transaction.
            Long reportId = transaction.execute(transactionStatus -> {

                // Reuse an existing matching location when available.
                jdbc.update("""
                        INSERT INTO locations (
                            campus,
                            building,
                            specific_location
                        )
                        VALUES (?, ?, ?)
                        ON CONFLICT (
                            campus, building, specific_location
                        ) DO NOTHING
                        """,
                        "Main Campus",
                        report.building(),
                        report.specificLocation()
                );

                Long locationId = jdbc.queryForObject("""
                        SELECT id
                        FROM locations
                        WHERE campus = ?
                            AND building = ?
                            AND specific_location = ?
                        """,
                        Long.class,
                        "Main Campus",
                        report.building(),
                        report.specificLocation()
                );

                // Preserve the student's original category.
                Long newReportId = jdbc.queryForObject("""
                        INSERT INTO issue_reports (
                            student_id,
                            location_id,
                            description,
                            additional_comments,
                            observed_at,
                            student_category_id,
                            created_at,
                            updated_at
                        )
                        VALUES (
                            ?, ?, ?, ?, ?, ?,
                            strftime('%Y-%m-%d %H:%M', 'now'),
                            strftime('%Y-%m-%d %H:%M', 'now')
                        )
                        RETURNING id
                        """,
                        Long.class,
                        studentId,
                        locationId,
                        report.description(),
                        report.comments(),
                        java.time.format.DateTimeFormatter
                        .ofPattern("yyyy-MM-dd HH:mm")
                        .withZone(java.time.ZoneOffset.UTC)
                        .format(report.timeObserved()),
                        categoryId
                );

                // Store metadata for the optional photo.
                if (upload != null) {
                    jdbc.update("""
                            INSERT INTO attachments (
                                issue_report_id,
                                original_filename,
                                storage_key,
                                mime_type,
                                size_bytes
                            )
                            VALUES (?, ?, ?, ?, ?)
                            """,
                            newReportId,
                            upload.getOriginalFilename(),
                            storageKey,
                            upload.getContentType().toLowerCase(Locale.ROOT),
                            upload.getSize()
                    );
                }

                // Build and save the student's submission notification.
                Notification notification =
                        NotificationMessages.reportSubmitted(
                                studentId,
                                newReportId
                        );

                jdbc.update("""
                        INSERT INTO notifications (
                            recipient_id,
                            issue_report_id,
                            body
                        )
                        VALUES (?, ?, ?)
                        """,
                        notification.recipientId(),
                        notification.issueReportId(),
                        notification.body()
                );

                // Store an advisory recommendation for administrator review.
                saveRecommendation(newReportId, report);

                return newReportId;
            });

            return ResponseEntity.status(HttpStatus.CREATED).body(
                    Map.of(
                            "id", reportId,
                            "status", "Submitted"
                    )
            );
        } catch (IOException | RuntimeException exception) {
            // Remove the photo if saving the report fails.
            if (photoPath != null) {
                try {
                    Files.deleteIfExists(photoPath);
                } catch (IOException cleanupError) {
                    exception.addSuppressed(cleanupError);
                }
            }

            throw exception;
        }
    }

    // Save an advisory recommendation without changing the report itself.
    private void saveRecommendation(long reportId, NewReport report) {
        Recommendation recommendation;

        try {
            recommendation = classifier.classify(new Issue(
                    reportId,
                    report.description(),
                    report.comments(),
                    report.building(),
                    report.category(),
                    IssueStatus.SUBMITTED,
                    Instant.now()
            ));
        } catch (RuntimeException exception) {
            // A classifier failure must not stop report submission.
            System.getLogger(SubmitReportController.class.getName()).log(
                    System.Logger.Level.WARNING,
                    "Classification failed for report " + reportId,
                    exception
            );

            return;
        }

        // Leave unclear reports for manual administrator classification.
        // The table requires a category and priority for saved suggestions.
        if (recommendation.needsReview()) {
            return;
        }

        List<Long> categoryIds = jdbc.queryForList("""
                SELECT id
                FROM categories
                WHERE name = ? COLLATE NOCASE
                    AND active = 1
                """, Long.class, recommendation.category());

        if (categoryIds.isEmpty()) {
            return;
        }

        List<Long> departmentIds = jdbc.queryForList("""
                SELECT id
                FROM departments
                WHERE name = ? COLLATE NOCASE
                """, Long.class, recommendation.department());

        Long departmentId = departmentIds.isEmpty()
                ? null
                : departmentIds.get(0);

        jdbc.update("""
                INSERT INTO ai_recommendations (
                    issue_report_id,
                    suggested_category_id,
                    suggested_priority,
                    suggested_department_id,
                    explanation
                )
                VALUES (?, ?, ?, ?, ?)
                """,
                reportId,
                categoryIds.get(0),
                recommendation.priority(),
                departmentId,
                recommendation.explanation()
        );
    }
}