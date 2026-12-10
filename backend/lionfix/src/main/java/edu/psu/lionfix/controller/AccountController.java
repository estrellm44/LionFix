package edu.psu.lionfix.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import edu.psu.lionfix.dto.CurrentAccountResponse;
import edu.psu.lionfix.service.CurrentUserService;

// Supply the signed-in account's display information.
@RestController
public class AccountController {

    private final CurrentUserService currentUser;

    public AccountController(CurrentUserService currentUser) {
        this.currentUser = currentUser;
    }

    @GetMapping("/api/auth/me")
    public ResponseEntity<CurrentAccountResponse> getCurrentAccount() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(currentUser.getCurrentAccount());
    }
}