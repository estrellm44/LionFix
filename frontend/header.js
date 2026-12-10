// Build the shared website header, account controls, and notification bell.
const siteHeader = document.getElementById("site-header");

if (siteHeader) {
    const main = document.querySelector("main");
    if (main) {
        main.id ||= "main-content";
        main.tabIndex = -1;
        const skip = document.createElement("a");
        skip.className = "skip-link";
        skip.href = "#" + main.id;
        skip.textContent = "Skip to main content";
        siteHeader.before(skip);
    }
    siteHeader.innerHTML = `
        <a href="/login.html" class="logo" aria-label="LionFix home">
            LF
        </a>

        <div class="app-name">
            <p class="site-name">LionFix</p>
            <p>Campus Issue Portal</p>
        </div>

        <div class="header-actions">
            <div class="header-account">
                <span id="header-user-name" hidden></span>

                <a
                    href="/login.html"
                    id="header-sign-in"
                    class="header-account-button"
                    hidden
                >
                    Sign in
                </a>

                <button
                    type="button"
                    id="header-sign-out"
                    class="header-account-button"
                >
                    Sign out
                </button>

                <span
                    id="header-account-feedback"
                    role="status"
                ></span>
            </div>

            <div class="notifications">
                <button
                    type="button"
                    id="notifications-button"
                    aria-label="Notifications"
                    aria-expanded="false"
                    aria-controls="notifications-panel"
                >
                    <svg
                        width="24"
                        height="24"
                        viewBox="0 0 24 24"
                        fill="none"
                        stroke="currentColor"
                        stroke-width="1.5"
                        aria-hidden="true"
                    >
                        <path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9"/>
                        <path d="M10 21h4"/>
                    </svg>

                    <span
                        id="notifications-unread-dot"
                        aria-hidden="true"
                        hidden
                    ></span>
                </button>

                <section
                    id="notifications-panel"
                    aria-labelledby="notifications-heading"
                    hidden
                >
                    <h2 id="notifications-heading">Notifications</h2>

                    <p id="notifications-empty">No new notifications.</p>
                    <ul id="notifications-list" hidden></ul>
                </section>
            </div>
        </div>
    `;

    const logo = siteHeader.querySelector(".logo");
    const userName = document.getElementById("header-user-name");
    const signInLink = document.getElementById("header-sign-in");
    const signOutButton = document.getElementById("header-sign-out");
    const accountFeedback =
        document.getElementById("header-account-feedback");
    const notificationArea = siteHeader.querySelector(".notifications");
    const navigation = document.querySelector(".main-navigation");

    // Remove the old links while the signed-in role is loading.
    if (navigation) {
        navigation.replaceChildren();
    }

    // Build navigation appropriate to the signed-in account.
    function displayAccountNavigation(account) {
        if (!navigation) {
            return;
        }

        const linksByRole = {
            Student: [
                { text: "My reports", href: "/index.html" },
                { text: "Report an issue", href: "/report-issue.html" }
            ],
            Staff: [
                { text: "Assigned reports", href: "/staff.html" }
            ],
            Administrator: [
                { text: "Report review", href: "/administrator.html" },
                { text: "Analytics", href: "#analytics-heading" },
                { text: "Accounts", href: "#account-management" }
            ]
        };

        navigation.replaceChildren();

        for (const item of linksByRole[account.role] ?? []) {
            const link = document.createElement("a");

            link.href = item.href;
            link.textContent = item.text;

            if (
                window.location.pathname === item.href ||
                (
                    window.location.pathname === "/" &&
                    item.href === "/index.html"
                )
            ) {
                link.setAttribute("aria-current", "page");
            }

            navigation.appendChild(link);
        }
    }

    // Load account information from the authenticated server session.
    async function loadHeaderAccount() {
        try {
            const response = await fetch("/api/auth/me", {
                cache: "no-store"
            });

            if (response.status === 401) {
                userName.hidden = true;
                signInLink.hidden = false;
                signOutButton.hidden = true;
                notificationArea.hidden = true;
                logo.href = "/login.html";
                return;
            }

            if (!response.ok) {
                throw new Error("Unable to load account information.");
            }

            const account = await response.json();

            userName.textContent = account.name;
            userName.hidden = false;

            signInLink.hidden = true;
            signOutButton.hidden = false;

            logo.href = account.dashboardUrl;

            // Administrator notifications are not connected yet.
            notificationArea.hidden =
                account.role === "Administrator";

            displayAccountNavigation(account);
        } catch (error) {
            console.error(error);

            accountFeedback.textContent =
                "Unable to load account information. Please refresh.";
        }
    }

    // End the authenticated session using a protected POST request.
    signOutButton.addEventListener("click", async function () {
        signOutButton.disabled = true;
        accountFeedback.textContent = "";

        try {
            const tokenResponse = await fetch("/api/auth/csrf", {
                cache: "no-store"
            });

            if (!tokenResponse.ok) {
                throw new Error("Could not prepare sign out.");
            }

            const csrf = await tokenResponse.json();

            const response = await fetch("/logout", {
                method: "POST",
                headers: {
                    [csrf.headerName]: csrf.token
                }
            });

            if (!response.ok) {
                throw new Error("Could not sign out.");
            }

            window.location.href = "/login.html?logout";
        } catch (error) {
            console.error(error);

            accountFeedback.textContent =
                "Unable to sign out. Please try again.";

            signOutButton.disabled = false;
        }
    });

    loadHeaderAccount();
}
