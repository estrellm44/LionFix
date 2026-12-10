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
    notificationsList.replaceChildren();

    // Display only notifications that have not been read.
    const unreadNotifications = notifications.filter(function (notification) {
        return !notification.readAt;
    });

    unreadNotifications.forEach(function (notification) {
        const item = document.createElement("li");
        const link = document.createElement("a");

        link.href =
            notificationDetailsPage + "?id=" +
            encodeURIComponent(notification.requestId);

        link.textContent = notification.text;
        link.dataset.unread = String(!notification.readAt);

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
                    cache: "no-store"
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

                window.location.href = link.href;
            } catch (error) {
                console.error(error);

                notificationsEmpty.textContent =
                    "Unable to update this notification. Please try again.";
                notificationsEmpty.hidden = false;
            } finally {
                saving = false;
            }
        });

        item.appendChild(link);
        notificationsList.appendChild(item);
    });

    notificationsEmpty.textContent = "No unread notifications.";
    notificationsEmpty.hidden = unreadNotifications.length > 0;
    notificationsList.hidden = unreadNotifications.length === 0;

    updateUnreadIndicator();
}

// Load notifications for the current student or staff page.
async function loadNotifications() {
    if (!isStudentPage && !isStaffPage) {
        // Administrator notifications are not connected yet.
        displayNotifications();
        return;
    }

    try {
        const response = await fetch(notificationsEndpoint, {
            cache: "no-store"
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
        loadNotifications();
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

// Load notifications when the page opens.
loadNotifications();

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
    window.setInterval(refreshNotifications, 3000);

    // Refresh immediately when the user returns to this browser tab.
    document.addEventListener("visibilitychange", function () {
        if (!document.hidden) {
            refreshNotifications();
        }
    });
}