package triage;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import workflow.IssueStatus;
/**
 * Dependency-free tests: no JUnit or build tool needed. Run the main method;
 * it prints each result and exits with code 1 if anything fails.
 * Covers spec test cases T-04 (Needs review), T-17 and T-18 (duplicates).
 */
public final class TriageTests {

    private static int passed = 0;
    private static int failed = 0;

    private static final Instant NOW = Instant.parse("2026-12-04T12:00:00Z");

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("PASS  " + name);
        } else {
            failed++;
            System.out.println("FAIL  " + name);
        }
    }

    private static void expectThrows(String name, Runnable action) {
        try {
            action.run();
            check(name, false);
        } catch (IllegalArgumentException expected) {
            check(name, true);
        }
    }

    private static Issue report(long id, String description, String comments) {
        return new Issue(id, description, comments, "Library", "Maintenance", IssueStatus.SUBMITTED, NOW);
    }

    private static Issue duplicateTest(long id, String description, String building,
                                       String category, String status, Instant createdAt) {
        return new Issue(id, description, "", building, category, IssueStatus.fromText(status), createdAt);
    }

    public static void main(String[] args) {
        IClassifier classifier = new RuleBasedClassifier();

        // ---- Classification ----

        Recommendation light = classifier.classify(report(1,
                "Broken light at the library entrance",
                "The entrance is difficult to see after dark."));
        check("sample report: category Maintenance", "Maintenance".equals(light.category()));
        check("sample report: priority High", "High".equals(light.priority()));
        check("sample report: department Facilities", "Facilities".equals(light.department()));
        check("sample report: not flagged", !light.needsReview());
        check("sample report: confidence between 0.4 and 1",
                light.confidence() >= 0.4 && light.confidence() <= 1.0);
        check("sample report: explanation names matched words",
                light.explanation().contains("broken") && light.explanation().contains("dark"));

        Recommendation projector = classifier.classify(
                report(2, "Projector not working in room 204", ""));
        check("technology report: category Technology",
                "Technology".equals(projector.category()));
        check("technology report: priority Medium", "Medium".equals(projector.priority()));
        check("technology report: department Technology",
                "Technology".equals(projector.department()));

        Recommendation wire = classifier.classify(
                report(3, "Exposed wire sparking near the vending machine", ""));
        check("safety report: category Safety", "Safety".equals(wire.category()));
        check("safety report: priority High", "High".equals(wire.priority()));
        check("safety report: department Campus Safety",
                "Campus Safety".equals(wire.department()));

        Recommendation plural = classifier.classify(
                report(4, "Several lights are broken in the hallway", ""));
        check("plural words still match (lights -> light)",
                "Maintenance".equals(plural.category()));

        Recommendation lowPriority = classifier.classify(
                report(5, "Wifi is slow in the library", ""));
        check("no urgent wording: priority Low", "Low".equals(lowPriority.priority()));

        // T-04: low confidence or unclear -> "Needs review", nothing suggested.
        Recommendation vague = classifier.classify(report(6, "Something is wrong here", ""));
        check("T-04 no keywords: flagged Needs review", vague.needsReview());
        check("T-04 no keywords: no suggestion applied",
                vague.category() == null && vague.priority() == null
                        && vague.department() == null);

        Recommendation tie = classifier.classify(report(7, "Broken wifi", ""));
        check("T-04 equal evidence for two categories: flagged Needs review",
                tie.needsReview());

        expectThrows("classify(null) is rejected", () -> classifier.classify(null));

        // ---- Duplicate detection ----

        Issue newReport = duplicateTest(5, "Broken light in entrance", "Library",
                "Maintenance", "Submitted", NOW);

        Issue sameProblem = duplicateTest(2, "Broken light at the library entrance",
                "Library", "Maintenance", "Assigned", NOW.minus(Duration.ofDays(2)));
        List<DuplicateCandidate> found =
                classifier.findDuplicateCandidates(newReport, List.of(sameProblem));
        check("T-17 similar open report in same building and category is a candidate",
                found.size() == 1);
        check("T-17 similarity is at least 80%",
                found.get(0).similarity() >= 0.80);
        check("T-17 smaller report ID is stored first",
                found.get(0).issueReportId() == 2 && found.get(0).candidateReportId() == 5);

        Issue unrelated = duplicateTest(3, "Projector not working in room 204",
                "Library", "Maintenance", "Submitted", NOW);
        check("T-18 similarity below 80%: no candidate",
                classifier.findDuplicateCandidates(newReport, List.of(unrelated)).isEmpty());

        Issue otherBuilding = duplicateTest(6, "Broken light in entrance", "Science Hall",
                "Maintenance", "Submitted", NOW);
        check("different building: no candidate",
                classifier.findDuplicateCandidates(newReport, List.of(otherBuilding)).isEmpty());

        Issue otherCategory = duplicateTest(7, "Broken light in entrance", "Library",
                "Safety", "Submitted", NOW);
        check("different category: no candidate",
                classifier.findDuplicateCandidates(newReport, List.of(otherCategory)).isEmpty());

        Issue old = duplicateTest(8, "Broken light in entrance", "Library",
                "Maintenance", "Submitted", NOW.minus(Duration.ofDays(30)));
        check("outside the time window: no candidate",
                classifier.findDuplicateCandidates(newReport, List.of(old)).isEmpty());

        Issue resolved = duplicateTest(9, "Broken light in entrance", "Library",
                "Maintenance", "Resolved", NOW);
        Issue closed = duplicateTest(10, "Broken light in entrance", "Library",
                "Maintenance", "Closed", NOW);
        check("resolved and closed reports are not compared",
                classifier.findDuplicateCandidates(newReport, List.of(resolved, closed)).isEmpty());

        check("a report is never its own duplicate",
                classifier.findDuplicateCandidates(newReport, List.of(newReport)).isEmpty());

        Issue weaker = duplicateTest(11, "Broken light in entrance hallway", "Library",
                "Maintenance", "Submitted", NOW);
        Issue exact = duplicateTest(12, "Broken light in entrance", "Library",
                "Maintenance", "Submitted", NOW);
        List<DuplicateCandidate> ordered =
                classifier.findDuplicateCandidates(newReport, List.of(weaker, exact));
        check("candidates are listed most similar first",
                ordered.size() == 2 && ordered.get(0).candidateReportId() == 12);

        check("empty or missing list: no candidates",
                classifier.findDuplicateCandidates(newReport, List.of()).isEmpty()
                        && classifier.findDuplicateCandidates(newReport, null).isEmpty());

        // ---- DuplicateCandidate rules (match the table's CHECK constraints) ----

        expectThrows("pair of a report with itself is rejected",
                () -> new DuplicateCandidate(4, 4, 0.9));
        expectThrows("larger ID first is rejected",
                () -> new DuplicateCandidate(9, 3, 0.9));
        check("between() orders the IDs",
                DuplicateCandidate.between(9, 3, 0.9).issueReportId() == 3);

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
