// Display sample notifications and remember which ones have been read.
const currentFile = window.location.pathname.split("/").pop();

const isStudentPage = [
    "",
    "index.html",
    "report-issue.html",
    "request-details.html"
].includes(currentFile);

// Each notification needs its own unique, permanent ID.
const studentNotifications = isStudentPage ? [
    {
        id: "sample-assignment-1",
        requestId: 1,
        text: "Your report has been assigned to a staff member."
    },
    {
        id: "sample-inquiry-2",
        requestId: 2,
        text: "Staff requested more information about your report."
    }
] : [];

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

// This key is for the sample student only.
// Real accounts will need their own saved read status.
const readStorageKey = "lionfix-sample-student-read-notifications";

// Load saved IDs, or start empty if storage is unavailable or invalid.
function loadReadNotifications() {
    try {
        const saved = JSON.parse(
            localStorage.getItem(readStorageKey) || "[]"
        );

        return new Set(
            Array.isArray(saved)
                ? saved.filter(id => typeof id === "string")
                : []
        );
    } catch {
        return new Set();
    }
}

const readNotificationIds = loadReadNotifications();

// Save read IDs so they survive navigation and refreshes.
function saveReadNotifications() {
    try {
        localStorage.setItem(
            readStorageKey,
            JSON.stringify([...readNotificationIds])
        );
    } catch {
        // Read tracking still works on this page if storage is unavailable.
    }
}

// Update the dot and the bell's accessible description.
function updateUnreadIndicator() {
    const unreadCount = studentNotifications.filter(function (notification) {
        return !readNotificationIds.has(notification.id);
    }).length;

    unreadDot.hidden = unreadCount === 0;

    notificationsButton.setAttribute(
        "aria-label",
        unreadCount > 0
            ? `Notifications, ${unreadCount} unread`
            : "Notifications, no unread notifications"
    );
}

// Build the notification links.
notificationsList.replaceChildren();

studentNotifications.forEach(function (notification) {
    const item = document.createElement("li");
    const link = document.createElement("a");

    link.href =
        "request-details.html?id=" +
        encodeURIComponent(notification.requestId);

    link.textContent = notification.text;
    link.dataset.unread = String(
        !readNotificationIds.has(notification.id)
    );

    // Mark this notification as read before following its link.
    link.addEventListener("click", function () {
        readNotificationIds.add(notification.id);
        saveReadNotifications();

        link.dataset.unread = "false";
        updateUnreadIndicator();
    });

    item.appendChild(link);
    notificationsList.appendChild(item);
});

notificationsEmpty.hidden = studentNotifications.length > 0;
notificationsList.hidden = studentNotifications.length === 0;
updateUnreadIndicator();

// Keep panel visibility and accessibility information in sync.
function setNotificationsOpen(isOpen) {
    notificationsPanel.hidden = !isOpen;
    notificationsButton.setAttribute("aria-expanded", String(isOpen));
}

notificationsButton.addEventListener("click", function () {
    setNotificationsOpen(notificationsPanel.hidden);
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