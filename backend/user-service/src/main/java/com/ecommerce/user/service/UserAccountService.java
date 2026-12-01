package com.ecommerce.user.service;

import com.ecommerce.platform.messaging.DomainEventPublisher;
import com.ecommerce.platform.messaging.Topics;
import com.ecommerce.platform.web.ApiException;
import com.ecommerce.user.api.UserDtos.LoginRequest;
import com.ecommerce.user.api.UserDtos.PreferencesRequest;
import com.ecommerce.user.api.UserDtos.RegisterRequest;
import com.ecommerce.user.api.UserDtos.UpdateProfileRequest;
import com.ecommerce.user.config.UserServiceProperties;
import com.ecommerce.user.domain.AccountStatus;
import com.ecommerce.user.domain.AuditLog;
import com.ecommerce.user.domain.Role;
import com.ecommerce.user.domain.User;
import com.ecommerce.user.domain.UserPreferences;
import com.ecommerce.user.repository.AuditLogRepository;
import com.ecommerce.user.repository.UserPreferencesRepository;
import com.ecommerce.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserAccountService {

    private static final Logger log = LoggerFactory.getLogger(UserAccountService.class);

    public record UserRegistered(UUID userId, String email, String firstName, String lastName) {
    }

    public record LoginResult(User user, TokenService.IssuedToken token) {
    }

    private final UserRepository users;
    private final UserPreferencesRepository preferences;
    private final AuditLogRepository auditLogs;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokens;
    private final DomainEventPublisher events;
    private final UserServiceProperties properties;
    /** Compared against when the account does not exist, so timing does not reveal valid emails. */
    private final String decoyHash;

    public UserAccountService(UserRepository users, UserPreferencesRepository preferences,
            AuditLogRepository auditLogs, PasswordEncoder passwordEncoder, TokenService tokens,
            DomainEventPublisher events, UserServiceProperties properties) {
        this.users = users;
        this.preferences = preferences;
        this.auditLogs = auditLogs;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.events = events;
        this.properties = properties;
        this.decoyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public User register(RegisterRequest request) {
        requireBcryptCompatible(request.password());
        String email = User.normaliseEmail(request.email());
        if (users.existsByEmail(email)) {
            throw ApiException.conflict("EMAIL_ALREADY_REGISTERED", "An account with this email already exists");
        }
        // Two concurrent registrations are still stopped by the unique index (409 DATA_CONFLICT).
        User user = users.save(User.register(UUID.randomUUID(), email, passwordEncoder.encode(request.password()),
                request.firstName(), request.lastName(), request.phone(), Set.of(Role.CUSTOMER)));
        preferences.save(UserPreferences.defaults(user.getId()));
        auditLogs.save(AuditLog.of(user.getId(), user.getId(), "REGISTERED", null));
        events.publish(Topics.USER_EVENTS, user.getId().toString(), "UserRegistered",
                new UserRegistered(user.getId(), user.getEmail(), user.getFirstName(), user.getLastName()));
        log.info("Registered user {}", user.getId());
        return user;
    }

    // Failed attempts must still be audited, so the rejection does not roll the transaction back.
    @Transactional(noRollbackFor = ApiException.class)
    public LoginResult login(LoginRequest request) {
        Optional<User> found = users.findByEmail(User.normaliseEmail(request.email()));
        String hash = found.map(User::getPasswordHash).orElse(null);
        boolean passwordMatches = passwordEncoder.matches(request.password(), hash == null ? decoyHash : hash);
        if (found.isEmpty() || !passwordMatches || hash == null) {
            found.ifPresent(user -> auditLogs.save(AuditLog.of(user.getId(), null, "LOGIN_FAILED", null)));
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Email or password is incorrect");
        }
        User user = found.get();
        if (!user.canLogIn()) {
            auditLogs.save(AuditLog.of(user.getId(), null, "LOGIN_BLOCKED", user.getStatus().name()));
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_NOT_ACTIVE", "This account is not active");
        }
        auditLogs.save(AuditLog.of(user.getId(), user.getId(), "LOGIN_SUCCEEDED", null));
        return new LoginResult(user, tokens.issue(user));
    }

    @Transactional(readOnly = true)
    public User get(UUID id) {
        return users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
    }

    /** The caller's own profile; optionally provisioned from an external identity provider. */
    @Transactional
    public User currentProfile(UUID userId, Jwt token) {
        Optional<User> existing = users.findById(userId);
        if (existing.isPresent()) {
            return existing.get();
        }
        String email = token.getClaimAsString("email");
        if (!properties.jitProvisioning() || email == null) {
            throw ApiException.notFound("User");
        }
        User user = users.save(User.register(userId, email, null,
                Optional.ofNullable(token.getClaimAsString("given_name")).orElse("New"),
                Optional.ofNullable(token.getClaimAsString("family_name")).orElse("Customer"),
                null, Set.of(Role.CUSTOMER)));
        preferences.save(UserPreferences.defaults(userId));
        auditLogs.save(AuditLog.of(userId, userId, "PROVISIONED_FROM_IDP", null));
        return user;
    }

    @Transactional(readOnly = true)
    public Page<User> search(String email, AccountStatus status, Pageable pageable) {
        String fragment = email == null || email.isBlank() ? null : User.normaliseEmail(email);
        return users.search(fragment, status, pageable);
    }

    @Transactional
    public User updateProfile(UUID userId, UpdateProfileRequest request) {
        User user = get(userId);
        user.updateProfile(request.firstName(), request.lastName(), request.phone());
        auditLogs.save(AuditLog.of(userId, userId, "PROFILE_UPDATED", null));
        return user;
    }

    @Transactional
    public User changeStatus(UUID userId, AccountStatus status, UUID actorId) {
        if (userId.equals(actorId) && status != AccountStatus.ACTIVE) {
            throw ApiException.conflict("CANNOT_DISABLE_SELF", "Administrators cannot disable their own account");
        }
        User user = get(userId);
        AccountStatus previous = user.getStatus();
        user.changeStatus(status);
        auditLogs.save(AuditLog.of(userId, actorId, "STATUS_CHANGED", previous + " -> " + status));
        return user;
    }

    @Transactional
    public User changeRoles(UUID userId, Set<Role> roles, UUID actorId) {
        if (userId.equals(actorId) && !roles.contains(Role.ADMIN)) {
            throw ApiException.conflict("CANNOT_DEMOTE_SELF", "Administrators cannot remove their own admin role");
        }
        User user = get(userId);
        user.replaceRoles(EnumSet.copyOf(roles));
        auditLogs.save(AuditLog.of(userId, actorId, "ROLES_CHANGED",
                roles.stream().map(Enum::name).sorted().collect(Collectors.joining(","))));
        return user;
    }

    @Transactional(readOnly = true)
    public UserPreferences preferencesOf(UUID userId) {
        return preferences.findById(userId).orElseThrow(() -> ApiException.notFound("Preferences"));
    }

    @Transactional
    public UserPreferences updatePreferences(UUID userId, PreferencesRequest request) {
        UserPreferences current = preferencesOf(userId);
        current.update(request.language(), request.currency(), request.marketingEmails());
        return current;
    }

    @Transactional(readOnly = true)
    public List<AuditLog> auditTrail(UUID userId) {
        get(userId);
        return auditLogs.findByUserIdOrderByCreatedAtDesc(userId);
    }

    /** BCrypt only uses the first 72 bytes; reject longer input instead of truncating it. */
    private static void requireBcryptCompatible(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("VALIDATION_FAILED", "password must be at most 72 bytes");
        }
    }
}
