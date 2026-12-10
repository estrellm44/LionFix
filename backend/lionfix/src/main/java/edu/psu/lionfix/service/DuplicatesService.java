package edu.psu.lionfix.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.psu.lionfix.dto.DuplicateRequest;
import edu.psu.lionfix.repository.DuplicatesRepository;

import duplicate.DuplicateRecord;
import duplicate.DuplicateReview;
import duplicate.ReviewResult;
import workflow.Actor;
import workflow.IssueStatus;
import workflow.Role;

// Load saved duplicate candidates and coordinate administrator decisions.
@Service
public class DuplicatesService {

    private final DuplicatesRepository repository;
    private final CurrentUserService currentUser;

    public DuplicatesService(
            DuplicatesRepository repository,
            CurrentUserService currentUser) {

        this.repository = repository;
        this.currentUser = currentUser;
    }

    public static class DuplicateException extends RuntimeException {

        private final int statusCode;

        public DuplicateException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }

        public int statusCode() {
            return statusCode;
        }
    }

    // Submission creates candidates; review loads the saved results.
    @Transactional(readOnly = true)
    public List<Map<String, Object>> findDuplicates(long reportId) {
        requireAdministrator();

        repository.findReportStatus(reportId)
                .orElseThrow(() -> new DuplicateException(
                        404,
                        "Request not found"
                ));

        return repository.findCandidates(reportId);
    }

    // Apply the teammate's review rules and save the accepted decision.
    @Transactional
    public Map<String, String> saveDuplicateDecision(
            long reportId,
            long candidateId,
            DuplicateRequest input) {

        long administratorId = requireAdministrator();

        if (!"Confirmed".equals(input.decision())
                && !"Dismissed".equals(input.decision())) {

            throw new DuplicateException(
                    400,
                    "Choose Confirmed or Dismissed."
            );
        }

        DuplicateRecord candidate = repository
                .findCandidate(reportId, candidateId)
                .orElseThrow(() -> new DuplicateException(
                        404,
                        "Duplicate candidate not found"
                ));

        Actor reviewer = new Actor(
                administratorId,
                Role.ADMINISTRATOR
        );

        ReviewResult result;

        if ("Confirmed".equals(input.decision())) {
            IssueStatus duplicateStatus = repository
                    .findReportStatus(candidate.duplicateReportId())
                    .orElseThrow(() -> new DuplicateException(
                            404,
                            "Request not found"
                    ));

            // Confirmed duplicates must not already have an assignment.
            if (repository.hasCurrentAssignment(
                    candidate.duplicateReportId())) {

                throw new DuplicateException(
                        409,
                        "This report already has a staff assignment."
                );
            }

            // Each duplicate must follow a single primary report.
            if (repository.hasConfirmedPrimary(
                    candidate.duplicateReportId())) {

                throw new DuplicateException(
                        409,
                        "This report is already linked to a primary report."
                );
            }

            result = DuplicateReview.confirm(
                    candidate,
                    duplicateStatus,
                    reviewer,
                    Instant.now()
            );
        } else {
            result = DuplicateReview.dismiss(
                    candidate,
                    reviewer,
                    Instant.now()
            );
        }

        if (result.rejected()) {
            throw new DuplicateException(
                    result.httpStatus(),
                    result.message()
            );
        }

        int updated = repository.saveDecision(result.record());

        if (updated != 1) {
            throw new DuplicateException(
                    409,
                    "The candidate changed. Refresh before trying again."
            );
        }

        return Map.of(
                "decision", result.record().decision().displayName(),
                "message", result.message()
        );
    }

    private long requireAdministrator() {
        return currentUser.requireRole("Administrator").id();
    }
}