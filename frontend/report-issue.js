// Validate the form and submit a new report to the backend.
const form = document.querySelector(".submission-form");
const cancelButton = form.querySelector(
    '.form-action button[type="button"]'
);
const submitButton = form.querySelector('button[type="submit"]');
const originalSubmitText = submitButton.textContent;

// Use our field messages instead of browser validation popups.
form.noValidate = true;

const feedback = document.createElement("p");
feedback.setAttribute("role", "status");
feedback.className = "submission-feedback";
form.querySelector(".form-action").before(feedback);

// Match backend field names to the existing HTML inputs.
const fields = {
    description: document.getElementById("description"),
    category: document.getElementById("category"),
    campus: document.getElementById("campus"),
    building: document.getElementById("building"),
    specificLocation: document.getElementById("location"),
    timeObserved: document.getElementById("time-observed"),
    comments: document.getElementById("additional-comments"),
    photo: document.getElementById("photo")
};

const fieldErrors = {};

// Create an accessible error message beneath each input.
Object.entries(fields).forEach(function ([name, input]) {
    const error = document.createElement("p");

    error.id = `${input.id}-error`;
    error.className = "field-error";
    error.hidden = true;

    input.insertAdjacentElement("afterend", error);
    fieldErrors[name] = error;

    // Preserve existing help-text associations.
    const descriptions = new Set(
        (input.getAttribute("aria-describedby") || "")
            .split(/\s+/)
            .filter(Boolean)
    );

    descriptions.add(error.id);
    input.setAttribute(
        "aria-describedby",
        Array.from(descriptions).join(" ")
    );

    function clearEditedField() {
        clearFieldError(name);
        feedback.textContent = "";
    }

    input.addEventListener("input", clearEditedField);
    input.addEventListener("change", clearEditedField);
});

// Convert form values to database category names.
const categoryNames = {
    maintenance: "Maintenance",
    technology: "Technology",
    safety: "Safety",
    other: "Other"
};

// Show a message beside its field.
function showFieldError(name, message) {
    const input = fields[name];
    const error = fieldErrors[name];

    if (!input || !error) {
        return false;
    }

    error.textContent = message;
    error.hidden = false;
    input.setAttribute("aria-invalid", "true");

    return true;
}

// Clear one error without changing the entered value.
function clearFieldError(name) {
    fieldErrors[name].textContent = "";
    fieldErrors[name].hidden = true;
    fields[name].removeAttribute("aria-invalid");
}

// Clear previous messages before another submission attempt.
function clearErrors() {
    Object.keys(fields).forEach(clearFieldError);
    feedback.textContent = "";
}

// Move focus to the first field needing correction.
function focusFirstError() {
    const firstInvalid = Object.values(fields).find(function (input) {
        return input.getAttribute("aria-invalid") === "true";
    });

    if (firstInvalid) {
        firstInvalid.focus();
    }
}

// Set the latest selectable time using the student's local time.
function updateMaximumTime() {
    const now = new Date();

    now.setMinutes(now.getMinutes() - now.getTimezoneOffset());
    fields.timeObserved.max = now.toISOString().slice(0, 16);
}

updateMaximumTime();
fields.timeObserved.addEventListener("focus", updateMaximumTime);

// Normalize backend error messages.
function errorText(value) {
    if (Array.isArray(value)) {
        return value.map(errorText).filter(Boolean).join(" ");
    }

    if (typeof value === "string") {
        return value;
    }

    if (value && typeof value.message === "string") {
        return value.message;
    }

    return "Check this field.";
}

// Display backend validation errors beside their matching inputs.
function displayServerErrors(errors) {
    let displayed = false;
    const unmatched = [];

    Object.entries(errors).forEach(function ([name, value]) {
        const message = errorText(value);

        if (showFieldError(name, message)) {
            displayed = true;
        } else {
            unmatched.push(message);
        }
    });

    feedback.textContent = unmatched.length > 0
        ? unmatched.join(" ")
        : "Please check the highlighted fields.";

    if (displayed) {
        focusFirstError();
    }
}

const preview = document.getElementById("photo-preview");
const previewImage = document.getElementById("photo-preview-image");
const previewStatus = document.getElementById("photo-preview-status");
let previewUrl;

function refreshPhotoPreview() {
    if (previewUrl) {
        URL.revokeObjectURL(previewUrl);
        previewUrl = undefined;
    }
    previewImage.removeAttribute("src");
    preview.hidden = true;
    previewStatus.textContent = "";
    const photo = fields.photo.files[0];
    if (!photo) {
        return;
    }
    if (!["image/jpeg", "image/png"].includes(photo.type) ||
        !/\.(jpe?g|png)$/i.test(photo.name) ||
        photo.size === 0 || photo.size > 10 * 1024 * 1024) {
        previewStatus.textContent = "Preview unavailable. Choose a JPG or PNG up to 10 MB.";
        return;
    }
    previewUrl = URL.createObjectURL(photo);
    document.getElementById("photo-preview-name").textContent = photo.name;
    preview.hidden = false;
    previewImage.src = previewUrl;
}

fields.photo.addEventListener("change", refreshPhotoPreview);
previewImage.addEventListener("error", () => {
    previewStatus.textContent = "This photo could not be previewed. Check the file or choose another.";
});
document.getElementById("remove-photo").addEventListener("click", () => {
    fields.photo.value = "";
    refreshPhotoPreview();
    fields.photo.focus();
});

form.addEventListener("submit", async function (event) {
    event.preventDefault();

    if (submitButton.disabled) {
        return;
    }

    clearErrors();
    updateMaximumTime();

    const description = fields.description.value.trim();
    const building = fields.building.value.trim();
    const location = fields.specificLocation.value.trim();
    const comments = fields.comments.value.trim();

    const category = Object.prototype.hasOwnProperty.call(
        categoryNames,
        fields.category.value
    )
        ? categoryNames[fields.category.value]
        : "";

    const campus = fields.campus.value === "main-campus"
        ? "Main Campus"
        : "";

    const observed = new Date(fields.timeObserved.value);
    const photo = fields.photo.files[0];

    let valid = true;

    function reject(name, message) {
        showFieldError(name, message);
        valid = false;
    }

    if (!description) {
        reject("description", "Enter a description.");
    } else if (description.length > 200) {
        reject(
            "description",
            "Keep the description to 200 characters or fewer."
        );
    }

    if (!category) {
        reject("category", "Choose a category.");
    }

    if (!campus) {
        reject("campus", "Choose a campus.");
    }

    if (!building) {
        reject("building", "Enter a building.");
    } else if (building.length > 100) {
        reject(
            "building",
            "Keep the building name to 100 characters or fewer."
        );
    }

    if (!location) {
        reject("specificLocation", "Enter a specific location.");
    } else if (location.length > 200) {
        reject(
            "specificLocation",
            "Keep the location to 200 characters or fewer."
        );
    }

    if (
        fields.timeObserved.validity.badInput ||
        Number.isNaN(observed.getTime())
    ) {
        reject("timeObserved", "Enter a valid time observed.");
    } else if (observed > new Date()) {
        reject(
            "timeObserved",
            "The time observed cannot be in the future."
        );
    }

    if (comments.length > 2000) {
        reject(
            "comments",
            "Keep additional comments to 2000 characters or fewer."
        );
    }

    if (photo) {
        const allowedType = ["image/jpeg", "image/png"]
            .includes(photo.type);

        const allowedExtension = /\.(jpe?g|png)$/i.test(photo.name);

        if (!allowedType || !allowedExtension) {
            reject("photo", "Choose a JPG or PNG photo.");
        } else if (photo.size === 0) {
            reject("photo", "Choose a photo that is not empty.");
        } else if (photo.size > 10 * 1024 * 1024) {
            reject("photo", "Choose a photo no larger than 10 MB.");
        }
    }

    if (!valid) {
        feedback.textContent = "Please check the highlighted fields.";
        focusFirstError();
        return;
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
    let navigating = false;

    try {
        const tokenResponse = await fetch("/api/auth/csrf", {
            cache: "no-store"
        });

        if (!tokenResponse.ok) {
            throw new Error(
                "Unable to prepare your submission. Please try again."
            );
        }

        const csrf = await tokenResponse.json();

        // Let the browser set the multipart Content-Type.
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
            if (response.status === 413) {
                showFieldError(
                    "photo",
                    "The upload is too large. Choose a photo no larger than 10 MB."
                );

                feedback.textContent =
                    "Please check the highlighted field.";

                focusFirstError();
                return;
            }

            if (
                result?.errors &&
                typeof result.errors === "object" &&
                !Array.isArray(result.errors) &&
                Object.keys(result.errors).length > 0
            ) {
                displayServerErrors(result.errors);
                return;
            }

            if (response.status === 401) {
                throw new Error(
                    "Your session has expired. Sign in again before submitting."
                );
            }

            if (response.status === 403) {
                throw new Error(
                    "Your session could not authorize this submission. " +
                    "Check that you are signed in as a student."
                );
            }

            throw new Error(
                result?.detail ||
                result?.message ||
                "Your report could not be saved. Please try again."
            );
        }

        if (!Number.isSafeInteger(result?.id) || result.id < 1) {
            throw new Error("The server did not return a tracking ID. Check your dashboard before submitting again.");
        }

        window.location.assign("index.html?submitted=" + result.id);
        navigating = true;
    } catch (error) {
        console.error(error);

        feedback.textContent =
            error.message ||
            "Your report could not be saved. Please try again.";
    } finally {
        if (!navigating) {
            submitButton.disabled = false;
            submitButton.textContent = originalSubmitText;
        }
    }
});

// Leave the form without saving.
cancelButton.addEventListener("click", function () {
    window.location.href = "index.html";
});
