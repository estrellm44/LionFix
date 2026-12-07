# LionFix Notification Messages

Builds the in-app notifications for each event in the spec: who is told, and
what the message says. It covers tests T-01, T-08, T-09 and T-11.

Plain Java with no dependencies: no Spring Boot, database or build tool needed.
It only builds the notifications. It does not save or send anything; the
caller saves them in the notifications table and the bell displays them.
Notifications appear only inside the application (spec limitation L-5).

## Run the tests

Needs a JDK (check with `javac -version`). This folder uses `IssueStatus` from
the sibling `workflow` folder, so that file is added to the compile command.
From this folder:

    # Mac / Linux
    javac -d out ../workflow/IssueStatus.java *.java
    java -cp out notification.NotificationTests

    # Windows PowerShell
    javac -d out ..\workflow\IssueStatus.java (Get-ChildItem -Filter *.java).FullName
    java -cp out notification.NotificationTests

Expected last line: `31 passed, 0 failed`

The Run button above main in NotificationTests.java also works in VS Code.

## Who is told what

| Event | Spec | Method | Recipient | Example text |
|---|---|---|---|---|
| Report submitted | UC-01, T-01 | `reportSubmitted` | Student | Your report LF-12 has been submitted. |
| Report assigned | UC-03, T-09 | `reportAssigned` | Student and staff member | Your report LF-12 has been assigned to a staff member. / You have been assigned report LF-12. |
| Status changed | UC-04, T-11 | `statusChanged` | Student | Work has started on your report LF-12. |
| Staff asks for information | UC-04 A3 | `infoRequested` | Student | Staff requested more information about your report LF-12. |
| Student replies | UC-02 A3, T-08 | `replyReceived` | Assigned staff member | The student replied to your question on report LF-12. |

`statusChanged` words each change differently: work started, resolved and
awaiting final review, closed, or sent back for more work (Resolved to In
Progress). Any other change says "The status of your report LF-12 is now ...".

## What a notification contains

`Notification` matches the notifications table: `recipientId`,
`issueReportId` and `body`. The database fills in `created_at`, and `read_at`
stays empty until the person opens it. The body can never be blank, which
matches the table's CHECK.

The `type` (`NotificationType`) is kept so the caller knows what happened,
but the table has no type column, so it is not stored. The spec names
`STATUS_CHANGED` and `INFO_REQUESTED`; the other three types are ours.

## Using it from the API later

    // after saving a successful assignment (T-09)
    for (Notification n : NotificationMessages.reportAssigned(studentId, staffId, reportId)) {
        notificationRepository.save(n.recipientId(), n.issueReportId(), n.body());
    }

    // after a status change that StatusWorkflow allowed (T-11)
    Notification n = NotificationMessages.statusChanged(
            studentId, reportId, oldStatus, newStatus);   // IssueStatus values

## Things to confirm as a team

- **Report ID format.** Messages use `LF-12`, matching what the pages show. The
  spec writes `LF-nnnn`; if IDs get padded later, change `reportLabel` (the one
  place the format lives).
- **Students and "Resolved".** The spec tells the student about every status
  change, so a resolved report gets a message. The student progress bar on the
  details page does not show a Resolved step yet.
- **Keeping a report pending** (`Pending`) is not described as notifying the
  student, so the assignment folder does not ask for one. If the team wants one,
  `statusChanged` already words it ("... is now Pending").
