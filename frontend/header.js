// Build the shared website header, account controls, and notification bell.
const siteHeader = document.getElementById("site-header");

if (siteHeader) {
    siteHeader.innerHTML = `
        <a href="index.html" class="logo" aria-label="LionFix home">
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
                    href="login.html"
                    id="header-sign-in"
                    class="header-account-button"
                >
                    Sign in
                </a>

                <form
                    id="header-sign-out-form"
                    action="/logout"
                    method="post"
                    hidden
                >
                    <button
                        type="submit"
                        class="header-account-button"
                    >
                        Sign out
                    </button>
                </form>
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
}