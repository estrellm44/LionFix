# LionFix Triage Service

Rule-based classifier for LionFix (initial implementation of the planned AI recommendations). It suggests a category, priority and
department for a new report, and flags possible duplicates. It implements the
`IClassifier` interface from the Software Design Specification (constraint C-5).

Plain Java with no dependencies: no Spring Boot (able to connect later, see below), database or build tool needed.

## Run the tests

Needs a JDK (check with `javac -version`). From this folder:
    
    # Mac / Linux
    javac -d out ../workflow/IssueStatus.java *.java
    java -cp out triage.TriageTests

    # Windows PowerShell
    javac -d out ..\workflow\IssueStatus.java (Get-ChildItem -Filter *.java).FullName
    java -cp out triage.TriageTests

Expected last line: `32 passed, 0 failed`

The Run button above main in TriageTests.java also works in VS Code.

## What it does

| Spec item | Where |
|---|---|
| `IClassifier.classify(Issue)` | `RuleBasedClassifier.classify` |
| `IClassifier.findDuplicateCandidates` | `RuleBasedClassifier.findDuplicateCandidates` |
| A3 / T-04: low confidence -> "Needs review", nothing applied | `Recommendation.flagForReview` (`needsReview() == true`, suggestion fields null) |
| T-17 / T-18: duplicates at 80% in same building and category, within a time window | `DEFAULT_DUPLICATE_THRESHOLD`, `DEFAULT_TIME_WINDOW` |
| R-5 / R-6: advisory only | Nothing here modifies a report; it only returns results |

## How it maps to the database (schema.sql)

- `Recommendation` -> `ai_recommendations` (category, priority, department, `explanation`)
- `DuplicateCandidate` -> `duplicate_candidates` (smaller ID first, as the CHECK requires; store with decision `Pending`)

## Tuning (all in RuleBasedClassifier.java)

- Keyword lists: `CATEGORY_RULES`, `HIGH_PRIORITY`, `MEDIUM_PRIORITY`
- `MIN_CONFIDENCE` (0.4): below this, the report is flagged for review
- Duplicate time window (7 days) and similarity threshold (0.80) are constructor arguments

## Connecting it later to Spring Boot

1. Convert the Spring Boot report entity to an `Issue`, then call `classify`.
2. Fetch open reports from the repository and pass them to `findDuplicateCandidates`.
3. If the classifier throws or takes over 5 seconds, treat the report as "Needs review" (spec section 6.3).
4. Save results with the repositories; the admin dashboard reads them from there.
