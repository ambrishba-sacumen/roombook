package com.sacumen.roombook.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class UserAccountsConfigTest {

    private static final String BCRYPT_S3CRET = "{bcrypt}" + new BCryptPasswordEncoder(4).encode("s3cret");

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(UserAccountsConfig.class);

    @Test
    void plainPasswordIsStoredAsBcryptHashAndStillMatches() {
        runner.withPropertyValues(
                        "roombook.security.users[0].username=alice",
                        "roombook.security.users[0].password=s3cret",
                        "roombook.security.users[0].roles=ADMIN")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    UserDetails alice = ctx.getBean(UserDetailsService.class).loadUserByUsername("alice");
                    assertThat(alice.getPassword()).startsWith("{bcrypt}").doesNotContain("s3cret");
                    assertThat(ctx.getBean(PasswordEncoder.class).matches("s3cret", alice.getPassword())).isTrue();
                    assertThat(alice.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_ADMIN");
                });
    }

    @Test
    void preHashedPasswordIsStoredAsIs() {
        runner.withPropertyValues(
                        "roombook.security.users[0].username=alice",
                        "roombook.security.users[0].password=" + BCRYPT_S3CRET,
                        "roombook.security.users[0].roles=USER")
                .run(ctx -> {
                    UserDetails alice = ctx.getBean(UserDetailsService.class).loadUserByUsername("alice");
                    assertThat(alice.getPassword()).isEqualTo(BCRYPT_S3CRET);
                    assertThat(ctx.getBean(PasswordEncoder.class).matches("s3cret", alice.getPassword())).isTrue();
                });
    }

    @Test
    void failsWithNoUsers() {
        runner.run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void failsWhenAUserHasNoPassword() {
        runner.withPropertyValues(
                        "roombook.security.users[0].username=alice",
                        "roombook.security.users[0].roles=USER")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void failsWhenAUserHasNoRoles() {
        runner.withPropertyValues(
                        "roombook.security.users[0].username=alice",
                        "roombook.security.users[0].password=s3cret")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void failsOnUnknownRole() {
        runner.withPropertyValues(
                        "roombook.security.users[0].username=alice",
                        "roombook.security.users[0].password=s3cret",
                        "roombook.security.users[0].roles=SUPERUSER")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void failsOnDuplicateUsername() {
        runner.withPropertyValues(
                        "roombook.security.users[0].username=alice",
                        "roombook.security.users[0].password=one",
                        "roombook.security.users[0].roles=USER",
                        "roombook.security.users[1].username=alice",
                        "roombook.security.users[1].password=two",
                        "roombook.security.users[1].roles=ADMIN")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void toStringDoesNotRevealThePassword() {
        var user = new AuthProperties.User("alice", "s3cret", Set.of(AuthProperties.Role.USER));
        assertThat(user.toString()).contains("alice").doesNotContain("s3cret");
    }
}
