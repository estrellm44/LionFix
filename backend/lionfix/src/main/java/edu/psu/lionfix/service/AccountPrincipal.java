package edu.psu.lionfix.service;

import java.io.Serial;
import java.util.List;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import edu.psu.lionfix.repository.UserAccountsRepository.Account;

// Spring Security erases the inherited password after authentication.
final class AccountPrincipal extends User {

    @Serial
    private static final long serialVersionUID = 1L;

    private final long accountId;
    private final String role;

    AccountPrincipal(Account account, String authority) {
        super(account.email(), account.passwordHash(), account.active(),
                true, true, true, List.of(new SimpleGrantedAuthority(authority)));
        this.accountId = account.id();
        this.role = account.role();
    }

    long accountId() {
        return accountId;
    }

    String role() {
        return role;
    }
}
