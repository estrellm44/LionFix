# LionFix Report Validation

Server-side checks for a new report. It implements the validation in spec use
case UC-01 (Submit Service Request): alternative flows A1 and A2 and
restriction R-4. It covers tests T-01, T-02, T-03 and T-29.

Plain Java with no dependencies: no Spring Boot, database or build tool needed.

It only checks; it never stores or changes anything, so a failed report leaves
nothing behind.

## Run the tests

Needs a JDK (check with `javac -version`). From this folder:

    # Mac / Linux
    javac -d out *.java
    java -cp out validation.ValidationTests

    # Windows PowerShell
    javac -d out (Get-ChildItem -Filter *.java).FullName
    java -cp out validation.ValidationTests

Expected last line: `35 passed, 0 failed`

The Run button above main in ValidationTests.java also works in VS Code.

## Why the server checks too

The browser form (`report-issue.js`) checks fields to help the student, but
anyone can call the API directly. The server has to make the same checks
itself. The form's 1 MB photo limit is a temporary stand-in for the real
10 MB rule enforced here.

## The rules

| Field (JSON name) | Rule |
|---|---|
| `description` | Required, up to 200 characters |
| `category` | Required, must be in the categories list |
| `campus` | Required, must be in the campuses list |
| `building` | Required, up to 100 characters |
| `specificLocation` | Required, up to 200 characters |
| `timeObserved` | Required, not in the future (5 minutes of clock difference allowed) |
| `comments` | Optional, up to 2000 characters |
| `photo` | Optional. JPG or PNG only, 1 byte to 10 MB, and the file's own bytes must match its type (R-4, A2, T-03) |

Whitespace-only text counts as empty. Category and campus names are compared
ignoring case and punctuation, so "main-campus", "Main campus" and
"Main Campus" all match.

The text length limits are not in the spec; they are generous defaults at the
top of `ReportValidator.java` and easy to change.

## Using it from the API later

    ReportValidator validator = ReportValidator.withDefaults();

    ValidationResult result = validator.validate(new NewReport(
            description, category, campus, building, specificLocation,
            timeObserved, comments,
            photo == null ? null : new Photo(
                    photo.getOriginalFilename(), photo.getContentType(),
                    photo.getSize(), firstEightBytes)));   // may be null

    if (!result.valid()) {
        return response(400, result.errorsByField());  // {"photo": "The photo must be..."}
    }
    // otherwise classify, store and notify

Use the values from the `NewReport` (not the raw request) when saving: they
are already trimmed.

`errorsByField()` uses the same names as the API, so the client can show each
message beside its field (A1, T-29) and keep the other entries.

## Categories and campuses

`withDefaults()` uses the four categories and the one campus from
`schema.sql`. Since categories are meant to grow, the real backend should
build the validator with `new ReportValidator(categoryNames, campusNames, clock)`
and load the names from the database.
