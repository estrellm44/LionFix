// Include the current session's security token when saving admin changes.
async function sendAdminRequest(url, options) {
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

// Read backend responses and preserve their error messages.
async function readResponse(response, fallbackMessage) {
    const result = await response.json().catch(function () {
        return null;
    });

    if (!response.ok) {
        throw new Error(
            result?.detail ||
            result?.message ||
            fallbackMessage
        );
    }

    return result;
}

// Load reports and staff accounts through the backend.
let requests = [];
let staffMembers = [];

// Queue and review elements.
const newQueueButton = document.getElementById("new-queue-button");
const resolvedQueueButton =
    document.getElementById("resolved-queue-button");
const newQueueCount = document.getElementById("new-queue-count");
const resolvedQueueCount =
    document.getElementById("resolved-queue-count");
const queueHeading = document.getElementById("queue-heading");
const queueEmpty = document.getElementById("administrator-queue-empty");
const issuesList = document.getElementById("administrator-issues-list");
const reviewSection = document.getElementById("administrator-review");

// Classification controls.
const classificationForm =
    document.getElementById("administrator-classification-form");
const categorySelect = document.getElementById("review-final-category");
const prioritySelect = document.getElementById("review-final-priority");
const keepStudentButton = document.getElementById("keep-student-choice");
const useAiButton = document.getElementById("use-ai-recommendations");
const feedback = document.getElementById("classification-feedback");

// Queue and pagination state.
let currentQueue = "new";
const administratorReportsPerPage = 10;
let administratorCurrentPage = 1;
let administratorTotalPages = 1;

// Ignore outdated responses.
let duplicateLookupVersion = 0;
let analyticsLookupVersion = 0;

// Create pagination controls below the report table.
const administratorPagination = document.createElement("div");
administratorPagination.id = "administrator-pagination";
administratorPagination.hidden = true;
administratorPagination.setAttribute("role", "group");
administratorPagination.setAttribute("aria-label", "Report pages");

const administratorPrevious = document.createElement("button");
administratorPrevious.type = "button";
administratorPrevious.textContent = "Previous";

const administratorPageNumber = document.createElement("span");
administratorPageNumber.setAttribute("role", "status");

const administratorNext = document.createElement("button");
administratorNext.type = "button";
administratorNext.textContent = "Next";

administratorPagination.append(
    administratorPrevious,
    administratorPageNumber,
    administratorNext
);

issuesList.closest(".administrator-table-wrap")
    .after(administratorPagination);

// Check whether a value exists in a dropdown.
function hasOption(select, value) {
    return Boolean(value) &&
        Array.from(select.options).some(function (option) {
            return option.value === value;
        });
}

const administratorSearch = document.getElementById("administrator-search");

administratorSearch.addEventListener("input", () => {
    administratorCurrentPage = 1;
    displayAdministratorIssues();
});

// Display one page from the selected report queue.
function displayAdministratorIssues() {
    displayAnalytics();
    issuesList.replaceChildren();
    reviewSection.hidden = true;

    duplicateLookupVersion++;

    const unassignedReports = requests.filter(function (request) {
        return request.primaryReportId == null &&
            request.assignedStaffId == null &&
            (
                request.status === "Submitted" ||
                request.status === "Pending"
            );
    });

    const resolvedReports = requests.filter(function (request) {
        return request.primaryReportId == null &&
            request.status === "Resolved";
    });

    newQueueCount.textContent = unassignedReports.length;
    resolvedQueueCount.textContent = resolvedReports.length;

    const showingNew = currentQueue === "new";
    const selectedQueue = showingNew
        ? unassignedReports
        : resolvedReports;
    const search = administratorSearch.value.trim().toLowerCase();
    const queueReports = selectedQueue.filter(request =>
        [`LF-${request.id}`, request.description, request.building, request.specific_location]
            .some(value => String(value ?? "").toLowerCase().includes(search)));
    document.getElementById("administrator-search-count").textContent =
        `${queueReports.length} of ${selectedQueue.length} reports`;

    queueHeading.textContent = showingNew
        ? "New & unassigned"
        : "Ready to close";

    newQueueButton.setAttribute("aria-pressed", String(showingNew));
    resolvedQueueButton.setAttribute("aria-pressed", String(!showingNew));

    queueReports.sort(function (a, b) {
        return new Date(b.createdTime) - new Date(a.createdTime) ||
            Number(b.id) - Number(a.id);
    });

    const hasReports = queueReports.length > 0;

    queueEmpty.textContent = search ? "No reports match this search." : "No reports in this queue.";
    queueEmpty.hidden = hasReports;
    issuesList.closest("table").hidden = !hasReports;

    administratorTotalPages = Math.max(
        1,
        Math.ceil(queueReports.length / administratorReportsPerPage)
    );

    administratorCurrentPage = Math.max(
        1,
        Math.min(administratorCurrentPage, administratorTotalPages)
    );

    const startIndex =
        (administratorCurrentPage - 1) * administratorReportsPerPage;

    const pageReports = queueReports.slice(
        startIndex,
        startIndex + administratorReportsPerPage
    );

    pageReports.forEach(function (request) {
        const row = issuesList.insertRow();

        const reportNumber = document.createElement("th");
        reportNumber.scope = "row";
        reportNumber.textContent = `LF-${request.id}`;
        row.appendChild(reportNumber);

        row.insertCell().textContent = request.description;
        const priority = document.createElement("span");
        priority.className = "priority-badge";
        priority.dataset.priority = request.priority || "";
        priority.textContent = request.priority || "Not set";
        row.insertCell().append(priority);
        const status = document.createElement("span");
        status.className = "issue-status";
        status.dataset.status = request.status;
        status.textContent = request.status;
        row.insertCell().append(status);

        const reviewButton = document.createElement("button");
        reviewButton.type = "button";
        reviewButton.textContent = "Review";
        reviewButton.dataset.requestId = request.id;

        row.insertCell().appendChild(reviewButton);
    });

    administratorPagination.hidden =
        !hasReports || administratorTotalPages <= 1;

    administratorPageNumber.textContent =
        `Page ${administratorCurrentPage} of ${administratorTotalPages}`;

    administratorPrevious.disabled = administratorCurrentPage === 1;
    administratorNext.disabled =
        administratorCurrentPage === administratorTotalPages;
}

// Switch queues and return to the first page.
newQueueButton.addEventListener("click", function () {
    currentQueue = "new";
    administratorCurrentPage = 1;
    displayAdministratorIssues();
});

resolvedQueueButton.addEventListener("click", function () {
    currentQueue = "resolved";
    administratorCurrentPage = 1;
    displayAdministratorIssues();
});

// Move between report pages.
administratorPrevious.addEventListener("click", function () {
    if (administratorCurrentPage > 1) {
        administratorCurrentPage--;
        displayAdministratorIssues();
    }
});

administratorNext.addEventListener("click", function () {
    if (administratorCurrentPage < administratorTotalPages) {
        administratorCurrentPage++;
        displayAdministratorIssues();
    }
});

// Open the report selected with a Review button.
issuesList.addEventListener("click", function (event) {
    const button = event.target.closest("button[data-request-id]");

    if (!button) {
        return;
    }

    const selectedRequest = requests.find(function (request) {
        return String(request.id) === button.dataset.requestId;
    });

    if (selectedRequest) {
        openReportReview(selectedRequest);
    }
});

// Fill and display the selected report's review card.
function openReportReview(selectedRequest) {
    document.getElementById("review-id").textContent = selectedRequest.id;
    document.getElementById("review-title").textContent =
        selectedRequest.description;

    const statusBadge = document.getElementById("review-status");
    statusBadge.textContent = selectedRequest.status;
    statusBadge.dataset.status = selectedRequest.status;

    document.getElementById("review-location").textContent = [
        selectedRequest.campus,
        selectedRequest.building,
        selectedRequest.specific_location
    ].filter(Boolean).join(" · ");

    document.getElementById("review-category").textContent =
        selectedRequest.studentCategory || "Not recorded";

    document.getElementById("review-comments").textContent =
        selectedRequest.additionalComments?.trim() ||
        "No additional comments provided.";

    const attachment = document.getElementById("review-attachment");
    const image = document.getElementById("review-attachment-image");

    attachment.hidden = !selectedRequest.attachmentUrl;

    if (selectedRequest.attachmentUrl) {
        image.src = selectedRequest.attachmentUrl;
    } else {
        image.removeAttribute("src");
    }

    categorySelect.value = selectedRequest.category || "";
    prioritySelect.value = selectedRequest.priority || "";
    feedback.textContent = "";

    classificationForm.hidden = selectedRequest.status === "Resolved";

    const departmentSelect = document.getElementById("review-department");
    const staffSelect = document.getElementById("review-staff");
    const assignButton = document.getElementById("assign-staff-button");
    const pendingButton = document.getElementById("keep-pending-button");
    const assignmentFeedback = document.getElementById("assignment-feedback");

    let savingAssignment = false;

    let classificationSource = "Manual";

    // Editing classification makes the final choice manual.
    function markClassificationManual() {
        classificationSource = "Manual";
    }

    categorySelect.onchange = markClassificationManual;
    prioritySelect.onchange = markClassificationManual;

    // Display available staff in the selected department.
    function displayDepartmentStaff() {
        staffSelect.replaceChildren();
        assignButton.disabled = true;

        const availableStaff = staffMembers.filter(function (staff) {
            return staff.department === departmentSelect.value &&
                staff.available &&
                staff.active;
        });

        if (!departmentSelect.value) {
            staffSelect.add(new Option("Select a department first", ""));
            staffSelect.disabled = true;
            assignmentFeedback.textContent = "";
            return;
        }

        if (availableStaff.length === 0) {
            staffSelect.add(new Option("No staff available", ""));
            staffSelect.disabled = true;
            assignmentFeedback.textContent =
                "No staff are available in this department. Keep the report pending.";
            return;
        }

        staffSelect.disabled = false;
        staffSelect.add(new Option("Select staff member", ""));

        availableStaff.forEach(function (staff) {
            staffSelect.add(new Option(staff.name, String(staff.id)));
        });

        assignmentFeedback.textContent = "";
    }

    departmentSelect.value = selectedRequest.department || "";
    displayDepartmentStaff();

    departmentSelect.onchange = function () {
        classificationSource = "Manual";
        displayDepartmentStaff();
    };

    staffSelect.onchange = function () {
        assignButton.disabled = savingAssignment || !staffSelect.value;
    };

    const recommendation = selectedRequest.aiRecommendation;

    // SQLite returns the flag as 0 or 1.
    const needsManualReview =
        Number(selectedRequest.classifierNeedsReview) === 1 ||
        !recommendation;

        let manualReviewNotice =
        document.getElementById("review-manual-classification");

    if (!manualReviewNotice) {
        manualReviewNotice = document.createElement("p");
        manualReviewNotice.id = "review-manual-classification";
        manualReviewNotice.setAttribute("role", "status");

        document.getElementById("review-ai-category")
            .closest(".ai-recommendations")
            .prepend(manualReviewNotice);
    }

    manualReviewNotice.textContent =
        "Needs manual review: no reliable recommendation is available. " +
        "Choose the category, priority, and department.";

    manualReviewNotice.hidden = !needsManualReview;
    const reason = document.getElementById("review-recommendation-reason");
    reason.textContent = recommendation?.explanation || "";
    reason.hidden = !reason.textContent;
    
    document.getElementById("review-ai-category").textContent =
        recommendation?.category || "No recommendation available";

    document.getElementById("review-ai-priority").textContent =
        recommendation?.priority || "No recommendation available";

    document.getElementById("review-ai-department").textContent =
        recommendation?.department || "No recommendation available";

    useAiButton.disabled = !(
        hasOption(categorySelect, recommendation?.category) &&
        hasOption(prioritySelect, recommendation?.priority)
    );

    keepStudentButton.onclick = function () {
        classificationSource = "Manual";

        categorySelect.value = selectedRequest.studentCategory || "";

        feedback.textContent = categorySelect.value
            ? "Student category selected. Review the final priority."
            : "Choose a category from the list.";
    };

    useAiButton.onclick = function () {
        if (!recommendation) {
            return;
        }

        categorySelect.value = recommendation.category;
        prioritySelect.value = recommendation.priority;

        classificationSource = "AI";

        if (hasOption(departmentSelect, recommendation.department)) {
            departmentSelect.value = recommendation.department;
            displayDepartmentStaff();
        }

        feedback.textContent =
            "AI suggestions selected. You can still change the final choices.";
    };

    loadDuplicateCandidates(selectedRequest.id);

    // Save classification and assignment choices.
    async function saveAssignment(keepPending) {
        if (savingAssignment) {
            return;
        }

        if (!keepPending) {
            const reviewFields = [
                categorySelect,
                prioritySelect,
                departmentSelect,
                staffSelect
            ];

            for (const field of reviewFields) {
                if (!field.reportValidity()) {
                    return;
                }
            }

            if (!staffSelect.value) {
                assignmentFeedback.textContent =
                    "Select an available staff member.";
                return;
            }
        }

        savingAssignment = true;
        assignButton.disabled = true;
        pendingButton.disabled = true;
        assignmentFeedback.textContent = "Saving review...";

        try {
            const response = await sendAdminRequest(
                `/api/administrator/issues/${encodeURIComponent(selectedRequest.id)}/assignment`,
                {
                    method: "PUT",
                    headers: {
                        "Content-Type": "application/json"
                    },
                    body: JSON.stringify({
                        category: categorySelect.value,
                        priority: prioritySelect.value,
                        department: departmentSelect.value,
                        staffId: keepPending
                            ? null
                            : Number(staffSelect.value),
                        keepPending,
                        source: classificationSource
                    })
                }
            );

            await readResponse(
                response,
                response.status === 409
                    ? "The report changed. Refresh before trying again."
                    : "Unable to save the review. Please try again."
            );

            reviewSection.hidden = true;
            await loadAdministratorIssues();
        } catch (error) {
            console.error(error);
            assignmentFeedback.textContent = error.message;
        } finally {
            savingAssignment = false;
            pendingButton.disabled = false;
            assignButton.disabled =
                staffSelect.disabled || !staffSelect.value;
        }
    }

    classificationForm.onsubmit = function (event) {
        event.preventDefault();
        saveAssignment(false);
    };

    pendingButton.onclick = function () {
        saveAssignment(true);
    };

    configureResolutionReview(selectedRequest);
    reviewSection.hidden = false;
}

// Configure administrator review of a staff resolution.
function configureResolutionReview(selectedRequest) {
    const resolutionReview =
        document.getElementById("administrator-resolution-review");
    const resolutionForm =
        document.getElementById("administrator-resolution-form");
    const resolutionDecision =
        document.getElementById("review-resolution-decision");
    const resolutionComment =
        document.getElementById("review-resolution-comment");
    const resolutionFeedback =
        document.getElementById("resolution-review-feedback");

    resolutionReview.hidden = selectedRequest.status !== "Resolved";

    document.getElementById("review-resolution-note").textContent =
        selectedRequest.resolutionNote || "No resolution note provided.";

    resolutionForm.reset();
    resolutionComment.required = false;
    resolutionComment.setCustomValidity("");
    resolutionFeedback.textContent = "";

    resolutionDecision.onchange = function () {
        resolutionComment.required =
            resolutionDecision.value === "In Progress";
        resolutionComment.setCustomValidity("");
    };

    resolutionComment.oninput = function () {
        resolutionComment.setCustomValidity("");
    };

    resolutionForm.onsubmit = async function (event) {
        event.preventDefault();

        const submitButton = resolutionForm.querySelector(
            'button[type="submit"]'
        );

        if (submitButton.disabled || selectedRequest.status !== "Resolved") {
            return;
        }

        const decision = resolutionDecision.value;
        const note = resolutionComment.value.trim();

        resolutionComment.setCustomValidity("");

        if (decision === "In Progress" && !note) {
            resolutionComment.setCustomValidity(
                "Explain what still needs to be fixed."
            );
        } else if (note.length > 2000) {
            resolutionComment.setCustomValidity(
                "Keep the review note to 2000 characters or fewer."
            );
        }

        if (!resolutionForm.reportValidity()) {
            return;
        }

        submitButton.disabled = true;
        submitButton.textContent = "Saving...";
        resolutionFeedback.textContent = "";

        try {
            const response = await sendAdminRequest(
                `/api/administrator/issues/${encodeURIComponent(selectedRequest.id)}/resolution`,
                {
                    method: "PATCH",
                    headers: {
                        "Content-Type": "application/json"
                    },
                    body: JSON.stringify({
                        status: decision,
                        note
                    })
                }
            );

            await readResponse(
                response,
                response.status === 409
                    ? "The report changed. Refresh before trying again."
                    : "Unable to save the decision. Please try again."
            );

            await loadAdministratorIssues();
        } catch (error) {
            console.error(error);
            resolutionFeedback.textContent = error.message;
        } finally {
            submitButton.disabled = false;
            submitButton.textContent = "Save decision";
        }
    };
}

// Load saved duplicate candidates and their similarity scores.
async function loadDuplicateCandidates(requestId) {
    const version = ++duplicateLookupVersion;
    const section = document.getElementById("review-duplicate");

    section.replaceChildren();
    section.hidden = false;

    const heading = document.createElement("h3");
    heading.id = "duplicate-heading";
    heading.textContent = "Possible duplicates";

    const duplicateFeedback = document.createElement("p");
    duplicateFeedback.setAttribute("role", "status");
    duplicateFeedback.textContent = "Loading possible duplicates...";

    section.append(heading, duplicateFeedback);

    try {
        const response = await sendAdminRequest(
            `/api/administrator/issues/${encodeURIComponent(requestId)}/duplicates`,
            { method: "POST" }
        );

        const candidates = await readResponse(
            response,
            "Unable to load possible duplicates."
        );

        if (version !== duplicateLookupVersion) {
            return;
        }

        if (candidates.length === 0) {
            section.hidden = true;
            return;
        }

        duplicateFeedback.textContent =
            "Compare the reports before confirming a link.";

        candidates.forEach(function (candidate) {
            const card = document.createElement("article");
            card.className = "duplicate-candidate";

            const title = document.createElement("h4");
            title.textContent =
                `LF-${candidate.requestId} · ${candidate.description}`;

            const similarity = document.createElement("p");
            const score = candidate.similarity == null
                ? NaN
                : Number(candidate.similarity);

            similarity.textContent =
                Number.isFinite(score) && score >= 0 && score <= 1
                    ? `Description similarity: ${(score * 100).toFixed(1)}%`
                    : "Similarity unavailable for this saved candidate.";

            const location = document.createElement("p");
            location.textContent = [
                candidate.campus,
                candidate.building,
                candidate.specific_location
            ].filter(Boolean).join(" · ");

            const details = document.createElement("details");

            const summary = document.createElement("summary");
            summary.textContent = "Compare report details";

            const classification = document.createElement("p");
            classification.textContent =
                `Category: ${candidate.category} · Status: ${candidate.status}`;

            const comments = document.createElement("p");
            comments.textContent =
                candidate.additionalComments?.trim() ||
                "No additional comments provided.";

            details.append(summary, classification, comments);

            const actions = document.createElement("div");

            const confirmButton = document.createElement("button");
            confirmButton.type = "button";
            confirmButton.textContent = "Confirm and link";

            const dismissButton = document.createElement("button");
            dismissButton.type = "button";
            dismissButton.textContent = "Not a duplicate";

            const result = document.createElement("p");
            result.setAttribute("role", "status");

            actions.append(confirmButton, " ", dismissButton);

            card.append(
                title,
                similarity,
                location,
                details,
                actions,
                result
            );

            section.appendChild(card);

            let saving = false;

            function displayDecision() {
                const decided = candidate.decision !== "Pending";

                confirmButton.disabled = saving || decided;
                dismissButton.disabled = saving || decided;

                if (candidate.decision === "Confirmed") {
                    result.textContent = "Reports linked.";
                } else if (candidate.decision === "Dismissed") {
                    result.textContent = "Marked as not a duplicate.";
                } else {
                    result.textContent = "Awaiting administrator review.";
                }
            }

            async function saveDecision(decision) {
                if (saving || candidate.decision !== "Pending") {
                    return;
                }

                saving = true;
                displayDecision();
                result.textContent = "Saving decision...";

                try {
                    const response = await sendAdminRequest(
                        `/api/administrator/issues/${encodeURIComponent(requestId)}` +
                        `/duplicates/${encodeURIComponent(candidate.candidateId)}`,
                        {
                            method: "PATCH",
                            headers: {
                                "Content-Type": "application/json"
                            },
                            body: JSON.stringify({ decision })
                        }
                    );

                    const body = await readResponse(
                        response,
                        "Unable to save the duplicate decision."
                    );

                    candidate.decision = body.decision;
                    saving = false;
                    displayDecision();

                    if (body.decision === "Confirmed") {
                        const queueFeedback = document.getElementById("administrator-queue-feedback");
                        queueFeedback.textContent = body.message;
                        queueFeedback.hidden = false;
                        await loadAdministratorIssues();
                    }
                } catch (error) {
                    console.error(error);
                    saving = false;
                    displayDecision();
                    result.textContent = error.message;
                }
            }

            confirmButton.addEventListener("click", function () {
                saveDecision("Confirmed");
            });

            dismissButton.addEventListener("click", function () {
                saveDecision("Dismissed");
            });

            displayDecision();
        });
    } catch (error) {
        console.error(error);

        if (version === duplicateLookupVersion) {
            duplicateFeedback.textContent =
                "Unable to load possible duplicates. Reopen the review to try again.";
        }
    }
}

// Staff account table and forms.
const usersList = document.getElementById("administrator-users-list");
const createStaffForm = document.getElementById("create-staff-form");
const createStaffFeedback =
    document.getElementById("create-staff-feedback");
const editStaffForm = document.getElementById("edit-staff-form");
const editStaffName = document.getElementById("edit-staff-name");
const editStaffEmail = document.getElementById("edit-staff-email");
const editStaffDepartment =
    document.getElementById("edit-staff-department");
const editStaffFeedback =
    document.getElementById("edit-staff-feedback");
const cancelStaffEdit = document.getElementById("cancel-staff-edit");

let editingStaffId = null;
let savingStaffAccount = false;

const staffAccountFeedback = document.createElement("p");
staffAccountFeedback.setAttribute("role", "status");

usersList.closest(".staff-accounts-table-wrap")
    .before(staffAccountFeedback);

// Send staff account changes to the backend.
async function sendStaffChange(url, method, body) {
    const response = await sendAdminRequest(url, {
        method,
        headers: {
            "Content-Type": "application/json"
        },
        body: JSON.stringify(body)
    });

    return readResponse(
        response,
        response.status === 400
            ? "Check the account details and initial password."
            : "Unable to save the staff account. Please try again."
    );
}

// Refresh staff without closing an open report review.
async function refreshStaffAccounts() {
    const response = await fetch("/api/administrator/staff", {
        cache: "no-store"
    });

    staffMembers = await readResponse(
        response,
        "Unable to refresh staff accounts."
    );

    displayStaffAccounts();

    document.getElementById("review-department")
        .dispatchEvent(new Event("change"));
}

// Disable account actions during a save.
function setStaffSaving(saving) {
    savingStaffAccount = saving;

    createStaffForm.querySelector('button[type="submit"]').disabled =
        saving;
    editStaffForm.querySelector('button[type="submit"]').disabled =
        saving;
    cancelStaffEdit.disabled = saving;

    usersList.querySelectorAll("button").forEach(function (button) {
        button.disabled = saving;
    });
}

// Display staff accounts and their availability for new assignments.
function displayStaffAccounts() {
    usersList.replaceChildren();

    staffMembers.forEach(function (staff) {
        const row = usersList.insertRow();

        const nameCell = document.createElement("th");
        nameCell.scope = "row";
        nameCell.textContent = staff.name;
        row.appendChild(nameCell);

        row.insertCell().textContent =
            staff.department || "No department";

        const availabilityCell = row.insertCell();
        const availabilityText = document.createElement("span");

        availabilityText.textContent =
            staff.available ? "Available" : "Unavailable";

        const availabilityButton = document.createElement("button");
        availabilityButton.type = "button";
        availabilityButton.textContent = staff.available
            ? "Mark unavailable"
            : "Mark available";
        availabilityButton.disabled = savingStaffAccount;

        availabilityButton.setAttribute(
            "aria-label",
            `${availabilityButton.textContent}: ${staff.name}`
        );

        availabilityButton.addEventListener("click", async function () {
            if (savingStaffAccount) {
                return;
            }

            setStaffSaving(true);
            staffAccountFeedback.textContent = "Saving availability...";

            try {
                const result = await sendStaffChange(
                    `/api/administrator/staff/${encodeURIComponent(staff.id)}/availability`,
                    "PATCH",
                    { available: !staff.available }
                );

                await refreshStaffAccounts();

                staffAccountFeedback.textContent = `${result.message}.`;
            } catch (error) {
                console.error(error);

                staffAccountFeedback.textContent =
                    `${error.message} Refresh to check the current availability.`;
            } finally {
                setStaffSaving(false);
            }
        });

        availabilityCell.append(
            availabilityText,
            " ",
            availabilityButton
        );

        row.insertCell().textContent =
            staff.active ? "Active" : "Inactive";

        const editButton = document.createElement("button");
        editButton.type = "button";
        editButton.textContent = "Edit";
        editButton.disabled = savingStaffAccount;

        editButton.setAttribute(
            "aria-label",
            `Edit account for ${staff.name}`
        );

        editButton.addEventListener("click", function () {
            openStaffEditor(staff);
        });

        const toggleButton = document.createElement("button");
        toggleButton.type = "button";
        toggleButton.textContent =
            staff.active ? "Deactivate" : "Activate";
        toggleButton.disabled = savingStaffAccount;

        toggleButton.setAttribute(
            "aria-label",
            `${toggleButton.textContent} account for ${staff.name}`
        );

        toggleButton.addEventListener("click", async function () {
            if (savingStaffAccount) {
                return;
            }

            setStaffSaving(true);
            staffAccountFeedback.textContent = "Saving account status...";

            try {
                const result = await sendStaffChange(
                    `/api/administrator/staff/${encodeURIComponent(staff.id)}/active`,
                    "PATCH",
                    { active: !staff.active }
                );

                await refreshStaffAccounts();

                staffAccountFeedback.textContent = `${result.message}.`;
            } catch (error) {
                console.error(error);

                staffAccountFeedback.textContent =
                    `${error.message} Refresh to check the current account status.`;
            } finally {
                setStaffSaving(false);
            }
        });

        row.insertCell().append(editButton, " ", toggleButton);
    });
}

// Create a staff account with an initial password.
createStaffForm.addEventListener("submit", async function (event) {
    event.preventDefault();

    if (savingStaffAccount) {
        return;
    }

    const nameInput = document.getElementById("new-staff-name");
    const emailInput = document.getElementById("new-staff-email");
    const departmentInput =
        document.getElementById("new-staff-department");
    const passwordInput =
        document.getElementById("new-staff-password");

    const name = nameInput.value.trim();
    const email = emailInput.value.trim().toLowerCase();
    const password = passwordInput.value;

    createStaffFeedback.textContent = "";
    passwordInput.setCustomValidity("");

    if (!name) {
        createStaffFeedback.textContent = "Enter a staff member's name.";
        nameInput.focus();
        return;
    }

    if (
        !password.trim() ||
        password.length < 12 ||
        new TextEncoder().encode(password).length > 72
    ) {
        passwordInput.setCustomValidity(
            "Use at least 12 characters and no more than 72 UTF-8 bytes."
        );
    }

    if (!createStaffForm.reportValidity()) {
        return;
    }

    setStaffSaving(true);
    createStaffFeedback.textContent = "Creating staff account...";

    try {
        await sendStaffChange(
            "/api/administrator/staff",
            "POST",
            {
                name,
                email,
                department: departmentInput.value,
                password
            }
        );

        createStaffForm.reset();
        createStaffFeedback.textContent =
            `Staff account created for ${name}.`;

        await refreshStaffAccounts();
    } catch (error) {
        console.error(error);
        createStaffFeedback.textContent =
            `${error.message} Refresh the account list before retrying.`;
    } finally {
        setStaffSaving(false);
    }
});

// Clear custom password validation when the value changes.
document.getElementById("new-staff-password")
    .addEventListener("input", function (event) {
        event.target.setCustomValidity("");
    });

// Open the editor for the selected staff account.
function openStaffEditor(staff) {
    if (savingStaffAccount) {
        return;
    }

    editingStaffId = staff.id;
    editStaffName.value = staff.name;
    editStaffEmail.value = staff.email || "";
    editStaffDepartment.value = staff.department || "";
    editStaffFeedback.textContent = "";

    editStaffForm.hidden = false;
    editStaffName.focus();
}

// Close the staff editor without saving.
cancelStaffEdit.addEventListener("click", function () {
    if (savingStaffAccount) {
        return;
    }

    editingStaffId = null;
    editStaffForm.reset();
    editStaffForm.hidden = true;
});

// Save account edits without changing the existing password.
editStaffForm.addEventListener("submit", async function (event) {
    event.preventDefault();

    if (savingStaffAccount || editingStaffId == null) {
        return;
    }

    const name = editStaffName.value.trim();
    const email = editStaffEmail.value.trim().toLowerCase();

    if (!name) {
        editStaffFeedback.textContent = "Enter a staff member's name.";
        editStaffName.focus();
        return;
    }

    if (!editStaffForm.reportValidity()) {
        return;
    }

    setStaffSaving(true);
    editStaffFeedback.textContent = "Saving changes...";

    try {
        await sendStaffChange(
            `/api/administrator/staff/${encodeURIComponent(editingStaffId)}`,
            "PUT",
            {
                name,
                email,
                department: editStaffDepartment.value
            }
        );

        editStaffFeedback.textContent = `Changes saved for ${name}.`;
        await refreshStaffAccounts();
    } catch (error) {
        console.error(error);
        editStaffFeedback.textContent =
            `${error.message} Refresh to check the saved account details.`;
    } finally {
        setStaffSaving(false);
    }
});

// Display the original overview counts from all loaded reports.
function displayAnalytics() {
    const unassigned = requests.filter(function (request) {
        return request.primaryReportId == null &&
            request.assignedStaffId == null &&
            (
                request.status === "Submitted" ||
                request.status === "Pending"
            );
    }).length;

    const resolved = requests.filter(function (request) {
        return request.primaryReportId == null &&
            request.status === "Resolved";
    }).length;

    const closed = requests.filter(function (request) {
        return request.status === "Closed";
    }).length;

    document.getElementById("analytics-total").textContent =
        requests.length;
    document.getElementById("analytics-unassigned").textContent =
        unassigned;
    document.getElementById("analytics-resolved").textContent =
        resolved;
    document.getElementById("analytics-closed").textContent =
        closed;
}

// Load response-time analytics from the backend.
function displayRateChart(id, value) {
    const chart = document.getElementById(id);
    chart.hidden = !Number.isFinite(value) || value < 0 || value > 100;
    if (!chart.hidden) {
        chart.value = value;
    }
}

async function loadAnalytics() {
    const version = ++analyticsLookupVersion;
    const analyticsFeedback =
        document.getElementById("analytics-feedback");

    if (!analyticsFeedback) {
        return;
    }

    const metricIds = [
        "analytics-month",
        "analytics-resolution-rate",
        "analytics-average-response"
    ];

    analyticsFeedback.textContent = "Loading analytics...";
    displayRateChart("resolution-rate-chart", null);
    displayRateChart("sla-compliance-chart", null);

    metricIds.forEach(function (id) {
        const element = document.getElementById(id);

        if (element) {
            element.textContent = "—";
        }
    });

    try {
        const response = await fetch("/api/administrator/analytics", {
            cache: "no-store"
        });

        const analytics = await readResponse(
            response,
            "Unable to load analytics."
        );

        if (version !== analyticsLookupVersion) {
            return;
        }

        document.getElementById("analytics-month").textContent =
            analytics.reportsThisMonth;

        document.getElementById("analytics-resolution-rate").textContent =
            analytics.resolutionRate == null
                ? "Not available"
                : `${Number(analytics.resolutionRate).toFixed(1)}%`;

        const average =
            document.getElementById("analytics-average-response");

        if (analytics.averageResponseHours == null) {
            average.textContent = "Not available";
        } else {
            const hours = Number(analytics.averageResponseHours);

            average.textContent = hours < 1
                ? `${(hours * 60).toFixed(1)} minutes`
                : `${hours.toFixed(1)} hours`;
        }

        document.getElementById("analytics-sla").textContent =
            analytics.slaCompliance == null
                ? "Not enough data"
                : `${Number(analytics.slaCompliance).toFixed(1)}%`;
        displayRateChart("resolution-rate-chart", analytics.resolutionRate);
        displayRateChart("sla-compliance-chart", analytics.slaCompliance);

        document.getElementById("analytics-sla-details").textContent =
            `${analytics.slaMet} met · ${analytics.slaMissed} missed · ` +
            `${analytics.slaOverdue} currently overdue. ` +
            `${analytics.slaAwaitingResponse} still within deadline. ` +
            `${analytics.slaUnavailableHistory} excluded for missing history.`;

        const count = Number(analytics.responseSampleSize);

        analyticsFeedback.textContent = count === 0
            ? "No reports have a recorded staff start time yet."
            : `Average response time is based on ${count} ` +
                `${count === 1 ? "report" : "reports"} with recorded staff start times.`;
    } catch (error) {
        document.getElementById("analytics-sla").textContent = "—";
        document.getElementById("analytics-sla-details").textContent = "";
        
        console.error(error);

        if (version !== analyticsLookupVersion) {
            return;
        }

        metricIds.forEach(function (id) {
            const element = document.getElementById(id);

            if (element) {
                element.textContent = "—";
            }
        });

        analyticsFeedback.textContent =
            "Unable to load analytics. Please try refreshing.";
    }
}

// Load reports and staff before displaying the dashboard.
async function loadAdministratorIssues() {
    // Analytics failure does not prevent report queues from loading.
    loadAnalytics();

    administratorPagination.hidden = true;
    administratorSearch.disabled = true;
    queueEmpty.textContent = "Loading reports...";
    queueEmpty.hidden = false;
    issuesList.closest("table").hidden = true;
    reviewSection.hidden = true;
    duplicateLookupVersion++;

    try {
        const [reportsResponse, staffResponse] = await Promise.all([
            fetch("/api/administrator/issues", {
                cache: "no-store"
            }),
            fetch("/api/administrator/staff", {
                cache: "no-store"
            })
        ]);

        const [reports, staff] = await Promise.all([
            readResponse(reportsResponse, "Could not load reports."),
            readResponse(staffResponse, "Could not load staff accounts.")
        ]);

        requests = reports;
        staffMembers = staff;
        administratorSearch.disabled = false;

        displayStaffAccounts();

        queueEmpty.textContent = "No reports in this queue.";
        displayAdministratorIssues();
    } catch (error) {
        console.error(error);

        queueEmpty.textContent =
            "Unable to load reports. Please try refreshing.";
        queueEmpty.hidden = false;

        newQueueCount.textContent = "—";
        resolvedQueueCount.textContent = "—";

        [
            "analytics-total",
            "analytics-unassigned",
            "analytics-resolved",
            "analytics-closed"
        ].forEach(function (id) {
            document.getElementById(id).textContent = "—";
        });
    }
}

// Load the administrator dashboard when the page opens.
loadAdministratorIssues();
