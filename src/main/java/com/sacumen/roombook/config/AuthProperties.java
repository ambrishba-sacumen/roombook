package com.sacumen.roombook.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * HTTP Basic user accounts, bound from {@code roombook.security.*} in application.yml.
 *
 * @param users the accounts allowed to call the API; at least one, usernames unique
 */
@Validated
@ConfigurationProperties(prefix = "roombook.security")
public record AuthProperties(@NotEmpty List<@Valid User> users) {

    public AuthProperties {
        if (users != null) {
            Set<String> seen = new HashSet<>();
            for (User user : users) {
                if (user != null && user.username() != null && !seen.add(user.username())) {
                    throw new IllegalArgumentException(
                            "roombook.security.users has more than one user named '" + user.username() + "'");
                }
            }
        }
    }

    /**
     * One account.
     *
     * @param username login name
     * @param password plain text (BCrypt-hashed at startup) or a pre-hashed value with its id, e.g. {bcrypt}$2a$10$...
     * @param roles    at least one; ADMIN implies USER
     */
    public record User(@NotBlank String username, @NotBlank String password, @NotEmpty Set<Role> roles) {

        /** Leaves the password out, so it never reaches a log or an error message. */
        @Override
        public String toString() {
            return "User[username=" + username + ", roles=" + roles + "]";
        }
    }

    public enum Role {
        /** Read rooms; create, view, search and cancel bookings. */
        USER,
        /** Everything USER can, plus create, update and deactivate rooms. */
        ADMIN
    }
}
