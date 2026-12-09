package edu.psu.lionfix.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.psu.lionfix.dto.StaffMessageRequest;
import edu.psu.lionfix.dto.StaffStatusRequest;
import edu.psu.lionfix.repository.StaffRequestsRepository;

import notification.Notification;
import notification.NotificationMessages;
import workflow.Actor;
import workflow.IssueStatus;
import workflow.Role;
import workflow.StatusWorkflow;
import workflow.TransitionResult;

// Coordinate staff report access, messages, and status changes.
@Service
public class StaffRequestsService {

    private final StaffRequestsRepository repository;

    // Preserve the temporary staff identity until sign-in is connected.
    private static final String STAFF_EMAIL = "haymitch@example.com";

    private final Path uploadDirectory = Path.of("../../uploads")
            .toAbsolutePath()
            .normalize();

    public StaffRequestsService(StaffRequestsRepository repository) {
        this.repository = repository;
    }

    public static class StaffRequestException extends RuntimeException {

        private final int statusCode;

        public StaffRequestException(int statusCode, String message) {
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
        return repository.findReports(STAFF_EMAIL);
    }

    public Map<String, Object> getReport(long reportId) {
        // Check assignment before loading the conversation.
        Map<String, Object> report =
                repository.findReport(reportId, STAFF_EMAIL)
                        .orElseThrow(() -> new StaffRequestException(
                                404,
                                "Request not found"
                        ));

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

        if (repository.hasAttachment(reportId)) {
            report.put(
                    "attachmentUrl",
                    "/api/staff/issues/" + reportId + "/attachment"
            );
        }

        return report;
    }

    public AttachmentFile getAttachment(long reportId) {
        StaffRequestsRepository.AttachmentData attachment =
                repository.findAttachment(reportId, STAFF_EMAIL)
                        .orElseThrow(() -> new StaffRequestException(
                                404,
                                "Photo not found"
                        ));

        Path photoPath = uploadDirectory
                .resolve(attachment.storageKey())
                .normalize();

        if (!photoPath.startsWith(uploadDirectory)
                || !Files.isRegularFile(photoPath)
                || !Files.isReadable(photoPath)) {

            throw new StaffRequestException(404, "Photo not found");
        }

        return new AttachmentFile(photoPath, attachment.mimeType());
    }

    // Save the status, repair update, and notification together.
    @Transactional
    public Map<String, String> updateStatus(
            long reportId,
            StaffStatusRequest input) {

        StaffRequestsRepository.AssignedReport report =
                requireAssignedReport(reportId);

        IssueStatus current = IssueStatus.fromText(report.status());

        if (!"In Progress".equals(input.status())
                && !"Resolved".equals(input.status())) {

            throw new StaffRequestException(
                    400,
                    "Choose In Progress or Resolved."
            );
        }

        IssueStatus requested = IssueStatus.fromText(input.status());

        TransitionResult decision = StatusWorkflow.check(
                current,
                requested,
                new Actor(report.staffId(), Role.STAFF),
                report.staffId()
        );

        if (!decision.allowed()) {
            throw new StaffRequestException(
                    decision.httpStatus(),
                    decision.message()
            );
        }

        String note = input.resolutionNote() == null
                ? ""
                : input.resolutionNote().trim();

        if (requested == IssueStatus.RESOLVED
                && (note.isEmpty() || note.length() > 2000)) {

            throw new StaffRequestException(
                    400,
                    "Describe the repair using 1 to 2000 characters."
            );
        }

        int updated = repository.updateStatus(
                reportId,
                current.displayName(),
                requested.displayName(),
                note
        );

        if (updated != 1) {
            throw new StaffRequestException(
                    409,
                    "The report changed. Refresh before trying again."
            );
        }

        if (requested == IssueStatus.RESOLVED) {
            repository.insertMessage(
                    reportId,
                    report.staffId(),
                    "update",
                    "Resolved: " + note,
                    false
            );
        }

        Notification notification = NotificationMessages.statusChanged(
                report.studentId(),
                reportId,
                current,
                requested
        );

        repository.insertNotification(notification);

        return Map.of("status", requested.displayName());
    }

    // Save a staff update or inquiry and its associated notification.
    @Transactional
    public Map<String, String> postMessage(
            long reportId,
            StaffMessageRequest input) {

        String text = input.text() == null ? "" : input.text().trim();

        if (text.isEmpty() || text.length() > 2000) {
            throw new StaffRequestException(
                    400,
                    "Enter a message between 1 and 2000 characters."
            );
        }

        if (!"update".equals(input.type())
                && !"inquiry".equals(input.type())) {

            throw new StaffRequestException(
                    400,
                    "Choose an update or a request for information."
            );
        }

        StaffRequestsRepository.AssignedReport report =
                requireAssignedReport(reportId);

        if ("Closed".equals(report.status())) {
            throw new StaffRequestException(
                    409,
                    "Closed reports cannot receive new staff messages."
            );
        }

        boolean inquiry = "inquiry".equals(input.type());

        repository.insertMessage(
                reportId,
                report.staffId(),
                input.type(),
                text,
                inquiry
        );

        repository.updateReportTimestamp(reportId);

        // General updates remain in the conversation; inquiries notify students.
        if (inquiry) {
            Notification notification =
                    NotificationMessages.infoRequested(
                            report.studentId(),
                            reportId
                    );

            repository.insertNotification(notification);
        }

        return Map.of("status", "Message saved");
    }

    private StaffRequestsRepository.AssignedReport requireAssignedReport(
            long reportId) {

        return repository.findAssignedReport(reportId, STAFF_EMAIL)
                .orElseThrow(() -> new StaffRequestException(
                        404,
                        "Request not found"
                ));
    }
}