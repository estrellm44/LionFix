package edu.psu.lionfix.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.psu.lionfix.dto.ReplyRequest;
import edu.psu.lionfix.repository.StudentRequestsRepository;
import edu.psu.lionfix.repository.StatusHistoryRepository;

import notification.Notification;
import notification.NotificationMessages;

// Coordinate student report access and inquiry replies.
@Service
public class StudentRequestsService {

    private final StudentRequestsRepository repository;
    private final CurrentUserService currentUser;
    private final StatusHistoryRepository statusHistory;

    private final Path uploadDirectory = Path.of("../../uploads")
            .toAbsolutePath()
            .normalize();

    public StudentRequestsService(
            StudentRequestsRepository repository,
            CurrentUserService currentUser,
            StatusHistoryRepository statusHistory) {

        this.repository = repository;
        this.currentUser = currentUser;
        this.statusHistory = statusHistory;
    }

    public static class StudentRequestException extends RuntimeException {

        private final int statusCode;

        public StudentRequestException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }

        public int statusCode() {
            return statusCode;
        }
    }

    public record AttachmentFile(Path path, String mimeType) {
    }

    // Load only the signed-in student's reports.
    public List<Map<String, Object>> getReports() {
        String studentEmail = currentUser.requireRole("Student").email();

        return repository.findReports(studentEmail);
    }

    public Map<String, Object> getReport(long reportId) {
        String studentEmail = currentUser.requireRole("Student").email();

        // Check ownership before loading messages or attachment information.
        Map<String, Object> report =
                requireOwnedReport(reportId, studentEmail);

        List<Map<String, Object>> messages =
                repository.findMessages(reportId);

        for (Map<String, Object> message : messages) {
            Number needsReply = (Number) message.get("needsReply");
            message.put("needsReply", needsReply.intValue() == 1);

            long messageId = ((Number) message.get("id")).longValue();

            message.put(
                    "replies",
                    repository.findReplies(messageId)
            );
        }

        report.put("messages", messages);

        report.put(
                "statusHistory",
                statusHistory.findHistory(reportId)
        );

        if (repository.hasAttachment(reportId)) {
            report.put(
                    "attachmentUrl",
                    "/api/student/issues/" + reportId + "/attachment"
            );
        }

        return report;
    }

    // Check report access before checking whether a photo exists.
    public AttachmentFile getAttachment(long reportId) {
        String studentEmail = currentUser.requireRole("Student").email();

        requireOwnedReport(reportId, studentEmail);

        StudentRequestsRepository.AttachmentData attachment =
                repository.findAttachment(reportId, studentEmail)
                        .orElseThrow(() -> new StudentRequestException(
                                404,
                                "Photo not found"
                        ));

        Path photoPath = uploadDirectory
                .resolve(attachment.storageKey())
                .normalize();

        if (!photoPath.startsWith(uploadDirectory)
                || !Files.isRegularFile(photoPath)
                || !Files.isReadable(photoPath)) {

            throw new StudentRequestException(404, "Photo not found");
        }

        return new AttachmentFile(photoPath, attachment.mimeType());
    }

    // Save the answer, inquiry state, timestamp, and notifications together.
    @Transactional
    public Map<String, String> replyToInquiry(
            long reportId,
            long messageId,
            ReplyRequest input) {

        String studentEmail = currentUser.requireRole("Student").email();

        // Reject access to another student's report before any changes.
        requireOwnedReport(reportId, studentEmail);

        String replyText = input.text() == null
                ? ""
                : input.text().trim();

        if (replyText.isEmpty() || replyText.length() > 2000) {
            throw new StudentRequestException(
                    400,
                    "Enter a reply between 1 and 2000 characters."
            );
        }

        // Preserve the ownership check in the database update as well.
        int updated = repository.markInquiryAnswered(
                reportId,
                messageId,
                studentEmail
        );

        if (updated != 1) {
            throw new StudentRequestException(
                    409,
                    "This inquiry is unavailable or no longer needs a reply."
            );
        }

        repository.insertReply(reportId, messageId, replyText);
        repository.updateReportTimestamp(reportId);

        for (Long staffId : repository.findAssignedActiveStaff(reportId)) {
            Notification notification =
                    NotificationMessages.replyReceived(staffId, reportId);

            repository.insertNotification(notification);
        }

        return Map.of("status", "Reply saved");
    }

    // Return report details only when the signed-in student owns the report.
    private Map<String, Object> requireOwnedReport(
            long reportId,
            String studentEmail) {

        return repository.findReport(reportId, studentEmail)
                .orElseThrow(() -> reportAccessFailure(reportId));
    }

    // Return 403 for an existing report without access, or 404 if unknown.
    private StudentRequestException reportAccessFailure(long reportId) {
        if (repository.reportExists(reportId)) {
            return new StudentRequestException(
                    403,
                    "You do not have permission to access this report."
            );
        }

        return new StudentRequestException(
                404,
                "Request not found"
        );
    }
}