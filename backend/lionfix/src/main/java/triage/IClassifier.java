package triage;

import java.util.List;

/**
 * The single entry point Issue Service uses for classification and duplicate
 * detection (spec constraint C-5). The rule-based classifier can later be
 * replaced by an AI model without changing the caller.
 *
 * Results are advisory only (spec R-5, R-6): nothing here changes a report.
 */
public interface IClassifier {

    /**
     * Suggest a category, priority and department for a new report.
     * If there is not enough evidence, the result is flagged
     * "Needs review" and carries no suggestion (spec A3, test T-04).
     */
    Recommendation classify(Issue issue);

    /**
     * Find open reports that may describe the same problem as {@code issue}.
     * The caller supplies the reports to compare against (for example from
     * IssueRepository), which keeps the classifier free of database code.
     */
    List<DuplicateCandidate> findDuplicateCandidates(Issue issue, List<Issue> existingIssues);
}
