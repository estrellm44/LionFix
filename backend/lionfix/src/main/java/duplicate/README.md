# LionFix Duplicate Review

Rules for reviewing a possible duplicate. It implements spec use case UC-05
(Review Potential Duplicates) and requirement R-6, and covers test T-19.
The classifier only suggests candidates; nothing is linked until an
administrator chooses Confirm and link, or Not a duplicate.

Plain Java with no dependencies of its own: no Spring Boot or database needed.
It only decides. It does not save anything; when the result is `UPDATED`,
the caller saves the returned record.

## Run the tests

Needs a JDK (check with `javac -version`). This folder uses `Actor`, `Role`
and `IssueStatus` from the sibling `workflow` folder, so `-sourcepath ..` tells
the compiler to look for them next door. From this folder:

    # Mac / Linux
    javac -sourcepath .. -d out *.java
    java -cp out duplicate.DuplicateTests

    # Windows PowerShell
    javac -sourcepath .. -d out (Get-ChildItem -Filter *.java).FullName
    java -cp out duplicate.DuplicateTests

Expected last line: `40 passed, 0 failed`

## The rules

| Action | Rule | If broken |
|---|---|---|
| Confirm and link | Candidate must be Pending; only an administrator | 409 / 403 |
| Confirm and link | The possible duplicate must still be Submitted or Pending, because a confirmed duplicate receives no separate assignment | 409 |
| Not a duplicate (dismiss) | Candidate must be Pending; only an administrator | 409 / 403 |

A candidate is decided once. The decision, the reviewer and the time are
recorded together, matching the table's CHECK.

## Which report is which

The table stores the smaller report ID first, and a new request always has the
larger ID, so:

| Table column | Name here | Meaning |
|---|---|---|
| `issue_report_id` | `primaryReportId` | The existing request |
| `candidate_report_id` | `duplicateReportId` | The newer request that may duplicate it |

`DuplicateRecord` enforces the table's rules, so an invalid row cannot be built:
smaller ID first, never paired with itself, and reviewed decisions must have a
reviewer and review time while Pending ones must have neither.

## After a duplicate is confirmed

The spec says a confirmed duplicate is kept for audit, receives no separate
assignment, and its status follows the primary request. Two helpers support that:

- `isConfirmedDuplicate(reportId, records)`: use it to refuse assigning staff to
  that report.
- `primaryOf(reportId, records)`: use it to show the primary's status for it.

## Using it from the API later

    // POST /api/issues/{id}/duplicates/{dupId}/confirm
    ReviewResult result = DuplicateReview.confirm(
            record, duplicateReportStatus,
            new Actor(currentUser.getId(), Role.fromText(currentUser.getRole())),
            Instant.now());

    if (result.rejected()) {
        return response(result.httpStatus(), result.message());
    }
    duplicateRepository.save(result.record());   // decision, reviewedBy, reviewedAt

`dismiss(record, reviewer, now)` works the same way for the `.../dismiss` endpoint.

## Notes for the database

- `duplicate_candidates` has no column for the similarity percentage, but the
  spec's `GET /api/issues/{id}/duplicates` returns "candidates with similarity".
  Either add a column, or recompute the similarity when listing.
- There is no column linking a duplicate to its primary. The Confirmed row is
  the link, which is what `primaryOf` reads.
