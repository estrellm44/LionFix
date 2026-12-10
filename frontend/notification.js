// Load notifications from the backend and save their read status.
const currentFile = window.location.pathname.split("/").pop();

const isStudentPage = [
    "",
    "index.html",
    "report-issue.html",
    "request-details.html"
].includes(currentFile);

const isStaffPage = [
    "staff.html",
    "staff-request-details.html"
].includes(currentFile);

const notificationsEndpoint = isStaffPage
    ? "/api/staff/notifications"
    : "/api/student/notifications";

const notificationDetailsPage = isStaffPage
    ? "staff-request-details.html"
    : "request-details.html";

const notificationsButton =
    document.getElementById("notifications-button");
const notificationsPanel =
    document.getElementById("notifications-panel");
const notificationsList =
    document.getElementById("notifications-list");
const notificationsEmpty =
    document.getElementById("notifications-empty");
const unreadDot =
    document.getElementById("notifications-unread-dot");

let notifications = [];
let unreadSignature;

// Update the unread dot and the bell's accessible description.
function updateUnreadIndicator() {
    const unreadCount = notifications.filter(function (notification) {
        return !notification.readAt;
    }).length;

    unreadDot.hidden = unreadCount === 0;

    notificationsButton.setAttribute(
        "aria-label",
        unreadCount > 0
            ? `Notifications, ${unreadCount} unread`
            : "Notifications, no unread notifications"
    );
}

// Keep panel visibility and accessibility information in sync.
function setNotificationsOpen(isOpen) {
    notificationsPanel.hidden = !isOpen;
    notificationsButton.setAttribute("aria-expanded", String(isOpen));
}

// Build links using the notifications returned by the backend.
function displayNotifications() {
    // Display only notifications that have not been read.
    const unreadNotifications = notifications.filter(function (notification) {
        return !notification.readAt;
    });
    const signature = JSON.stringify(unreadNotifications);
    const previousFocus = notificationsList.contains(document.activeElement)
        ? document.activeElement.dataset.notificationId
        : null;

    if (signature !== unreadSignature) {
        notificationsList.replaceChildren();
        unreadSignature = signature;
        unreadNotifications.forEach(renderNotification);
        if (previousFocus) {
            const link = Array.from(notificationsList.querySelectorAll("a"))
                .find(item => item.dataset.notificationId === previousFocus);
            (link || notificationsButton).focus();
        }
    }

    notificationsEmpty.textContent = "No unread notifications.";
    notificationsEmpty.hidden = unreadNotifications.length > 0;
    notificationsList.hidden = unreadNotifications.length === 0;
    updateUnreadIndicator();
}

function renderNotification(notification) {
    const item = document.createElement("li");
    const link = document.createElement("a");

    link.href =
        notificationDetailsPage + "?id=" +
        encodeURIComponent(notification.requestId);

    link.textContent = notification.text;
    const created = new Date(notification.createdAt);
    if (Number.isFinite(created.getTime())) {
        const timestamp = document.createElement("time");
        timestamp.dateTime = created.toISOString();
        timestamp.textContent = created.toLocaleString([], { dateStyle: "medium", timeStyle: "short" });
        link.append(timestamp);
    }
    link.dataset.unread = String(!notification.readAt);
    link.dataset.notificationId = String(notification.id);

    let saving = false;

    // Save read status before following the notification link.
    link.addEventListener("click", async function (event) {
        // Preserve browser behavior for opening links in another tab.
        if (
            event.ctrlKey ||
            event.metaKey ||
            event.shiftKey ||
            event.altKey
        ) {
            return;
        }

        event.preventDefault();

        if (saving) {
            return;
        }

        if (notification.readAt) {
            window.location.href = link.href;
            return;
        }

        saving = true;
        notificationsEmpty.hidden = true;

        try {
            // Get a fresh security token for the current session.
            const tokenResponse = await fetch("/api/auth/csrf", {
                cache: "no-store",
                signal: AbortSignal.timeout(4000)
            });

            if (!tokenResponse.ok) {
                throw new Error("Unable to load the security token.");
            }

            const csrf = await tokenResponse.json();

            // Mark the notification as read using the security token.
            const response = await fetch(
                `${notificationsEndpoint}/${encodeURIComponent(notification.id)}/read`,
                {
                    method: "PATCH",
                    signal: AbortSignal.timeout(4000),
                    headers: {
                        [csrf.headerName]: csrf.token
                    }
                }
            );

            if (!response.ok) {
                throw new Error("Unable to mark notification as read.");
            }

            notification.readAt = new Date().toISOString();

            // Remove the read notification and refresh the unread dot.
            displayNotifications();
        } catch (error) {
            console.warn("Unable to mark the notification as read.", error);
        } finally {
            window.location.assign(link.href);
        }
    });

    item.appendChild(link);
    notificationsList.appendChild(item);
}

// Load notifications for the current student or staff page.
async function loadNotifications() {
    try {
        const response = await fetch(notificationsEndpoint, {
            cache: "no-store",
            signal: AbortSignal.timeout(8000)
        });

        if (!response.ok) {
            throw new Error("Unable to load notifications.");
        }

        notifications = await response.json();
        displayNotifications();
    } catch (error) {
        console.error(error);

        notificationsEmpty.textContent =
            "Unable to load notifications. Please try again.";
        notificationsEmpty.hidden = false;

        // Keep previously loaded notifications available.
        updateUnreadIndicator();
    }
}

// Open the panel and refresh its notifications.
notificationsButton.addEventListener("click", function () {
    const opening = notificationsPanel.hidden;
    setNotificationsOpen(opening);

    if (opening) {
        refreshNotifications();
    }
});

// Close when clicking outside the notification area.
document.addEventListener("click", function (event) {
    if (
        !notificationsButton.contains(event.target) &&
        !notificationsPanel.contains(event.target)
    ) {
        setNotificationsOpen(false);
    }
});

// Close with Escape and return focus to the bell.
document.addEventListener("keydown", function (event) {
    if (event.key === "Escape" && !notificationsPanel.hidden) {
        setNotificationsOpen(false);
        notificationsButton.focus();
    }
});

// Refresh automatically while a student or staff page is visible.
let refreshingNotifications = false;

async function refreshNotifications() {
    if (
        document.hidden ||
        refreshingNotifications ||
        (!isStudentPage && !isStaffPage)
    ) {
        return;
    }

    refreshingNotifications = true;

    try {
        await loadNotifications();
    } finally {
        refreshingNotifications = false;
    }
}

// Poll every three seconds to leave time for the backend response.
if (isStudentPage || isStaffPage) {
    refreshNotifications();
    window.setInterval(refreshNotifications, 3000);

    // Refresh immediately when the user returns to this browser tab.
    document.addEventListener("visibilitychange", function () {
        if (!document.hidden) {
            refreshNotifications();
        }
    });
} else {
    notificationsButton.hidden = true;
}
