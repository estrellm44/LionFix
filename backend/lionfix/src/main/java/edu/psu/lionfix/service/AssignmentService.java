package edu.psu.lionfix.service;

import java.util.HashSet;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.psu.lionfix.dto.AssignmentRequest;
import edu.psu.lionfix.repository.AssignmentRepository;
import edu.psu.lionfix.repository.ClassificationHistoryRepository;
import edu.psu.lionfix.repository.StatusHistoryRepository;

import assignment.AssignmentDecision;
import assignment.AssignmentRules;
import notification.Notification;
import notification.NotificationMessages;
import workflow.IssueStatus;

// Coordinate administrator classification and staff assignment.
@Service
public class AssignmentService {

    private final AssignmentRepository repository;
    private final CurrentUserService currentUser;
    private final StatusHistoryRepository statusHistory;
    private final ClassificationHistoryRepository classificationHistory;

    public AssignmentService(
            AssignmentRepository repository,
            CurrentUserService currentUser,
            StatusHistoryRepository statusHistory,
            ClassificationHistoryRepository classificationHistory) {

        this.repository = repository;
        this.currentUser = currentUser;
        this.statusHistory = statusHistory;
        this.classificationHistory = classificationHistory;
    }

    public record AssignmentResult(String status, String message) {
    }

    // The controller translates this failure into an HTTP response.
    public static class AssignmentException extends RuntimeException {

        private final int statusCode;

        public AssignmentException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }

        public int statusCode() {
            return statusCode;
        }
    }

    // Save classification, history, assignment, and notifications together.
    @Transactional
    public AssignmentResult assignReport(
            long reportId,
            AssignmentRequest input) {

        long administratorId =
                currentUser.requireRole("Administrator").id();

        String source = trimmed(input.source());

        // Older requests without a source are treated as manual reviews.
        if (source.isEmpty()) {
            source = "Manual";
        }

        if (!List.of("AI", "Manual").contains(source)) {
            throw new AssignmentException(
                    400,
                    "Choose a valid classification source."
            );
        }

        AssignmentRepository.ReportData report =
                repository.findReport(reportId)
                        .orElseThrow(() -> new AssignmentException(
                                404,
                                "Request not found"
                        ));

        // Confirmed duplicates are managed through their primary report.
        Long primaryReportId = repository
                .findConfirmedPrimaryId(reportId)
                .orElse(null);

        if (primaryReportId != null) {
            throw new AssignmentException(
                    409,
                    "This report is linked to LF-" + primaryReportId
                            + ". Manage classification and assignment "
                            + "through the primary report."
            );
        }

        if (repository.hasCurrentAssignment(reportId)) {
            throw new AssignmentException(
                    409,
                    "This report already has a staff assignment."
            );
        }

        String category = trimmed(input.category());
        String priority = trimmed(input.priority());
        String department = trimmed(input.department());

        if (!input.keepPending()
                && (category.isEmpty()
                        || priority.isEmpty()
                        || department.isEmpty())) {

            throw new AssignmentException(
                    400,
                    "Choose a category, priority, and department."
            );
        }

        Long categoryId = null;

        if (!category.isEmpty()) {
            categoryId = repository.findActiveCategoryId(category)
                    .orElseThrow(() -> new AssignmentException(
                            400,
                            "Choose a valid category."
                    ));
        }

        Long departmentId = null;

        if (!department.isEmpty()) {
            departmentId = repository.findDepartmentId(department)
                    .orElseThrow(() -> new AssignmentException(
                            400,
                            "Choose a valid department."
                    ));
        }

        if (!priority.isEmpty()
                && !List.of("Low", "Medium", "High").contains(priority)) {

            throw new AssignmentException(
                    400,
                    "Choose Low, Medium, or High priority."
            );
        }

        AssignmentRules rules = new AssignmentRules(
                new HashSet<>(repository.findDepartmentNames())
        );

        IssueStatus currentStatus = IssueStatus.fromText(report.status());

        AssignmentDecision decision = input.keepPending()
                ? rules.keepPending(currentStatus)
                : rules.assign(
                        currentStatus,
                        department,
                        input.staffId(),
                        repository.findStaffMembers()
                );

        if (decision.rejected()) {
            throw new AssignmentException(
                    decision.httpStatus(),
                    decision.message()
            );
        }

        int updated = repository.updateReport(
                reportId,
                categoryId,
                priority.isEmpty() ? null : priority,
                departmentId,
                decision.newStatus().displayName(),
                report.status()
        );

        if (updated != 1) {
            throw new AssignmentException(
                    409,
                    "The report changed. Refresh before trying again."
            );
        }

        // Preserve the saved choices, reviewer, and classification source.
        classificationHistory.recordDecision(
                reportId,
                administratorId,
                source
        );

        // Saving Pending again does not create a status transition.
        if (currentStatus != decision.newStatus()) {
            statusHistory.recordChange(
                    reportId,
                    currentStatus.displayName(),
                    decision.newStatus().displayName(),
                    administratorId
            );
        }

        // Keep pending saves choices without creating an assignment.
        if (decision.assigneeId() != null) {
            repository.insertAssignment(
                    reportId,
                    decision.assigneeId(),
                    administratorId
            );

            for (Notification notification :
                    NotificationMessages.reportAssigned(
                            report.studentId(),
                            decision.assigneeId(),
                            reportId)) {

                repository.insertNotification(notification);
            }
        }

        return new AssignmentResult(
                decision.newStatus().displayName(),
                decision.message()
        );
    }

    private String trimmed(String value) {
        return value == null ? "" : value.trim();
    }
}