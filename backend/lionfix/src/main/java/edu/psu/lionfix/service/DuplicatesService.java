package edu.psu.lionfix.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.psu.lionfix.dto.DuplicateRequest;
import edu.psu.lionfix.repository.DuplicatesRepository;

import triage.DuplicateCandidate;
import triage.IClassifier;
import triage.Issue;
import triage.RuleBasedClassifier;

// Coordinate duplicate detection and administrator decisions.
@Service
public class DuplicatesService {

    private final DuplicatesRepository repository;
    private final IClassifier classifier = new RuleBasedClassifier();

    public DuplicatesService(DuplicatesRepository repository) {
        this.repository = repository;
    }

    // Carry an operation failure back to the controller.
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

    @Transactional
    public List<Map<String, Object>> findDuplicates(long reportId) {
        requireAdministrator();

        List<Issue> issues = repository.findIssues();

        Issue selectedIssue = issues.stream()
                .filter(issue -> issue.id() == reportId)
                .findFirst()
                .orElseThrow(() -> new DuplicateException(
                        404,
                        "Request not found"
                ));

        // Detect new candidates only while the selected report is open.
        if (selectedIssue.isOpen()) {
            List<DuplicateCandidate> candidates =
                    classifier.findDuplicateCandidates(
                            selectedIssue,
                            issues
                    );

            for (DuplicateCandidate candidate : candidates) {
                repository.insertCandidate(
                        candidate.issueReportId(),
                        candidate.candidateReportId()
                );
            }
        }

        return repository.findCandidates(reportId);
    }

    // Confirm or dismiss a candidate while keeping both reports separate.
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

        int updated = repository.updateDecision(
                reportId,
                candidateId,
                input.decision(),
                administratorId
        );

        if (updated != 1) {
            throw new DuplicateException(
                    404,
                    "Duplicate candidate not found"
            );
        }

        return Map.of(
                "decision", input.decision(),
                "message", "Confirmed".equals(input.decision())
                        ? "Reports linked. Both reports will continue."
                        : "Marked as not a duplicate."
        );
    }

    // Preserve the temporary administrator identity.
    private long requireAdministrator() {
        return repository.findAdministratorId("plutarch@example.com")
                .orElseThrow(() -> new DuplicateException(
                        403,
                        "Administrator account unavailable"
                ));
    }
}