# LionFix Status Workflow

Rules for changing a report's status. It answers one question: may this user
move this report from status A to status B? It implements the validation in
spec use case UC-04 (Update Status) and covers tests T-11 to T-14.

Plain Java with no dependencies: no Spring Boot, database or build tool needed.
It only decides; it does not save anything. The caller applies the change when
the result is allowed.

## Run the tests

Needs a JDK (check with `javac -version`). From this folder:

    # Mac / Linux
    javac -d out *.java
    java -cp out workflow.WorkflowTests

    # Windows PowerShell
    javac -d out (Get-ChildItem -Filter *.java).FullName
    java -cp out workflow.WorkflowTests

Expected last line: `32 passed, 0 failed`

The Run button above main in WorkflowTests.java also works in VS Code.

## The rules

| From | To | Who |
|---|---|---|
| Submitted | Pending | Administrator |
| Submitted, Pending | Assigned | Administrator |
| Assigned | In Progress | The assigned staff member |
| In Progress | Resolved | The assigned staff member |
| Resolved | Closed | Administrator |
| Resolved | In Progress (return for more work) | Administrator |

Anything else is invalid. Students can never change a status, and staff can
only act on reports assigned to them (spec R-2).

## Results and HTTP codes

`StatusWorkflow.check(current, requested, actor, assigneeId)` returns:

| Outcome | HTTP | When |
|---|---|---|
| `ALLOWED` | 200 | The change may go ahead |
| `INVALID_TRANSITION` | 409 | Not a valid step; `allowedNext()` lists what this user could choose instead |
| `FORBIDDEN` | 403 | Wrong role, or staff who is not the assignee |

Permission is checked before the transition, so a user who may not touch a
report learns nothing about its status rules.

`StatusWorkflow.allowedNext(current, actor, assigneeId)` returns the statuses a
user can move the report to, for building buttons or dropdowns.

## Using it from the API later

    TransitionResult result = StatusWorkflow.check(
            IssueStatus.fromText(report.getStatus()),
            IssueStatus.fromText(requestedStatus),
            new Actor(currentUser.getId(), Role.fromText(currentUser.getRole())),
            assignedStaffId);          // null if nobody is assigned

    if (!result.allowed()) {
        return response(result.httpStatus(), result.message(), result.allowedNext());
    }
    // otherwise save the new status

## Note for the database

Test T-11 says a status change saves "a history entry", but schema.sql has no
table for status history yet. The workflow rules do not need one, but the
backend will if that test is kept.
