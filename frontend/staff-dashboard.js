// Display reports assigned to the staff member selected by the backend.
const staffIssuesList = document.getElementById("staff-issues-list");
const assignedCount = document.getElementById("staff-assigned-count");
const highPriorityCount = document.getElementById("staff-high-priority-count");
const activeCount = document.getElementById("staff-active-count");

// Show a loading, empty, or error message across the table.
function showTableMessage(message) {
    staffIssuesList.replaceChildren();

    const cell = staffIssuesList.insertRow().insertCell();
    cell.colSpan = 6;
    cell.textContent = message;
}

// Build the table and update its summary counts.
function displayStaffIssues(issues) {
    staffIssuesList.replaceChildren();

    const highPriority = issues.filter(function (issue) {
        return issue.priority === "High" && issue.status !== "Resolved";
    }).length;

    const active = issues.filter(function (issue) {
        return issue.status !== "Resolved";
    }).length;

    assignedCount.textContent = String(issues.length).padStart(2, "0");
    highPriorityCount.textContent = String(highPriority).padStart(2, "0");
    activeCount.textContent =
        `${active} active ${active === 1 ? "report" : "reports"}`;

    if (issues.length === 0) {
        showTableMessage("No issues are assigned to you.");
        return;
    }

    const now = Date.now();
    const deadline = issue => issue.responseDueAt ? Date.parse(issue.responseDueAt) : Infinity;
    const overdue = issue => deadline(issue) < now;
    const priority = { High: 0, Medium: 1, Low: 2 };
    const priorityRank = issue => priority[issue.priority] ?? 3;
    const ordered = issues.toSorted((a, b) =>
        Number(a.status === "Resolved") - Number(b.status === "Resolved") ||
        Number(overdue(b)) - Number(overdue(a)) ||
        priorityRank(a) - priorityRank(b) ||
        deadline(a) - deadline(b)
    );

    ordered.forEach(function (request) {
        const row = staffIssuesList.insertRow();

        const report = document.createElement("th");
        report.scope = "row";
        report.textContent = `LF-${request.id}`;
        row.appendChild(report);

        row.insertCell().textContent = request.description;

        row.insertCell().textContent = [
            request.campus,
            request.building,
            request.specific_location
        ].filter(Boolean).join(" · ");

        row.insertCell().textContent = request.priority || "Not set";

        // Staff update status on the details page.
        const status = row.insertCell();
        status.textContent = request.status;
        if (request.responseDueAt) {
            const due = document.createElement("small");
            due.className = "staff-queue-note";
            const date = new Date(request.responseDueAt);
            due.textContent = overdue(request)
                ? "First response overdue"
                : "First response due " + date.toLocaleString([], {
                    dateStyle: "medium", timeStyle: "short"
                });
            status.append(due);
        }
        if (request.waitingForStudent) {
            const waiting = document.createElement("small");
            waiting.className = "staff-queue-note";
            waiting.textContent = "Waiting for student reply";
            status.append(waiting);
        }

        const link = document.createElement("a");
        link.href =
            "staff-request-details.html?id=" +
            encodeURIComponent(request.id);
        link.textContent = "View details";

        row.insertCell().appendChild(link);
    });
}

// Load assigned reports from SQLite through the backend.
async function loadStaffIssues() {
    showTableMessage("Loading assigned issues...");
    assignedCount.textContent = "—";
    highPriorityCount.textContent = "—";
    activeCount.textContent = "Loading reports...";

    try {
        const response = await fetch("/api/staff/issues", {
            cache: "no-store"
        });

        if (!response.ok) {
            throw new Error("Could not load assigned issues.");
        }

        const issues = await response.json();
        displayStaffIssues(issues);
    } catch (error) {
        console.error(error);

        showTableMessage(
            "Unable to load assigned issues. Please try refreshing."
        );
        activeCount.textContent = "Reports unavailable";
    }
}

loadStaffIssues();
