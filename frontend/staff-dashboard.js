// Use a sample staff ID until we connect sign-in.
const currentStaffId = 1;
const staffIssuesList = document.getElementById("staff-issues-list");

// Staff can advance an issue one step at a time. Admins handle closure.
const nextStaffStatus = {
    "Assigned": "In Progress",
    "In Progress": "Resolved"
};

function displayStaffIssues() {
    staffIssuesList.replaceChildren();

    const assignedIssues = requests.filter(function (request) {
        return request.assignedStaffId === currentStaffId &&
            request.status !== "Closed";
    });

    const highPriorityCount = assignedIssues.filter(function (issue) {
        return issue.priority === "High" && issue.status !== "Resolved";
    }).length;
    
    document.getElementById("staff-assigned-count").textContent =
        String(assignedIssues.length).padStart(2, "0");
    
    document.getElementById("staff-high-priority-count").textContent =
        String(highPriorityCount).padStart(2, "0");

        const activeCount = assignedIssues.filter(function (issue) {
            return issue.status !== "Resolved";
        }).length;
        
        document.getElementById("staff-active-count").textContent =
            `${activeCount} active ${activeCount === 1 ? "report" : "reports"}`;

    assignedIssues.sort(function (a, b) {
        if (a.status === b.status) return 0;
        if (a.status === "Resolved") return 1;
        if (b.status === "Resolved") return -1;
        return 0;
    });

    if (assignedIssues.length === 0) {
        const cell = staffIssuesList.insertRow().insertCell();
        cell.colSpan = 6;
        cell.textContent = "No issues are assigned to you.";
        return;
    }

    assignedIssues.forEach(function (request) {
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

        // Show the current status without letting staff edit it here.
        row.insertCell().textContent = request.status;

        const link = document.createElement("a");
        link.href = `staff-request-details.html?id=${encodeURIComponent(request.id)}`;        link.textContent = "View details";
        row.insertCell().appendChild(link);
    });
}

displayStaffIssues();