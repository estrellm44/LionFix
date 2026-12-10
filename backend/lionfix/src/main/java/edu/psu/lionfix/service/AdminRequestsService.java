package edu.psu.lionfix.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.psu.lionfix.dto.ResolutionRequest;
import edu.psu.lionfix.repository.AdminRequestsRepository;
import edu.psu.lionfix.repository.StatusHistoryRepository;

import notification.Notification;
import notification.NotificationMessages;
import workflow.Actor;
import workflow.IssueStatus;
import workflow.Role;
import workflow.StatusWorkflow;
import workflow.TransitionResult;

// Coordinate administrator report loading and resolution review.
@Service
public class AdminRequestsService {

    private final AdminRequestsRepository repository;
    private final CurrentUserService currentUser;
    private final StatusHistoryRepository statusHistory;

    private final Path uploadDirectory = Path.of("../../uploads")
            .toAbsolutePath()
            .normalize();

        public AdminRequestsService(
            AdminRequestsRepository repository,
            CurrentUserService currentUser,
            StatusHistoryRepository statusHistory) {

                this.repository = repository;
                this.currentUser = currentUser;
                this.statusHistory = statusHistory;
            }

    // Carry an operation failure back to the controller.
    public static class ReviewException extends RuntimeException {

        private final int statusCode;

        public ReviewException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }

        public int statusCode() {
            return statusCode;
        }
    }

    public record AttachmentFile(Path path, String mimeType) {
    }

    public List<Map<String, Object>> getReports() {
        requireAdministrator();

        List<Map<String, Object>> reports = repository.findReports();

        for (Map<String, Object> report : reports) {
            long reportId = ((Number) report.get("id")).longValue();

            report.put(
                    "aiRecommendation",
                    repository.findLatestRecommendation(reportId)
            );

            if (repository.hasAttachment(reportId)) {
                report.put(
                        "attachmentUrl",
                        "/api/administrator/issues/"
                                + reportId
                                + "/attachment"
                );
            }
        }

        return reports;
    }

    public List<Map<String, Object>> getStaffAccounts() {
        requireAdministrator();

        List<Map<String, Object>> staffAccounts =
                repository.findStaffAccounts();

        for (Map<String, Object> staff : staffAccounts) {
            Number available = (Number) staff.get("available");
            Number active = (Number) staff.get("active");

            staff.put("available", available.intValue() == 1);
            staff.put("active", active.intValue() == 1);
        }

        return staffAccounts;
    }

    // Resolve the stored filename and verify the photo is available.
    public AttachmentFile getAttachment(long reportId) {
        requireAdministrator();

        AdminRequestsRepository.AttachmentData attachment =
                repository.findAttachment(reportId)
                        .orElseThrow(() -> new ReviewException(
                                404,
                                "Attachment not found"
                        ));

        Path photoPath = uploadDirectory
                .resolve(attachment.storageKey())
                .normalize();

        if (!photoPath.startsWith(uploadDirectory)
                || !Files.isRegularFile(photoPath)
                || !Files.isReadable(photoPath)) {

            throw new ReviewException(404, "Attachment not found");
        }

        return new AttachmentFile(photoPath, attachment.mimeType());
    }

    // Save the status, review message, and notifications together.
    @Transactional
    public Map<String, String> reviewResolution(
            long reportId,
            ResolutionRequest input) {

        long administratorId = requireAdministrator();

        if (!"Closed".equals(input.status())
                && !"In Progress".equals(input.status())) {

            throw new ReviewException(
                    400,
                    "Choose Close report or Return for more work."
            );
        }

        String note = input.note() == null ? "" : input.note().trim();

        if (note.length() > 2000
                || ("In Progress".equals(input.status()) && note.isEmpty())) {

            throw new ReviewException(
                    400,
                    "Use up to 2000 characters. Explain any return for more work."
            );
        }

        AdminRequestsRepository.ResolutionData report =
                repository.findResolutionData(reportId)
                        .orElseThrow(() -> new ReviewException(
                                404,
                                "Request not found"
                        ));

        IssueStatus current = IssueStatus.fromText(report.status());
        IssueStatus requested = IssueStatus.fromText(input.status());

        if (current != IssueStatus.RESOLVED) {
            throw new ReviewException(
                    409,
                    "This report is no longer awaiting resolution review."
            );
        }

        if (requested == IssueStatus.IN_PROGRESS && report.staffId() == null) {
            throw new ReviewException(
                    409,
                    "This report has no current staff assignment."
            );
        }

        // Keep using the existing workflow rules.
        TransitionResult decision = StatusWorkflow.check(
                current,
                requested,
                new Actor(administratorId, Role.ADMINISTRATOR),
                report.staffId()
        );

        if (!decision.allowed()) {
            throw new ReviewException(
                    decision.httpStatus(),
                    decision.message()
            );
        }

        int updated = repository.updateResolvedStatus(
                reportId,
                requested.displayName()
        );

        if (updated != 1) {
            throw new ReviewException(
                    409,
                    "The report changed. Refresh before trying again."
            );
        }

        // Record closure or a return for more work.
        statusHistory.recordChange(
                reportId,
                current.displayName(),
                requested.displayName(),
                administratorId
        );

        // Preserve the staff repair note and record the administrator's review.
        String updateText = requested == IssueStatus.CLOSED
                ? "Report closed." + (note.isEmpty() ? "" : " " + note)
                : "Returned for more work: " + note;

        repository.insertUpdate(
                reportId,
                administratorId,
                updateText
        );

        Notification notification = NotificationMessages.statusChanged(
                report.studentId(),
                reportId,
                current,
                requested
        );

        repository.insertNotification(notification);

        if (requested == IssueStatus.IN_PROGRESS) {
            repository.insertNotification(
                    report.staffId(),
                    reportId,
                    "Report LF-" + reportId
                            + " was returned for more work. " + note
            );
        }

        return Map.of(
                "status", requested.displayName(),
                "message", "Resolution review saved"
        );
    }

    // Verify the signed-in administrator and return their account ID.
    private long requireAdministrator() {
        return currentUser.requireRole("Administrator").id();
    }
}