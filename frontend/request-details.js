// Display the selected request's details, status progress, and messages.
// Keep each staff question and its replies together in a dropdown.

const requestId = new URLSearchParams(window.location.search).get("id");

// Fill the page with the selected request.
function displayRequestDetails(request) {
    if (request) {
        document.getElementById("detail-id").textContent = request.id;
        document.getElementById("detail-description").textContent =
            request.description;
        document.getElementById("detail-location").textContent =
            request.campus + " — " +
            request.building + " — " +
            request.specific_location;

        // Show the status and give CSS a way to style the badge.
        const statusBadge = document.getElementById("detail-status");
        statusBadge.textContent = request.status;
        statusBadge.dataset.status = request.status;

        document.getElementById("detail-category").textContent =
            request.category || "Not assigned yet";
        document.getElementById("detail-observed").textContent =
            request.observedTime || "Not recorded";
        document.getElementById("detail-last-update").textContent =
            request.updatedTime || request.createdTime || "Not recorded";
        document.getElementById("detail-comments").textContent =
            request.additionalComments?.trim() ||
            "No additional comments provided.";

        // Show the attachment when one is available.
        const attachment = document.getElementById("staff-attachment");

        if (attachment && request.attachmentUrl) {
            const image = document.getElementById("staff-attachment-image");
            image.src = request.attachmentUrl;
            attachment.hidden = false;
        }

        // Define the progress steps for the current page.
        const statuses = document.body.dataset.view === "staff"
            ? ["Submitted", "Pending", "Assigned", "In Progress", "Resolved", "Closed"]
            : ["Submitted", "Pending", "Assigned", "In Progress", "Closed"];

        const progressList = document.getElementById("status-progress");

        // Display the completed, current, and upcoming steps.
        function renderStatusProgress() {
            progressList.replaceChildren();

            const currentStatusIndex = statuses.indexOf(request.status);

            statuses.forEach(function (status, index) {
                const step = document.createElement("li");
                const marker = document.createElement("span");
                const text = document.createElement("div");
                const title = document.createElement("strong");
                const caption = document.createElement("p");

                marker.className = "status-marker";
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
                progressList.appendChild(step);
            });
        }

        renderStatusProgress();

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

        // Give the request a messages array if it doesn't have one.
        const requestMessages = request.messages ?? (request.messages = []);

        // Sort a copy without reordering the original messages array.
        const messages = [...requestMessages].sort(function (a, b) {
            return latestActivity(b) - latestActivity(a);
        });

        const messagesList = document.getElementById("messages-list");
        const messagesEmpty = document.getElementById("messages-empty");

        messagesEmpty.hidden = messages.length > 0;
        messagesList.hidden = messages.length === 0;

        // Display updates and inquiry threads.
        messages.forEach(function (message) {
            const item = document.createElement("li");
            item.className = "message";

            const heading = document.createElement("strong");
            heading.textContent =
                `${message.author} · ${new Date(message.postedAt).toLocaleString()}`;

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

            summary.textContent = message.needsReply
                ? `${message.text} — Response needed`
                : message.text;

            const replies = document.createElement("ul");
            replies.className = "inquiry-replies";

            thread.append(summary, heading, replies);

            // Display a reply inside its inquiry.
            function showReply(reply) {
                const entry = document.createElement("li");
                entry.className = "message message-reply";

                const byline = document.createElement("strong");
                byline.textContent = `${reply.author} · ${reply.postedAt}`;

                const body = document.createElement("p");
                body.textContent = reply.text;

                entry.append(byline, body);
                replies.appendChild(entry);
            }

            (message.replies ?? []).forEach(showReply);

            // Let students answer questions that need a reply.
            if (message.needsReply && document.body.dataset.view !== "staff") {
                const form = document.createElement("form");
                const label = document.createElement("label");
                const input = document.createElement("textarea");
                const button = document.createElement("button");

                label.textContent = "Your reply";
                input.rows = 4;
                input.required = true;
                label.appendChild(input);

                button.type = "submit";
                button.textContent = "Send reply";

                form.append(label, button);
                thread.appendChild(form);

                // Save the student's reply before showing it as sent.
form.addEventListener("submit", async function (event) {
    event.preventDefault();

    const replyText = input.value.trim();

    if (!replyText || button.disabled) {
        return;
    }

    button.disabled = true;
    button.textContent = "Sending...";

    let feedback = form.querySelector('[role="status"]');

    if (!feedback) {
        feedback = document.createElement("p");
        feedback.setAttribute("role", "status");
        form.appendChild(feedback);
    }

    feedback.textContent = "";

    try {
        const response = await fetch(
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

        // Reload the saved conversation from the database.
        window.location.reload();
    } catch (error) {
        console.error(error);
        feedback.textContent =
            error.message || "Unable to save your reply. Please try again.";

        button.disabled = false;
        button.textContent = "Send reply";
    }
});
            }

            item.appendChild(thread);
            messagesList.appendChild(item);
        });

        // Let staff post a local update or inquiry.
        const staffMessageForm = document.getElementById("staff-message-form");

        if (staffMessageForm) {
            staffMessageForm.addEventListener("submit", function (event) {
                event.preventDefault();

                const type = document.getElementById("staff-message-type").value;
                const input = document.getElementById("staff-message-text");
                const messageText = input.value.trim();

                if (!messageText) {
                    return;
                }

                const message = {
                    type,
                    author: "Staff",
                    text: messageText,
                    postedAt: new Date().toISOString(),
                    needsReply: type === "inquiry",
                    replies: []
                };

                requestMessages.unshift(message);

                const item = document.createElement("li");
                item.className = "message";

                const byline = document.createElement("strong");
                byline.textContent =
                    `Staff · ${new Date(message.postedAt).toLocaleString()}`;

                if (message.needsReply) {
                    const thread = document.createElement("details");
                    const summary = document.createElement("summary");

                    summary.textContent = `${message.text} — Response needed`;
                    thread.append(summary, byline);
                    item.appendChild(thread);
                } else {
                    const body = document.createElement("p");
                    body.textContent = message.text;

                    item.append(byline, body);
                }

                messagesList.prepend(item);
                messagesList.hidden = false;
                messagesEmpty.hidden = true;
                staffMessageForm.reset();
            });
        }

        // Set up staff controls when the resolution form exists.
        const resolutionForm = document.getElementById("staff-resolution-form");

        if (resolutionForm) {
            const startButton = document.getElementById("staff-start-work");
            const resolveButton = document.getElementById("staff-show-resolution");
            const cancelButton = document.getElementById("staff-cancel-resolution");
            const noteInput = document.getElementById("resolution-note");
            const result = document.getElementById("resolution-result");

            // Show the actions available for the request's current status.
            function showStaffActions() {
                startButton.hidden = request.status !== "Assigned";
                resolveButton.hidden = request.status !== "In Progress";
                resolutionForm.hidden = true;

                result.textContent = request.status === "Resolved"
                    ? `Awaiting administrator review. ${request.resolutionNote ?? ""}`.trim()
                    : "";
            }

            // Update the local status, timestamp, and progress display.
            function updateStaffStatus(status) {
                request.status = status;
                request.updatedTime = new Date().toISOString();

                document.getElementById("detail-last-update").textContent =
                    new Date(request.updatedTime).toLocaleString();

                statusBadge.textContent = status;
                statusBadge.dataset.status = status;

                renderStatusProgress();
                showStaffActions();
            }

            startButton.addEventListener("click", function () {
                updateStaffStatus("In Progress");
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

                const note = noteInput.value.trim();

                if (!note || request.status !== "In Progress") {
                    return;
                }

                request.resolutionNote = note;
                updateStaffStatus("Resolved");
            });

            showStaffActions();
        }

        // Show the details after filling in the page.
        document.getElementById("request-details").hidden = false;
    } else {
        document.getElementById("request-not-found").hidden = false;
    }
}

// Load database details for students and keep staff sample data for now.
async function loadRequestDetails() {
    const notFound = document.getElementById("request-not-found");

    try {
        if (!requestId) {
            displayRequestDetails(null);
            return;
        }

        if (document.body.dataset.view === "staff") {
            const sampleRequest = requests.find(function (item) {
                return String(item.id) === requestId;
            });

            displayRequestDetails(sampleRequest);
            return;
        }

        const response = await fetch(
            "/api/student/issues/" + encodeURIComponent(requestId)
        );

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