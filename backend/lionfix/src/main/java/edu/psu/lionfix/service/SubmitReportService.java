package edu.psu.lionfix.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import edu.psu.lionfix.dto.ReportPhoto;
import edu.psu.lionfix.repository.SubmitReportRepository;

import notification.Notification;
import notification.NotificationMessages;
import triage.IClassifier;
import triage.Issue;
import triage.Recommendation;
import triage.RuleBasedClassifier;
import validation.NewReport;
import validation.ReportValidator;
import validation.ValidationResult;
import workflow.IssueStatus;

// Validate reports and coordinate storage, classification, and notifications.
@Service
public class SubmitReportService {

    private final SubmitReportRepository repository;
    private final TransactionTemplate transaction;

    // Preserve the existing replaceable classifier interface.
    private final IClassifier classifier = new RuleBasedClassifier();

    private final Path uploadDirectory = Path.of("../../uploads")
            .toAbsolutePath()
            .normalize();

    private static final DateTimeFormatter DATABASE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                    .withZone(ZoneOffset.UTC);

    public SubmitReportService(
            SubmitReportRepository repository,
            PlatformTransactionManager transactionManager) {

        this.repository = repository;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public static class SubmissionException extends RuntimeException {

        private final int statusCode;
        private final Map<String, ?> errors;

        public SubmissionException(
                int statusCode,
                String message,
                Map<String, ?> errors) {

            super(message);
            this.statusCode = statusCode;
            this.errors = errors;
        }

        public int statusCode() {
            return statusCode;
        }

        public Map<String, ?> errors() {
            return errors;
        }
    }

    public long submitReport(
            NewReport report,
            ReportPhoto upload) throws IOException {

        ReportValidator validator = new ReportValidator(
                new HashSet<>(repository.findActiveCategories()),
                Set.of("Main Campus"),
                Clock.systemUTC()
        );

        ValidationResult validation = validator.validate(report);

        if (!validation.valid()) {
            throw new SubmissionException(
                    400,
                    "Check the report fields.",
                    validation.errorsByField()
            );
        }

        long studentId = repository.findStudentId("katniss@example.com")
                .orElseThrow(() -> new SubmissionException(
                        403,
                        "The student account is unavailable.",
                        Map.of()
                ));

        long categoryId = repository.findCategoryId(report.category())
                .orElseThrow(() -> new SubmissionException(
                        400,
                        "Choose a valid category.",
                        Map.of("category", "Choose a valid category.")
                ));

        String storageKey = upload == null
                ? null
                : UUID.randomUUID()
                        + ("image/png".equalsIgnoreCase(upload.contentType())
                                ? ".png"
                                : ".jpg");

        Path photoPath = storageKey == null
                ? null
                : uploadDirectory.resolve(storageKey);

        try {
            if (photoPath != null) {
                Files.createDirectories(uploadDirectory);
                Files.write(photoPath, upload.bytes());
            }

            Long reportId = transaction.execute(transactionStatus -> {
                Long locationId = repository.findOrCreateLocation(
                        "Main Campus",
                        report.building(),
                        report.specificLocation()
                );

                Long newReportId = repository.insertReport(
                        studentId,
                        locationId,
                        report,
                        DATABASE_TIME.format(report.timeObserved()),
                        categoryId
                );

                if (upload != null) {
                    repository.insertAttachment(
                            newReportId,
                            upload.filename(),
                            storageKey,
                            upload.contentType().toLowerCase(Locale.ROOT),
                            upload.bytes().length
                    );
                }

                Notification notification =
                        NotificationMessages.reportSubmitted(
                                studentId,
                                newReportId
                        );

                repository.insertNotification(notification);
                saveRecommendation(newReportId, report);

                return newReportId;
            });

            return reportId;
        } catch (IOException | RuntimeException exception) {
            // Compensate for the file write if submission fails.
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

    // Save advice without changing the student's report classification.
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
            System.getLogger(SubmitReportService.class.getName()).log(
                    System.Logger.Level.WARNING,
                    "Classification failed for report " + reportId,
                    exception
            );

            return;
        }

        if (recommendation.needsReview()) {
            return;
        }

        Long categoryId = repository
                .findCategoryId(recommendation.category())
                .orElse(null);

        if (categoryId == null) {
            return;
        }

        Long departmentId = repository
                .findDepartmentId(recommendation.department())
                .orElse(null);

        repository.insertRecommendation(
                reportId,
                categoryId,
                departmentId,
                recommendation
        );
    }
}