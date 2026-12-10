# LionFix

**Campus Service Request Management**

Reporting a campus issue can mean finding the right department and following up across several channels. LionFix gives students one place to submit and track requests, staff a queue for assigned work, and administrators a shared view for routing and reviewing reports.

## Features

- **Student:** Submit reports with an optional photo, track them by ID, receive notifications, and reply to staff questions.
- **Staff:** Prioritize assigned work, check response deadlines, request information, and record resolutions.
- **Administrator:** Review recommendations and possible duplicates, assign available staff, and close resolved reports or return them for more work. Manage accounts, availability, and analytics.

## Screenshots

The screenshots show the running application with fictional demo data.

| Student report tracking | Staff assignment queue |
| --- | --- |
| ![Student dashboard with report filters and tracking IDs](docs/screenshots/student-dashboard.png) | ![Staff queue with an assigned report and first-response deadline](docs/screenshots/staff-dashboard.png) |

![Administrator reviewing a report, its suggested classification, and a possible duplicate](docs/screenshots/administrator-review.png)

## Getting Started

### Prerequisites

- JDK 25, the `sqlite3` command-line tool, and a browser.
- For the commands below, a macOS or Linux shell, `curl` or `wget`, and `unzip`. The Maven Wrapper downloads Maven and project dependencies on the first run, which requires access to Maven Central.

### 1. Initialize a fresh demo database

From the repository root, run:

```sh
(
  set -e
  if [ -e database/lionfix.db ]; then
    printf '%s\n' 'Using the existing database.'
    exit 0
  fi

  setup_dir=$(mktemp -d database/.lionfix-setup.XXXXXX)
  trap 'rm -f "$setup_dir/lionfix.db"; rmdir "$setup_dir"' EXIT

  sqlite3 -batch -bail "$setup_dir/lionfix.db" < database/schema.sql
  sqlite3 -batch -bail "$setup_dir/lionfix.db" < database/seed.sql
  ln "$setup_dir/lionfix.db" database/lionfix.db
)
```

Setup installs the demo database only after both scripts succeed. It leaves any existing database untouched.

### 2. Start LionFix

From the repository root:

```sh
cd backend/lionfix
./mvnw "-Dspring-boot.run.arguments=--server.address=127.0.0.1 --server.port=${LIONFIX_PORT:-8080}" spring-boot:run
```

Open [http://127.0.0.1:8080/login.html](http://127.0.0.1:8080/login.html). If port 8080 is busy, run `export LIONFIX_PORT=8081` before starting and use that port in the URL. Press **Ctrl+C** to stop the server.

Start the app from `backend/lionfix` so it can locate the frontend, database, and uploads.

### 3. Try the demo

| Role | Example email |
| --- | --- |
| Student | `katniss@example.com` |
| Staff | `haymitch@example.com` |
| Administrator | `plutarch@example.com` |

Use the password labeled **Local demo password** in [the seed script](database/seed.sql) for these fictional accounts. Keep the seeded accounts for localhost demonstrations.

1. Sign in as a Student and submit a report. Save its tracking ID.
2. Sign in as Administrator, find that report, review the classification, and assign it to Haymitch in Facilities.
3. Sign in as Staff, start work, and ask the student a question. Reply as Student, then sign back in as Staff to resolve the report.
4. Sign in as Administrator, open **Ready to close**, and close the report. Confirm the final status on the Student dashboard.

## Architecture

**Stack:** HTML, CSS, JavaScript, Java 25, Spring Boot 4.2.0, Spring Security, Spring JDBC, and SQLite.

Spring Boot serves the pages and REST API. Services apply workflow rules, repositories store report data, and photo files live in a local upload directory.

```mermaid
flowchart LR
    Browser["Browser: HTML, CSS, JavaScript"]
    Security["Spring Security"]
    Controllers["REST controllers"]
    Services["Services and workflow rules"]
    Repositories["Spring JDBC repositories"]
    SQLite[("SQLite")]
    Uploads["Local photo storage"]

    Browser -->|"HTTP, JSON, multipart uploads"| Security
    Security --> Controllers
    Security --> StaticPages["Static frontend"]
    StaticPages --> Browser
    Controllers --> Services
    Services --> Repositories
    Repositories --> SQLite
    Services --> Uploads
```

### Request lifecycle

```mermaid
stateDiagram-v2
    state "In Progress" as InProgress
    [*] --> Submitted
    Submitted --> Pending: Administrator keeps pending
    Submitted --> Assigned: Administrator assigns staff
    Pending --> Assigned: Administrator assigns staff
    Assigned --> InProgress: Assigned staff starts work
    InProgress --> Resolved: Assigned staff records resolution
    Resolved --> Closed: Administrator closes
    Resolved --> InProgress: Administrator returns for more work
```

A confirmed duplicate follows the progress of its primary report.

## Project Structure

| Path | Contents |
| --- | --- |
| `frontend/` | Role dashboards, request screens, shared navigation, and styles |
| `backend/lionfix/` | Spring Boot application, Java workflow rules, Maven Wrapper, and tests |
| `database/` | SQLite schema and fictional demo data scripts |
| `uploads/` | Local photo storage |
| `docs/screenshots/` | Screenshots captured from a disposable demo instance |

## Testing

From the repository root, run the Java suite in an isolated checkout:

```sh
cd backend/lionfix
./mvnw test
```

Maven runs the Spring context check, SQLite-backed account and request ownership tests, image integrity tests, and the six standalone domain suites. The domain suites cover assignment, duplicate review, notifications, classification, validation, and status transitions.

For the optional frontend syntax check, run this from the repository root with Node.js installed:

```sh
(
  for file in frontend/*.js; do
    node --check "$file" || exit 1
  done
)
```

## Implementation Notes

- **Database:** Use the current scripts for a fresh SQLite database. They do not migrate older databases. Keep existing database files and their matching uploads together, and use a separate checkout with a fresh database for demos of the current version.
- **Attachments:** One JPG or PNG per report, up to 10 MB and 32 megapixels.
- **Classification:** Recommendations come from local rules. Administrators choose final classifications and decide whether to link possible duplicates.
- **Scope:** LionFix is for non-emergency reports. Students and staff receive in-app notifications.

## Contributors

- Charles Verna
- Meldies Estrella
- Nirav Patel
- Edward Richmond

Developed as part of the Software Engineering program at The Pennsylvania State University.
