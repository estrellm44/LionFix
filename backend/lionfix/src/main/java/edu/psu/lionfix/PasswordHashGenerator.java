package edu.psu.lionfix;

import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

// Generate a password hash for local demo accounts.
public class PasswordHashGenerator {

    public static void main(String[] args) {
        PasswordEncoder encoder =
                PasswordEncoderFactories.createDelegatingPasswordEncoder();

        // Demo password only. Do not use a personal password here.
        String demoPassword = "LionFix-Demo-2026!";

        System.out.println(encoder.encode(demoPassword));
    }
}