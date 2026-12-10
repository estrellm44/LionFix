package edu.psu.lionfix.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import edu.psu.lionfix.dto.ReportPhoto;
import edu.psu.lionfix.repository.SubmitReportRepository;
import edu.psu.lionfix.repository.StatusHistoryRepository;

import notification.Notification;
import notification.NotificationMessages;
import triage.DuplicateCandidate;
import triage.IClassifier;
import triage.Issue;
import triage.Recommendation;
import triage.RuleBasedClassifier;
import validation.NewReport;
import validation.ImageIntegrity;
import validation.ReportValidator;
import validation.ValidationResult;
import workflow.IssueStatus;

// Validate reports and coordinate storage, classification, and notifications.
@Service
public class SubmitReportService {

    private final SubmitReportRepository repository;
    private final TransactionTemplate transaction;
    private final CurrentUserService currentUser;
    private final StatusHistoryRepository statusHistory;

    private final IClassifier classifier = new RuleBasedClassifier();

    private final Path uploadDirectory = Path.of("../../uploads")
            .toAbsolutePath()
            .normalize();

    private static final DateTimeFormatter DATABASE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                    .withZone(ZoneOffset.UTC);

    public SubmitReportService(
            SubmitReportRepository repository,
            PlatformTransactionManager transactionManager,
            CurrentUserService currentUser,
            StatusHistoryRepository statusHistory) {

        this.repository = repository;
        this.transaction = new TransactionTemplate(transactionManager);
        this.currentUser = currentUser;
        this.statusHistory = statusHistory;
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

        long studentId = currentUser.requireRole("Student").id();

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

        if (upload != null) {
            String problem = ImageIntegrity.problem(upload.bytes(), upload.contentType());
            if (problem != null) {
                throw new SubmissionException(400, "Check the report fields.", Map.of("photo", problem));
            }
        }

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

                // Record the report's initial status.
                statusHistory.recordChange(
                        newReportId,
                        null,
                        IssueStatus.SUBMITTED.displayName(),
                        studentId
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

                // Detect and store Pending candidates during submission.
                saveDuplicateCandidates(newReportId);

                return newReportId;
            });

            return reportId;
        } catch (IOException | RuntimeException exception) {
            // Remove the uploaded file if submission fails.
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

        // Save advisory classification without changing the student's choice.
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
        
                    // The report keeps its default manual-review flag.
                    return;
                }
        
                if (recommendation == null || recommendation.needsReview()) {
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
        
                if (departmentId == null
                        || !List.of("Low", "Medium", "High")
                                .contains(recommendation.priority())) {
                    return;
                }
        
                repository.insertRecommendation(
                        reportId,
                        categoryId,
                        departmentId,
                        recommendation
                );
        
                repository.markRecommendationAvailable(reportId);
            }

    // Reuse the existing detector and the report's stored creation time.
    private void saveDuplicateCandidates(long reportId) {
        List<Issue> issues = repository.findOpenPrimaryIssues();

        Issue submittedIssue = issues.stream()
                .filter(issue -> issue.id() == reportId)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "The submitted report could not be loaded for duplicate detection."
                ));

        List<DuplicateCandidate> candidates =
                classifier.findDuplicateCandidates(
                        submittedIssue,
                        issues
                );

        for (DuplicateCandidate candidate : candidates) {
            repository.insertDuplicateCandidate(candidate);
        }
    }
}
