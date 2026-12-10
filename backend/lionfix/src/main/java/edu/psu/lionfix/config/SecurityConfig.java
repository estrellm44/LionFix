package edu.psu.lionfix.config;

import jakarta.servlet.DispatcherType;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

// Configure login, logout, sessions, and role restrictions.
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http)
            throws Exception {

        http
                .authorizeHttpRequests(authorize -> authorize
                        .dispatcherTypeMatchers(DispatcherType.ERROR)
                        .permitAll()

                        // Public login page, assets, and security token.
                        .requestMatchers(
                                "/login",
                                "/login.html",
                                "/login.js",
                                "/api/auth/csrf",
                                "/style.css",
                                "/favicon.ico",
                                "/images/**"
                        )
                        .permitAll()

                        // Administrator pages and endpoints.
                        .requestMatchers(
                                "/administrator.html",
                                "/api/administrator/**"
                        )
                        .hasRole("ADMINISTRATOR")

                        // Staff pages and endpoints.
                        .requestMatchers(
                                "/staff.html",
                                "/staff-request-details.html",
                                "/api/staff/**"
                        )
                        .hasRole("STAFF")

                        // Student pages and endpoints.
                        .requestMatchers(
                                "/",
                                "/index.html",
                                "/report-issue.html",
                                "/request-details.html",
                                "/api/student/**"
                        )
                        .hasRole("STUDENT")

                        .anyRequest()
                        .authenticated()
                )

                .formLogin(form -> form
                        .loginPage("/login.html")
                        .loginProcessingUrl("/login")
                        .failureUrl("/login.html?error")
                        .successHandler((request, response, authentication) -> {
                            boolean administrator = authentication
                                    .getAuthorities()
                                    .stream()
                                    .anyMatch(authority -> authority
                                            .getAuthority()
                                            .equals("ROLE_ADMINISTRATOR"));

                            boolean staff = authentication
                                    .getAuthorities()
                                    .stream()
                                    .anyMatch(authority -> authority
                                            .getAuthority()
                                            .equals("ROLE_STAFF"));

                            String destination = administrator
                                    ? "/administrator.html"
                                    : staff
                                            ? "/staff.html"
                                            : "/index.html";

                            response.sendRedirect(
                                    request.getContextPath() + destination
                            );
                        })
                        .permitAll()
                )

                .logout(logout -> logout
                        .logoutSuccessUrl("/login.html?logout")
                        .permitAll()
                )

                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(
                                (request, response, exception) -> {
                                    String apiPrefix =
                                            request.getContextPath() + "/api/";

                                    if (request.getRequestURI()
                                            .startsWith(apiPrefix)) {

                                        response.sendError(401);
                                    } else {
                                        response.sendRedirect(
                                                request.getContextPath()
                                                        + "/login.html"
                                        );
                                    }
                                }
                        )
                );

        // Keep session and CSRF protections enabled.
        return http.build();
    }
}