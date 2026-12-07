# LionFix Assignment Rules

Rules for assigning a report to a staff member. It implements spec use case
UC-03 (Review and Assign), including alternative flow A1, and covers tests
T-09, T-10 and T-28. It matches what the administrator page already does, so
the server and the page agree.

Plain Java with no dependencies: no Spring Boot, database or build tool needed.
It only decides. It does not save anything or send notifications; the caller
does both when the decision is not rejected.

## Run the tests

Needs a JDK (check with `javac -version`). This folder uses `IssueStatus` from
the sibling `workflow` folder, so that file is added to the compile command.
From this folder:

    # Mac / Linux
    javac -d out ../workflow/IssueStatus.java *.java
    java -cp out assignment.AssignmentTests

    # Windows PowerShell
    javac -d out ..\workflow\IssueStatus.java (Get-ChildItem -Filter *.java).FullName
    java -cp out assignment.AssignmentTests

Expected last line: `37 passed, 0 failed`

The Run button above main in AssignmentTests.java also works in VS Code.

## The rules

- Only reports with status SUBMITTED or PENDING can be assigned (UC-03 precondition).
- A staff member can receive a report only if they are in the chosen department,
  available (`staff_members.available`), and active (`users.active`).
- If nobody qualifies, the report stays **Pending** with a warning, and the
  administrator may choose another department (A1, T-10).
- Otherwise the administrator must pick one of the available staff. Picking
  someone unavailable, inactive, from another department, or who does not exist
  is rejected. This also catches someone who became unavailable after the page loaded.
- "Keep pending" saves the review without choosing anyone.

## Results

| Outcome | New status | HTTP | When |
|---|---|---|---|
| `ASSIGNED` | Assigned | 200 | A valid staff member was chosen |
| `PENDING` | Pending | 200 | Nobody available, or "Keep pending"; the message is the warning |
| `REJECTED` | none | 400 | Missing or invalid department or staff choice |
| `REJECTED` | none | 409 | The report is not Submitted or Pending |

This matches the spec's `PUT /api/issues/{id}/assignment`, which answers
ASSIGNED or PENDING.

## Using it from the API later

    AssignmentRules rules = AssignmentRules.withDefaults();

    AssignmentDecision decision = rules.assign(
            IssueStatus.fromText(report.getStatus()),
            requestedDepartment, requestedStaffId, allStaff);

    if (decision.rejected()) {
        return response(decision.httpStatus(), decision.message());
    }
    // Save decision.newStatus() and decision.assigneeId() (end any old
    // assignment row, add a new one), then notify the student and, if
    // assigned, the staff member.

`rules.findAvailableStaff(department, allStaff)` returns the people to show in
the staff dropdown, sorted by name (the spec's `UserService.findAvailableStaff`).

Build `StaffMember` objects from the users and staff_members tables. Departments
come from the departments table; `new AssignmentRules(departmentNames)` takes
them if they change, and `withDefaults()` uses the three in schema.sql.

## Fits with the status workflow

This folder reuses `IssueStatus` from the `workflow` folder, so there is one
definition of the statuses. The status changes here (Submitted or Pending to
Assigned, Submitted to Pending) are the same ones `StatusWorkflow` allows for
administrators, so the two agree. Once both folders move into the Spring Boot
project, the extra path in the compile command goes away.

## Not covered

Reassigning a report that is already Assigned is not in the spec's main flows,
so it is rejected (409). The assignments table has `ended_at`, which suggests
it is planned for later.
