// Submit the login form with the required security token.
const loginForm = document.querySelector(".login-form");
const loginError = document.getElementById("login-error");
const loginButton = loginForm.querySelector('button[type="submit"]');

const loginParameters = new URLSearchParams(window.location.search);

if (loginParameters.has("error")) {
    loginError.textContent = "Incorrect email or password.";
    loginError.hidden = false;
}

if (loginParameters.has("logout")) {
    const confirmation = document.createElement("p");
    confirmation.setAttribute("role", "status");
    confirmation.textContent = "You have been signed out.";
    loginForm.before(confirmation);
}

loginForm.addEventListener("submit", async function (event) {
    event.preventDefault();

    if (loginButton.disabled) {
        return;
    }

    loginButton.disabled = true;
    loginError.hidden = true;

    try {
        const response = await fetch("/api/auth/csrf", {
            cache: "no-store"
        });

        if (!response.ok) {
            throw new Error("Could not prepare sign in.");
        }

        const csrf = await response.json();

        let tokenInput = loginForm.querySelector(
            'input[data-csrf-token]'
        );

        if (!tokenInput) {
            tokenInput = document.createElement("input");
            tokenInput.type = "hidden";
            tokenInput.dataset.csrfToken = "true";
            loginForm.appendChild(tokenInput);
        }

        tokenInput.name = csrf.parameterName;
        tokenInput.value = csrf.token;

        // Submit normally so Spring Security handles the redirect.
        HTMLFormElement.prototype.submit.call(loginForm);
    } catch (error) {
        console.error(error);

        loginError.textContent =
            "Unable to sign in. Please try again.";
        loginError.hidden = false;
        loginButton.disabled = false;
    }
});