// Handle the "Report an issue" form: validate, build a request, save it,
// and return the student to their dashboard.
//
// Requests are saved to localStorage until the backend is connected.
// When the API exists, replace saveRequest() with a fetch() POST.

const SUBMITTED_KEY = "lionfix-submitted-requests";

const form = document.querySelector(".submission-form");
const cancelButton = form.querySelector('.form-action button[type="button"]');
const submitButton = form.querySelector('button[type="submit"]');

// Show a message under the form without using alert().
const feedback = document.createElement("p");
feedback.setAttribute("role", "status");
form.appendChild(feedback);

// The form uses lowercase values; the rest of the app uses display text.
const categoryNames = {
    maintenance: "Maintenance",
    technology: "Technology",
    safety: "Safety",
    other: "Other"
};

const campusNames = {
    "main-campus": "Main campus"
};

// Stop students from reporting an issue they haven't seen yet.
const timeInput = document.getElementById("time-observed");
const now = new Date();
now.setMinutes(now.getMinutes() - now.getTimezoneOffset());
timeInput.max = now.toISOString().slice(0, 16);

// Read the saved requests, or an empty list if storage is unavailable.
function loadSavedRequests() {
    try {
        const saved = JSON.parse(localStorage.getItem(SUBMITTED_KEY) || "[]");
        return Array.isArray(saved) ? saved : [];
    } catch {
        return [];
    }
}

// Returns true if the request was saved.
function saveRequest(request) {
    try {
        const saved = loadSavedRequests();
        saved.push(request);
        localStorage.setItem(SUBMITTED_KEY, JSON.stringify(saved));
        return true;
    } catch {
        return false;
    }
}

// Pick an ID that doesn't collide with any request already loaded.
function nextRequestId() {
    const ids = typeof requests !== "undefined"
        ? requests.map(function (item) { return Number(item.id) || 0; })
        : [];
    return Math.max(0, ...ids) + 1;
}

// Turn the chosen photo into a data URL so it can be stored and displayed.
function readPhoto(file) {
    return new Promise(function (resolve) {
        if (!file) {
            resolve(null);
            return;
        }

        const reader = new FileReader();
        reader.onload = function () { resolve(reader.result); };
        reader.onerror = function () { resolve(null); };
        reader.readAsDataURL(file);
    });
}

// Format the datetime-local value like the sample data: "Nov 1, 2026, 3:15 PM".
function formatObservedTime(value) {
    return new Date(value).toLocaleString("en-US", {
        month: "short",
        day: "numeric",
        year: "numeric",
        hour: "numeric",
        minute: "2-digit"
    });
}

form.addEventListener("submit", async function (event) {
    event.preventDefault();
    feedback.textContent = "";

    const data = new FormData(form);
    const description = data.get("description").trim();
    const building = data.get("building").trim();
    const location = data.get("location").trim();
    const comments = data.get("additional-comments").trim();
    const observed = data.get("time-observed");
    const photo = data.get("photo");

    // Trimmed fields can pass the browser's "required" check while blank.
    if (!description || !building || !location) {
        feedback.textContent = "Please fill in every required field.";
        return;
    }

    if (new Date(observed) > new Date()) {
        feedback.textContent = "The time observed can't be in the future.";
        return;
    }

    // Keep stored photos small enough for localStorage.
    if (photo && photo.size > 1024 * 1024) {
        feedback.textContent = "Please choose a photo under 1 MB.";
        return;
    }

    submitButton.disabled = true;

    const request = {
        id: nextRequestId(),
        description: description,
        category: categoryNames[data.get("category")],
        campus: campusNames[data.get("campus")],
        building: building,
        specific_location: location,
        status: "Submitted",
        createdTime: new Date().toISOString().slice(0, 10),
        observedTime: formatObservedTime(observed)
    };

    if (comments) {
        request.additionalComments = comments;
    }

    const photoUrl = await readPhoto(photo && photo.size > 0 ? photo : null);
    if (photoUrl) {
        request.attachmentUrl = photoUrl;
    }

    if (!saveRequest(request)) {
        feedback.textContent =
            "Your report couldn't be saved. Try again without a photo.";
        submitButton.disabled = false;
        return;
    }

    window.location.href = "index.html";
});

// Leave the form without saving.
cancelButton.addEventListener("click", function () {
    window.location.href = "index.html";
});
