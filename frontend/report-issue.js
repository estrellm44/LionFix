// Validate the form and submit a new report to the backend.
const form = document.querySelector(".submission-form");
const cancelButton = form.querySelector(
    '.form-action button[type="button"]'
);
const submitButton = form.querySelector('button[type="submit"]');

const feedback = document.createElement("p");
feedback.setAttribute("role", "status");
form.appendChild(feedback);

// Convert form values to the category names stored in the database.
const categoryNames = {
    maintenance: "Maintenance",
    technology: "Technology",
    safety: "Safety",
    other: "Other"
};

const timeInput = document.getElementById("time-observed");

// Set the latest selectable time using the student's local time.
function updateMaximumTime() {
    const now = new Date();
    now.setMinutes(now.getMinutes() - now.getTimezoneOffset());
    timeInput.max = now.toISOString().slice(0, 16);
}

updateMaximumTime();
timeInput.addEventListener("focus", updateMaximumTime);

form.addEventListener("submit", async function (event) {
    event.preventDefault();

    if (submitButton.disabled) {
        return;
    }

    feedback.textContent = "";

    const data = new FormData(form);

    const description = String(data.get("description") || "").trim();
    const building = String(data.get("building") || "").trim();
    const location = String(data.get("location") || "").trim();
    const comments = String(data.get("additional-comments") || "").trim();
    const category = categoryNames[data.get("category")];
    const campus = data.get("campus") === "main-campus"
        ? "Main Campus"
        : "";

    const observed = new Date(
        String(data.get("time-observed") || "")
    );

    const photo = document.getElementById("photo").files[0];

    if (!description || !building || !location || !category || !campus) {
        feedback.textContent = "Please fill in every required field.";
        return;
    }

    if (Number.isNaN(observed.getTime())) {
        feedback.textContent = "Enter a valid time observed.";
        return;
    }

    if (observed > new Date()) {
        feedback.textContent = "The time observed can't be in the future.";
        return;
    }

    if (photo) {
        if (!["image/jpeg", "image/png"].includes(photo.type)) {
            feedback.textContent = "Please choose a JPG or PNG photo.";
            return;
        }

        if (photo.size === 0 || photo.size > 10 * 1024 * 1024) {
            feedback.textContent =
                "Please choose a photo larger than 0 bytes and no larger than 10 MB.";
            return;
        }
    }

    // Match the field names expected by SubmitReportController.
    const submission = new FormData();
    submission.append("description", description);
    submission.append("category", category);
    submission.append("campus", campus);
    submission.append("building", building);
    submission.append("specificLocation", location);
    submission.append("timeObserved", observed.toISOString());
    submission.append("comments", comments);

    if (photo) {
        submission.append("photo", photo);
    }

    submitButton.disabled = true;
    submitButton.textContent = "Submitting...";

    try {
         // Get a security token for the signed-in student's session.
        const tokenResponse = await fetch("/api/auth/csrf", {
            cache: "no-store"
        });

        if (!tokenResponse.ok) {
            throw new Error(
                "Unable to prepare your submission. Please try again."
            );
        }

        const csrf = await tokenResponse.json();

        // Let the browser set the multipart Content-Type for the photo.
        const response = await fetch("/api/student/issues", {
            method: "POST",
            headers: {
                [csrf.headerName]: csrf.token
            },
            body: submission
        });

        const result = await response.json().catch(function () {
            return null;
        });

        if (!response.ok) {
            const errors = result?.errors
                ? Object.values(result.errors).join(" ")
                : "";

            throw new Error(
                errors ||
                (response.status === 413
                    ? "The upload is too large. Choose a photo no larger than 10 MB."
                    : "Your report couldn't be saved. Please try again.")
            );
        }

        window.location.href = "index.html";
    } catch (error) {
        console.error(error);
        feedback.textContent =
            error.message || "Your report couldn't be saved. Please try again.";

        submitButton.disabled = false;
        submitButton.textContent = "Submit";
    }
});

// Leave the form without saving.
cancelButton.addEventListener("click", function () {
    window.location.href = "index.html";
});