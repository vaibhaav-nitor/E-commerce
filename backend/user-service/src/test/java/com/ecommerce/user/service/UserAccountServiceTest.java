package com.ecommerce.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ecommerce.platform.messaging.DomainEventPublisher;
import com.ecommerce.platform.web.ApiException;
import com.ecommerce.user.api.UserDtos.LoginRequest;
import com.ecommerce.user.api.UserDtos.RegisterRequest;
import com.ecommerce.user.config.UserServiceProperties;
import com.ecommerce.user.domain.AccountStatus;
import com.ecommerce.user.domain.AuditLog;
import com.ecommerce.user.domain.Role;
import com.ecommerce.user.domain.User;
import com.ecommerce.user.repository.AuditLogRepository;
import com.ecommerce.user.repository.UserPreferencesRepository;
import com.ecommerce.user.repository.UserRepository;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class UserAccountServiceTest {

    @Mock UserRepository users;
    @Mock UserPreferencesRepository preferences;
    @Mock AuditLogRepository auditLogs;
    @Mock TokenService tokens;
    @Mock DomainEventPublisher events;

    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private UserAccountService service;

    @BeforeEach
    void setUp() {
        service = new UserAccountService(users, preferences, auditLogs, encoder, tokens, events,
                new UserServiceProperties(new UserServiceProperties.Jwt(true, Duration.ofHours(1), ""), false));
    }

    @Test
    void registrationNormalisesTheEmailHashesThePasswordAndPublishesAnEvent() {
        when(users.save(any(User.class))).thenAnswer(call -> call.getArgument(0));

        User user = service.register(
                new RegisterRequest("  New.User@Example.COM ", "Sup3rSecret", "New", "User", null));

        assertThat(user.getEmail()).isEqualTo("new.user@example.com");
        assertThat(user.getPasswordHash()).isNotEqualTo("Sup3rSecret");
        assertThat(encoder.matches("Sup3rSecret", user.getPasswordHash())).isTrue();
        assertThat(user.getRoles()).containsExactly(Role.CUSTOMER);
        verify(events).publish(eq("user.events"), eq(user.getId().toString()), eq("UserRegistered"), any());
    }

    @Test
    void registrationRejectsAnExistingEmail() {
        when(users.existsByEmail("taken@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.register(
                new RegisterRequest("taken@example.com", "Sup3rSecret", "A", "B", null)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).code()).isEqualTo("EMAIL_ALREADY_REGISTERED");
        verify(users, never()).save(any());
    }

    @Test
    void passwordsLongerThanBcryptSupportsAreRejectedNotTruncated() {
        String multiByte = "é".repeat(40) + "a1";

        assertThatThrownBy(() -> service.register(new RegisterRequest("a@example.com", multiByte, "A", "B", null)))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void wrongPasswordIsAuditedAndGivesTheSameErrorAsAnUnknownAccount() {
        User user = activeUser("Correct-1");
        when(users.findByEmail("a@example.com")).thenReturn(Optional.of(user));
        when(users.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login(new LoginRequest("a@example.com", "Wrong-1")))
                .extracting(ex -> ((ApiException) ex).code()).isEqualTo("INVALID_CREDENTIALS");
        assertThatThrownBy(() -> service.login(new LoginRequest("nobody@example.com", "Wrong-1")))
                .extracting(ex -> ((ApiException) ex).code()).isEqualTo("INVALID_CREDENTIALS");

        verify(auditLogs).save(argThat((AuditLog log) -> log.getAction().equals("LOGIN_FAILED")));
        verify(tokens, never()).issue(any());
    }

    @Test
    void suspendedAccountsCannotLogIn() {
        User user = activeUser("Correct-1");
        user.changeStatus(AccountStatus.SUSPENDED);
        when(users.findByEmail("a@example.com")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> service.login(new LoginRequest("a@example.com", "Correct-1")))
                .extracting(ex -> ((ApiException) ex).code()).isEqualTo("ACCOUNT_NOT_ACTIVE");
        verify(tokens, never()).issue(any());
    }

    @Test
    void administratorsCannotLockThemselvesOut() {
        UUID admin = UUID.randomUUID();

        assertThatThrownBy(() -> service.changeStatus(admin, AccountStatus.SUSPENDED, admin))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.changeRoles(admin, Set.of(Role.CUSTOMER), admin))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void loginRequestsNeverPrintTheirPassword() {
        assertThat(new LoginRequest("a@example.com", "hunter2-secret").toString()).doesNotContain("hunter2");
    }

    private User activeUser(String password) {
        return User.register(UUID.randomUUID(), "a@example.com", encoder.encode(password), "A", "B", null,
                Set.of(Role.CUSTOMER));
    }
}
