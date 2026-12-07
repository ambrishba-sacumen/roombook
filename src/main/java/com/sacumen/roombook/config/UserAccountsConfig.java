package com.sacumen.roombook.config;

import java.util.List;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

/**
 * The API's user accounts, from {@link AuthProperties}. Kept apart from {@link SecurityConfig} so web slice
 * tests can load the access rules with {@code @WithMockUser} and no configured accounts.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AuthProperties.class)
public class UserAccountsConfig {

    /** A value that already names a strong hashing algorithm, e.g. {bcrypt}$2a$10$..., is stored as-is. */
    private static final Pattern PRE_HASHED = Pattern.compile("^\\{(bcrypt|argon2|pbkdf2|scrypt)(@SpringSecurity_v5_8)?}.+");

    /** Hashes new passwords with BCrypt and checks stored ones by their {id} prefix. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    public UserDetailsService userDetailsService(AuthProperties properties, PasswordEncoder passwordEncoder) {
        List<UserDetails> users = properties.users().stream()
                .map(user -> User.withUsername(user.username())
                        .password(storedPassword(user.password(), passwordEncoder))
                        .roles(user.roles().stream().map(Enum::name).toArray(String[]::new))
                        .build())
                .toList();
        return new InMemoryUserDetailsManager(users);
    }

    static String storedPassword(String configured, PasswordEncoder passwordEncoder) {
        return PRE_HASHED.matcher(configured).matches() ? configured : passwordEncoder.encode(configured);
    }
}
