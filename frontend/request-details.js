// Include the current session's security token when saving changes.
async function sendDetailsRequest(url, options) {
    const tokenResponse = await fetch("/api/auth/csrf", {
        cache: "no-store"
    });

    if (!tokenResponse.ok) {
        throw new Error(
            "Unable to prepare your changes. Please try again."
        );
    }

    const csrf = await tokenResponse.json();
    const headers = new Headers(options.headers);

    headers.set(csrf.headerName, csrf.token);

    return fetch(url, {
        ...options,
        headers
    });
}

// Convert a database UTC timestamp to the browser's local date and time.
function formatLocalDateTime(value) {
    if (!value) {
        return "Not recorded";
    }

    let timestamp = String(value).trim().replace(" ", "T");

    // SQLite timestamps are stored in UTC.
    if (!/(Z|[+-]\d{2}:\d{2})$/i.test(timestamp)) {
        timestamp += "Z";
    }

    const date = new Date(timestamp);

    if (Number.isNaN(date.getTime())) {
        return "Not recorded";
    }

    return date.toLocaleString("en-US", {
        year: "numeric",
        month: "short",
        day: "numeric",
        hour: "numeric",
        minute: "2-digit"
    });
}

// Identify the selected request and the current page's role.
const requestId = new URLSearchParams(window.location.search).get("id");
const isStaffView = document.body.dataset.view === "staff";

// Fill the page with the selected request.
function displayRequestDetails(request) {
    if (!request) {
        document.getElementById("request-details").hidden = true;
        document.getElementById("request-not-found").hidden = false;
        return;
    }

    document.getElementById("request-not-found").hidden = true;

    document.getElementById("detail-id").textContent = request.id;

    document.getElementById("detail-description").textContent =
        request.description;

    document.getElementById("detail-location").textContent = [
        request.campus,
        request.building,
        request.specific_location
    ].filter(Boolean).join(" — ");

    // Show the status and give CSS a way to style the badge.
    const statusBadge = document.getElementById("detail-status");

    statusBadge.textContent = request.status;
    statusBadge.dataset.status = request.status;

    document.getElementById("detail-category").textContent =
        request.category || "Not assigned yet";

    document.getElementById("detail-observed").textContent =
        formatLocalDateTime(request.observedTime);

    document.getElementById("detail-last-update").textContent =
        formatLocalDateTime(request.updatedTime || request.createdTime);

    document.getElementById("detail-comments").textContent =
        request.additionalComments?.trim() ||
        "No additional comments provided.";

    // Show the attachment when one is available.
    const attachment = document.getElementById("staff-attachment");
    const attachmentImage =
        document.getElementById("staff-attachment-image");

    if (attachment && attachmentImage) {
        attachment.hidden = !request.attachmentUrl;

        if (request.attachmentUrl) {
            attachmentImage.src = request.attachmentUrl;
        } else {
            attachmentImage.removeAttribute("src");
        }
    }

    displayStatusProgress(request);
    displayMessages(request);
    configureStaffMessages(request);
    configureStaffResolution(request);

    // Show the details after filling in the page.
    document.getElementById("request-details").hidden = false;
}

// Display lifecycle stages with their latest recorded dates.
function displayStatusProgress(request) {
    const statuses = [
        "Submitted",
        "Pending",
        "Assigned",
        "In Progress",
        "Resolved",
        "Closed"
    ];

    const progressList = document.getElementById("status-progress");
    const currentStatusIndex = statuses.indexOf(request.status);
    const history = Array.isArray(request.statusHistory)
        ? request.statusHistory
        : [];

    const stageDates = new Map();

    // History is returned in order, so later entries replace earlier dates.
    history.forEach(function (entry) {
        if (entry.newStatus && entry.changedAt) {
            stageDates.set(entry.newStatus, entry.changedAt);
        }
    });

    // The creation time is available even for reports predating history.
    if (!stageDates.has("Submitted") && request.createdTime) {
        stageDates.set("Submitted", request.createdTime);
    }

    // Remove the separate history section if an older version added it.
    document.getElementById("status-history-section")?.remove();

    progressList.replaceChildren();

    statuses.forEach(function (status, index) {
        const step = document.createElement("li");
        const marker = document.createElement("span");
        const text = document.createElement("div");
        const title = document.createElement("strong");
        const caption = document.createElement("p");

        marker.className = "status-marker";
        text.className = "status-step-text";
        title.textContent = status;

        if (currentStatusIndex === -1) {
            marker.textContent = index + 1;
            caption.textContent = "Status unavailable";
        } else if (index < currentStatusIndex) {
            step.className = "is-complete";
            marker.textContent = "✓";
            caption.textContent = "Completed";
        } else if (index === currentStatusIndex) {
            step.className = "is-current";
            step.setAttribute("aria-current", "step");
            marker.textContent = index + 1;
            caption.textContent = "Current status";
        } else {
            marker.textContent = index + 1;
            caption.textContent = "Upcoming";
        }

        text.append(title, caption);
        step.append(marker, text);

        // Linked reports follow their primary's status, but their own history
        // does not provide dates for the primary report's later transitions.
        const usesPrimaryProgress =
            request.primaryReportId != null && status !== "Submitted";

        const recordedDate = stageDates.get(status);

        // Show dates only for stages at or before the current status.
        if (
            recordedDate &&
            !usesPrimaryProgress &&
            currentStatusIndex !== -1 &&
            index <= currentStatusIndex
        ) {
            const date = document.createElement("span");
            date.className = "status-step-date";
            date.textContent = formatLocalDateTime(recordedDate);
            date.setAttribute(
                "aria-label",
                `${status}: ${formatLocalDateTime(recordedDate)}`
            );

            step.appendChild(date);
        }

        progressList.appendChild(step);
    });
}

// Find the most recent posting time for an update or inquiry.
function latestActivity(message) {
    let latest = new Date(message.postedAt).getTime();

    for (const reply of message.replies ?? []) {
        latest = Math.max(
            latest,
            new Date(reply.postedAt).getTime()
        );
    }

    return latest;
}

// Display general updates and inquiry threads.
function displayMessages(request) {
    const messagesList = document.getElementById("messages-list");
    const messagesEmpty = document.getElementById("messages-empty");

    // Sort a copy without changing the original messages array.
    const messages = [...(request.messages ?? [])].sort(function (a, b) {
        return latestActivity(b) - latestActivity(a);
    });

    messagesList.replaceChildren();

    messagesEmpty.hidden = messages.length > 0;
    messagesList.hidden = messages.length === 0;

    messages.forEach(function (message) {
        const item = document.createElement("li");
        const heading = document.createElement("strong");

        item.className = "message";

        heading.textContent =
            `${message.author} · ${formatLocalDateTime(message.postedAt)}`;

        // General updates appear on their own.
        if (message.type !== "inquiry") {
            const body = document.createElement("p");
            body.textContent = message.text;

            item.append(heading, body);
            messagesList.appendChild(item);
            return;
        }

        // Use the staff question as the dropdown title.
        const thread = document.createElement("details");
        const summary = document.createElement("summary");
        const replies = document.createElement("ul");

        summary.textContent = message.needsReply
            ? `${message.text} — Response needed`
            : message.text;

        replies.className = "inquiry-replies";

        thread.append(summary, heading, replies);

        (message.replies ?? []).forEach(function (reply) {
            const entry = document.createElement("li");
            const byline = document.createElement("strong");
            const body = document.createElement("p");

            entry.className = "message message-reply";

            byline.textContent =
                `${reply.author} · ${formatLocalDateTime(reply.postedAt)}`;

            body.textContent = reply.text;

            entry.append(byline, body);
            replies.appendChild(entry);
        });

        // Let students answer questions that need a reply.
        if (message.needsReply && !isStaffView) {
            addStudentReplyForm(thread, request, message);
        }

        item.appendChild(thread);
        messagesList.appendChild(item);
    });
}

// Add a student reply form to an unanswered inquiry.
function addStudentReplyForm(thread, request, message) {
    const form = document.createElement("form");
    const label = document.createElement("label");
    const input = document.createElement("textarea");
    const button = document.createElement("button");
    const feedback = document.createElement("p");

    label.textContent = "Your reply";

    input.rows = 4;
    input.required = true;
    input.maxLength = 2000;

    label.appendChild(input);

    button.type = "submit";
    button.textContent = "Send reply";

    feedback.setAttribute("role", "status");

    form.append(label, button, feedback);
    thread.appendChild(form);

    form.addEventListener("submit", async function (event) {
        event.preventDefault();

        const replyText = input.value.trim();

        if (button.disabled) {
            return;
        }

        feedback.textContent = "";

        if (!replyText || replyText.length > 2000) {
            feedback.textContent =
                "Enter a reply between 1 and 2000 characters.";
            return;
        }

        button.disabled = true;
        button.textContent = "Sending...";

        try {
            const response = await sendDetailsRequest(
                `/api/student/issues/${encodeURIComponent(request.id)}` +
                `/messages/${encodeURIComponent(message.id)}/replies`,
                {
                    method: "POST",
                    headers: {
                        "Content-Type": "application/json"
                    },
                    body: JSON.stringify({ text: replyText })
                }
            );

            if (!response.ok) {
                throw new Error(
                    response.status === 409
                        ? "This question no longer needs a reply. Refresh the page."
                        : "Unable to save your reply. Please try again."
                );
            }

            window.location.reload();
        } catch (error) {
            console.error(error);

            feedback.textContent =
                error.message ||
                "Unable to save your reply. Please try again.";

            button.disabled = false;
            button.textContent = "Send reply";
        }
    });
}

// Configure the form for staff updates and questions.
function configureStaffMessages(request) {
    const staffMessageForm =
        document.getElementById("staff-message-form");

    if (!staffMessageForm || !isStaffView) {
        return;
    }

    const submitButton = staffMessageForm.querySelector(
        'button[type="submit"]'
    );

    const feedback = document.createElement("p");
    feedback.setAttribute("role", "status");
    staffMessageForm.appendChild(feedback);

    // Closed reports remain available for reading.
    staffMessageForm.hidden = request.status === "Closed";

    staffMessageForm.addEventListener("submit", async function (event) {
        event.preventDefault();

        if (submitButton.disabled) {
            return;
        }

        const type = document.getElementById("staff-message-type").value;
        const input = document.getElementById("staff-message-text");
        const text = input.value.trim();

        feedback.textContent = "";

        if (!text || text.length > 2000) {
            feedback.textContent =
                "Enter a message between 1 and 2000 characters.";
            return;
        }

        submitButton.disabled = true;
        submitButton.textContent = "Posting...";

        try {
            const response = await sendDetailsRequest(
                `/api/staff/issues/${encodeURIComponent(request.id)}/messages`,
                {
                    method: "POST",
                    headers: {
                        "Content-Type": "application/json"
                    },
                    body: JSON.stringify({ type, text })
                }
            );

            if (!response.ok) {
                throw new Error(
                    response.status === 409
                        ? "This report is closed. Refresh the page."
                        : "Unable to save your message. Please try again."
                );
            }

            window.location.reload();
        } catch (error) {
            console.error(error);
            feedback.textContent = error.message;
            submitButton.disabled = false;
            submitButton.textContent = "Post message";
        }
    });
}

// Configure staff controls for starting work and resolving an issue.
function configureStaffResolution(request) {
    const resolutionForm =
        document.getElementById("staff-resolution-form");

    if (!resolutionForm || !isStaffView) {
        return;
    }

    const startButton = document.getElementById("staff-start-work");
    const resolveButton = document.getElementById("staff-show-resolution");
    const cancelButton = document.getElementById("staff-cancel-resolution");
    const noteInput = document.getElementById("resolution-note");
    const result = document.getElementById("resolution-result");

    startButton.hidden = request.status !== "Assigned";
    resolveButton.hidden = request.status !== "In Progress";
    resolutionForm.hidden = true;

    result.textContent = request.status === "Resolved"
        ? `Awaiting administrator review. ${request.resolutionNote ?? ""}`.trim()
        : "";

    // Save a staff status change before reloading the report.
    async function updateStaffStatus(status, resolutionNote = "") {
        startButton.disabled = true;
        resolveButton.disabled = true;
        cancelButton.disabled = true;

        const submitButton = resolutionForm.querySelector(
            'button[type="submit"]'
        );

        submitButton.disabled = true;
        result.textContent = "Saving...";

        try {
            const response = await sendDetailsRequest(
                `/api/staff/issues/${encodeURIComponent(request.id)}/status`,
                {
                    method: "PATCH",
                    headers: {
                        "Content-Type": "application/json"
                    },
                    body: JSON.stringify({ status, resolutionNote })
                }
            );

            if (!response.ok) {
                throw new Error(
                    response.status === 409
                        ? "The report changed. Refresh before trying again."
                        : "Unable to save the status. Please try again."
                );
            }

            window.location.reload();
        } catch (error) {
            console.error(error);
            result.textContent = error.message;
        } finally {
            startButton.disabled = false;
            resolveButton.disabled = false;
            cancelButton.disabled = false;
            submitButton.disabled = false;
        }
    }

    startButton.addEventListener("click", function () {
        if (!startButton.disabled) {
            updateStaffStatus("In Progress");
        }
    });

    resolveButton.addEventListener("click", function () {
        resolutionForm.hidden = false;
        resolveButton.hidden = true;
        noteInput.focus();
    });

    cancelButton.addEventListener("click", function () {
        resolutionForm.hidden = true;
        resolveButton.hidden = false;
        resolveButton.focus();
    });

    resolutionForm.addEventListener("submit", function (event) {
        event.preventDefault();

        const submitButton = resolutionForm.querySelector(
            'button[type="submit"]'
        );

        if (submitButton.disabled) {
            return;
        }

        const note = noteInput.value.trim();

        if (!note || request.status !== "In Progress") {
            return;
        }

        if (note.length > 2000) {
            result.textContent =
                "Keep the resolution note to 2000 characters or fewer.";
            return;
        }

        updateStaffStatus("Resolved", note);
    });
}

// Load database details for the signed-in student or staff member.
async function loadRequestDetails() {
    const notFound = document.getElementById("request-not-found");

    try {
        if (!requestId) {
            displayRequestDetails(null);
            return;
        }

        const endpoint = isStaffView
            ? "/api/staff/issues/"
            : "/api/student/issues/";

        const response = await fetch(
            endpoint + encodeURIComponent(requestId),
            { cache: "no-store" }
        );

        if (response.status === 401) {
            window.location.href = "/login.html";
            return;
        }

        if (response.status === 403) {
            document.getElementById("request-details").hidden = true;
            notFound.textContent =
                "You do not have permission to view this report.";
            notFound.hidden = false;
            return;
        }

        if (response.status === 404) {
            displayRequestDetails(null);
            return;
        }

        if (!response.ok) {
            throw new Error("Could not load request details.");
        }

        const request = await response.json();
        displayRequestDetails(request);
    } catch (error) {
        console.error(error);

        document.getElementById("request-details").hidden = true;

        notFound.textContent =
            "Unable to load request details. Please try refreshing.";

        notFound.hidden = false;
    }
}

loadRequestDetails();