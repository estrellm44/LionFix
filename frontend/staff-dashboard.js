// Display reports assigned to the staff member selected by the backend.
const staffIssuesList = document.getElementById("staff-issues-list");
const assignedCount = document.getElementById("staff-assigned-count");
const highPriorityCount = document.getElementById("staff-high-priority-count");
const activeCount = document.getElementById("staff-active-count");
const staffFilter = document.getElementById("staff-filter");
let assignedIssues = [];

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

    const filters = {
        all: () => true,
        active: issue => issue.status !== "Resolved",
        waiting: issue => issue.waitingForStudent && issue.status !== "Resolved",
        resolved: issue => issue.status === "Resolved"
    };
    const visible = issues.filter(filters[staffFilter.value]);
    document.getElementById("staff-filter-count").textContent = `${visible.length} of ${issues.length} reports`;
    if (visible.length === 0) {
        showTableMessage(issues.length === 0
            ? "No issues are assigned to you."
            : "No assigned reports match this view.");
        return;
    }

    const now = Date.now();
    const deadline = issue => issue.responseDueAt ? Date.parse(issue.responseDueAt) : Infinity;
    const overdue = issue => deadline(issue) < now;
    const priority = { High: 0, Medium: 1, Low: 2 };
    const priorityRank = issue => priority[issue.priority] ?? 3;
    const ordered = visible.toSorted((a, b) =>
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

        const priorityBadge = document.createElement("span");
        priorityBadge.className = "priority-badge";
        priorityBadge.dataset.priority = request.priority || "";
        priorityBadge.textContent = request.priority || "Not set";
        row.insertCell().append(priorityBadge);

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

        assignedIssues = await response.json();
        document.getElementById("staff-filter-bar").hidden = assignedIssues.length === 0;
        displayStaffIssues(assignedIssues);
    } catch (error) {
        console.error(error);

        showTableMessage(
            "Unable to load assigned issues. Please try refreshing."
        );
        activeCount.textContent = "Reports unavailable";
    }
}

loadStaffIssues();
staffFilter.addEventListener("change", () => displayStaffIssues(assignedIssues));
