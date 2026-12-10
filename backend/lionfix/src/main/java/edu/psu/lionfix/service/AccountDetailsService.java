package edu.psu.lionfix.service;

import java.util.Locale;

import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import edu.psu.lionfix.repository.UserAccountsRepository;

// Supply SQLite accounts to Spring Security.
@Service
public class AccountDetailsService implements UserDetailsService {

    private final UserAccountsRepository repository;

    public AccountDetailsService(UserAccountsRepository repository) {
        this.repository = repository;
    }

    @Override
    public UserDetails loadUserByUsername(String email)
            throws UsernameNotFoundException {

        String normalizedEmail = email == null
                ? ""
                : email.trim().toLowerCase(Locale.ROOT);

        UserAccountsRepository.Account account =
                repository.findByEmail(normalizedEmail)
                        .orElseThrow(() -> new UsernameNotFoundException(
                                "Invalid email or password."
                        ));

        // Accounts cannot sign in until a password hash is configured.
        if (account.passwordHash() == null
                || account.passwordHash().isBlank()) {

            throw new UsernameNotFoundException(
                    "Invalid email or password."
            );
        }

        String role = switch (account.role()) {
            case "Student" -> "STUDENT";
            case "Staff" -> "STAFF";
            case "Administrator" -> "ADMINISTRATOR";
            default -> throw new UsernameNotFoundException(
                    "Invalid email or password."
            );
        };

        return User.withUsername(account.email())
                .password(account.passwordHash())
                .roles(role)
                .disabled(!account.active())
                .build();
    }
}

