// Array for reports loaded from the backend.
let requests = [];

// Greet the student based on the time of day.
const hour = new Date().getHours();
let greeting;

if (hour < 12) {
    greeting = "Good morning";
} else if (hour < 18) {
    greeting = "Good afternoon";
} else {
    greeting = "Good evening";
}

document.getElementById("greeting").textContent = greeting;

// Find the elements used to display requests and pagination.
const emptyMessage = document.getElementById("requests-empty");
const requestsList = document.getElementById("requests-list");
const pagination = document.getElementById("requests-pagination");
const previousButton = document.getElementById("previous-page");
const nextButton = document.getElementById("next-page");
const pageNumber = document.getElementById("page-number");

const requestsPerPage = 4;
let currentPage = 1;

// Display the requests for the current page.
function displayRequests() {
    requestsList.replaceChildren();

    if (requests.length === 0) {
        emptyMessage.hidden = false;
        requestsList.hidden = true;
        pagination.hidden = true;
        return;
    }

    emptyMessage.hidden = true;
    requestsList.hidden = false;

    const totalPages = Math.ceil(requests.length / requestsPerPage);
    const startIndex = (currentPage - 1) * requestsPerPage;
    const pageRequests = requests.slice(
        startIndex,
        startIndex + requestsPerPage
    );

    // Build one card for each issue on this page.
    pageRequests.forEach(function (request) {
        const listItem = document.createElement("li");

        const meta = document.createElement("p");
        meta.className = "issue-card-meta";
        meta.textContent =
            `LF-${request.id} · ${request.category || "Not assigned yet"}`;

        // Reuse the title row and status badge styles from the details page.
        const titleRow = document.createElement("div");
        titleRow.className = "issue-heading-row";

        const title = document.createElement("h3");
        title.className = "issue-card-title";
        title.textContent = request.description;

        const badge = document.createElement("span");
        badge.className = "issue-status";
        badge.textContent = request.status;
        badge.dataset.status = request.status;

        titleRow.append(title, badge);

        const location = document.createElement("p");
        location.className = "issue-card-location";
        location.textContent = [
            request.campus,
            request.building,
            request.specific_location
        ].filter(Boolean).join(" · ");

        const detailsLink = document.createElement("a");
        detailsLink.href = "request-details.html?id=" + request.id;
        detailsLink.textContent = "View details";

        listItem.append(meta, titleRow, location, detailsLink);
        requestsList.appendChild(listItem);
    });

    pagination.hidden = totalPages <= 1;
    pageNumber.textContent = "Page " + currentPage + " of " + totalPages;
    previousButton.disabled = currentPage === 1;
    nextButton.disabled = currentPage === totalPages;
}

// Load the student's reports from SQLite through the backend.
async function loadRequests() {
    emptyMessage.textContent = "Loading your requests...";
    emptyMessage.hidden = false;
    requestsList.hidden = true;
    pagination.hidden = true;

    try {
        const response = await fetch("/api/student/issues");

        if (!response.ok) {
            throw new Error("Could not load requests.");
        }

        // The backend already sorts closed reports last and newest first.
        requests = await response.json();

        const submittedId = new URLSearchParams(window.location.search).get("submitted");
        if (requests.some(request => String(request.id) === submittedId)) {
            const link = document.getElementById("submitted-report-link");
            link.href = "request-details.html?id=" + encodeURIComponent(submittedId);
            link.textContent = "View report LF-" + submittedId;
            document.getElementById("submission-confirmation").hidden = false;
        }

        emptyMessage.textContent = "No submitted requests";
        displayRequests();
    } catch (error) {
        console.error(error);
        emptyMessage.textContent =
            "Unable to load your requests. Please try refreshing.";
        emptyMessage.hidden = false;
        requestsList.hidden = true;
        pagination.hidden = true;
    }
}

// Load reports when the dashboard opens.
loadRequests();

previousButton.addEventListener("click", function () {
    currentPage--;
    displayRequests();
});

nextButton.addEventListener("click", function () {
    currentPage++;
    displayRequests();
});
