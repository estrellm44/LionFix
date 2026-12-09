// Load and manage student accounts through the administrator API.
const studentsList =
    document.getElementById("administrator-students-list");
const studentAccountsFeedback =
    document.getElementById("student-accounts-feedback");
const createStudentForm =
    document.getElementById("create-student-form");
const createStudentFeedback =
    document.getElementById("create-student-feedback");

const editStudentForm = document.getElementById("edit-student-form");
const editStudentName = document.getElementById("edit-student-name");
const editStudentEmail = document.getElementById("edit-student-email");
const editStudentFeedback =
    document.getElementById("edit-student-feedback");
const cancelStudentEdit =
    document.getElementById("cancel-student-edit");

let studentAccounts = [];
let editingStudentId = null;
let savingStudentAccount = false;

// Disable account actions while saving.
function setStudentSaving(saving) {
    savingStudentAccount = saving;

    createStudentForm.querySelector('button[type="submit"]').disabled =
        saving;

    editStudentForm.querySelector('button[type="submit"]').disabled =
        saving;

    cancelStudentEdit.disabled = saving;

    studentsList.querySelectorAll("button").forEach(function (button) {
        button.disabled = saving;
    });
}

// Send an account change to the backend.
async function sendStudentChange(url, method, body) {
    const response = await fetch(url, {
        method,
        headers: {
            "Content-Type": "application/json"
        },
        body: JSON.stringify(body)
    });

    const result = await response.json().catch(function () {
        return null;
    });

    if (!response.ok) {
        throw new Error(
            result?.detail ||
            result?.message ||
            (response.status === 400
                ? "Enter a name of up to 100 characters and a valid email."
                : "Unable to save the student account.")
        );
    }

    return result;
}

// Reload the table using the database values.
async function loadStudentAccounts() {
    const response = await fetch("/api/administrator/students", {
        cache: "no-store"
    });

    if (!response.ok) {
        throw new Error("Unable to load student accounts.");
    }

    studentAccounts = await response.json();
    displayStudentAccounts();
}

// Build the student account rows.
function displayStudentAccounts() {
    studentsList.replaceChildren();

    if (studentAccounts.length === 0) {
        const cell = studentsList.insertRow().insertCell();
        cell.colSpan = 4;
        cell.textContent = "No student accounts found.";
        return;
    }

    studentAccounts.forEach(function (student) {
        const row = studentsList.insertRow();

        const name = document.createElement("th");
        name.scope = "row";
        name.textContent = student.name;
        row.appendChild(name);

        row.insertCell().textContent = student.email;
        row.insertCell().textContent =
            student.active ? "Active" : "Inactive";

        const editButton = document.createElement("button");
        editButton.type = "button";
        editButton.textContent = "Edit";
        editButton.disabled = savingStudentAccount;
        editButton.setAttribute(
            "aria-label",
            `Edit account for ${student.name}`
        );

        editButton.addEventListener("click", function () {
            editingStudentId = student.id;
            editStudentName.value = student.name;
            editStudentEmail.value = student.email;
            editStudentFeedback.textContent = "";
            editStudentForm.hidden = false;
            editStudentName.focus();
        });

        const toggleButton = document.createElement("button");
        toggleButton.type = "button";
        toggleButton.textContent =
            student.active ? "Deactivate" : "Activate";
        toggleButton.disabled = savingStudentAccount;
        toggleButton.setAttribute(
            "aria-label",
            `${toggleButton.textContent} account for ${student.name}`
        );

        toggleButton.addEventListener("click", async function () {
            if (savingStudentAccount) {
                return;
            }

            setStudentSaving(true);
            studentAccountsFeedback.textContent =
                "Saving account status...";

            try {
                const result = await sendStudentChange(
                    `/api/administrator/students/${encodeURIComponent(student.id)}/active`,
                    "PATCH",
                    { active: !student.active }
                );

                // Update the displayed status after the backend confirms it.
                student.active = !student.active;
                displayStudentAccounts();

                studentAccountsFeedback.textContent =
                    `${result.message}.`;
            } catch (error) {
                console.error(error);
                studentAccountsFeedback.textContent =
                    `${error.message} Refresh to check the current status.`;
            } finally {
                setStudentSaving(false);
            }
        });

        row.insertCell().append(editButton, " ", toggleButton);
    });
}

// Close the editor without saving.
cancelStudentEdit.addEventListener("click", function () {
    editingStudentId = null;
    editStudentForm.reset();
    editStudentForm.hidden = true;
    editStudentFeedback.textContent = "";
});

// Save changes to the selected student's account.
editStudentForm.addEventListener("submit", async function (event) {
    event.preventDefault();

    if (savingStudentAccount || editingStudentId == null) {
        return;
    }

    const name = editStudentName.value.trim();
    const email = editStudentEmail.value.trim().toLowerCase();

    if (!name) {
        editStudentFeedback.textContent = "Enter a student's name.";
        editStudentName.focus();
        return;
    }

    if (!editStudentForm.reportValidity()) {
        return;
    }

    setStudentSaving(true);
    editStudentFeedback.textContent = "Saving changes...";

    try {
        await sendStudentChange(
            `/api/administrator/students/${encodeURIComponent(editingStudentId)}`,
            "PUT",
            { name, email }
        );

        // Keep the table consistent with the successfully saved values.
        const student = studentAccounts.find(function (account) {
            return account.id === editingStudentId;
        });

        if (student) {
            student.name = name;
            student.email = email;
        }

        displayStudentAccounts();
        editStudentFeedback.textContent = `Changes saved for ${name}.`;
    } catch (error) {
        console.error(error);
        editStudentFeedback.textContent =
            `${error.message} Refresh to check the saved details.`;
    } finally {
        setStudentSaving(false);
    }
});

// Load accounts when the administrator page opens.
loadStudentAccounts()
    .then(function () {
        studentAccountsFeedback.textContent = "";
    })
    .catch(function (error) {
        console.error(error);
        studentAccountsFeedback.textContent =
            "Unable to load student accounts. Please try refreshing.";
    });

// Create the student account in SQLite.
createStudentForm.addEventListener("submit", async function (event) {
    event.preventDefault();

    if (savingStudentAccount) {
        return;
    }

    const nameInput = document.getElementById("new-student-name");
    const emailInput = document.getElementById("new-student-email");

    const name = nameInput.value.trim();
    const email = emailInput.value.trim().toLowerCase();

    if (!name) {
        createStudentFeedback.textContent = "Enter a student's name.";
        nameInput.focus();
        return;
    }

    if (!createStudentForm.reportValidity()) {
        return;
    }

    setStudentSaving(true);
    createStudentFeedback.textContent = "Creating student account...";

    try {
        const result = await sendStudentChange(
            "/api/administrator/students",
            "POST",
            { name, email }
        );

        // Show the account after the backend confirms it was saved.
        studentAccounts.push({
            id: result.id,
            name,
            email,
            active: true
        });

        studentAccounts.sort(function (a, b) {
            return a.name.localeCompare(b.name);
        });

        displayStudentAccounts();
        createStudentForm.reset();

        createStudentFeedback.textContent =
            `Student account created for ${name}.`;
    } catch (error) {
        console.error(error);

        createStudentFeedback.textContent =
            `${error.message} Refresh the account list before retrying.`;
    } finally {
        setStudentSaving(false);
    }
});