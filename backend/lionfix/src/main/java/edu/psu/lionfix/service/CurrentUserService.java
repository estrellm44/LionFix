package edu.psu.lionfix.service;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import edu.psu.lionfix.dto.CurrentAccountResponse;
import edu.psu.lionfix.repository.UserAccountsRepository;

// Identify the signed-in account and verify its current role and status.
@Service
public class CurrentUserService {

    private final UserAccountsRepository repository;

    public CurrentUserService(UserAccountsRepository repository) {
        this.repository = repository;
    }

    public UserAccountsRepository.Account requireSignedIn() {
        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {

            throw new AuthenticationCredentialsNotFoundException(
                    "Sign in to continue."
            );
        }

        if (!(authentication.getPrincipal() instanceof AccountPrincipal principal)) {
            throw new AccessDeniedException("Sign in again to continue.");
        }

        UserAccountsRepository.Account account =
                repository.findById(principal.accountId())
                        .orElseThrow(() -> new AccessDeniedException(
                                "Account unavailable."
                        ));

        if (!account.active()) {
            throw new AccessDeniedException(
                    "This account is inactive."
            );
        }

        if (!account.role().equals(principal.role())) {
            throw new AccessDeniedException("Sign in again to continue.");
        }

        return account;
    }

    public UserAccountsRepository.Account requireRole(String requiredRole) {
        UserAccountsRepository.Account account = requireSignedIn();

        if (!requiredRole.equals(account.role())) {
            throw new AccessDeniedException(
                    "You do not have permission for this action."
            );
        }

        return account;
    }

    // Return display information without exposing the password hash.
    public CurrentAccountResponse getCurrentAccount() {
        UserAccountsRepository.Account account = requireSignedIn();

        String dashboardUrl = switch (account.role()) {
            case "Student" -> "/index.html";
            case "Staff" -> "/staff.html";
            case "Administrator" -> "/administrator.html";
            default -> throw new AccessDeniedException(
                    "Account role unavailable."
            );
        };

        return new CurrentAccountResponse(
                account.id(),
                account.name(),
                account.email(),
                account.role(),
                dashboardUrl
        );
    }
}
