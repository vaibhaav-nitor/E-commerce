package com.ecommerce.user.api;

import com.ecommerce.platform.security.CurrentUser;
import com.ecommerce.platform.web.PageResponse;
import com.ecommerce.platform.web.Paging;
import com.ecommerce.user.api.UserDtos.AuditLogResponse;
import com.ecommerce.user.api.UserDtos.PreferencesRequest;
import com.ecommerce.user.api.UserDtos.PreferencesResponse;
import com.ecommerce.user.api.UserDtos.RegisterRequest;
import com.ecommerce.user.api.UserDtos.UpdateProfileRequest;
import com.ecommerce.user.api.UserDtos.UpdateRolesRequest;
import com.ecommerce.user.api.UserDtos.UpdateStatusRequest;
import com.ecommerce.user.api.UserDtos.UserResponse;
import com.ecommerce.user.domain.AccountStatus;
import com.ecommerce.user.service.UserAccountService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserAccountService accounts;

    public UserController(UserAccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping
    ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
        UserResponse created = UserResponse.from(accounts.register(request));
        return ResponseEntity.created(URI.create("/api/v1/users/" + created.id())).body(created);
    }

    @GetMapping("/me")
    UserResponse me(JwtAuthenticationToken auth) {
        return UserResponse.from(accounts.currentProfile(CurrentUser.from(auth).id(), auth.getToken()));
    }

    @PutMapping("/me")
    UserResponse updateMe(JwtAuthenticationToken auth, @Valid @RequestBody UpdateProfileRequest request) {
        return UserResponse.from(accounts.updateProfile(CurrentUser.from(auth).id(), request));
    }

    @GetMapping("/me/preferences")
    PreferencesResponse preferences(JwtAuthenticationToken auth) {
        return PreferencesResponse.from(accounts.preferencesOf(CurrentUser.from(auth).id()));
    }

    @PutMapping("/me/preferences")
    PreferencesResponse updatePreferences(JwtAuthenticationToken auth,
            @Valid @RequestBody PreferencesRequest request) {
        return PreferencesResponse.from(accounts.updatePreferences(CurrentUser.from(auth).id(), request));
    }

    @GetMapping("/{id}")
    UserResponse byId(JwtAuthenticationToken auth, @PathVariable UUID id) {
        CurrentUser.from(auth).requireOwnerOrAdmin(id, "User");
        return UserResponse.from(accounts.get(id));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    PageResponse<UserResponse> search(@RequestParam(required = false) String email,
            @RequestParam(required = false) AccountStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return PageResponse.from(accounts.search(email, status, Paging.of(page, size, sort,
                Map.of("email", "email", "createdAt", "createdAt"), Sort.by("email"))), UserResponse::from);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    UserResponse changeStatus(JwtAuthenticationToken auth, @PathVariable UUID id,
            @Valid @RequestBody UpdateStatusRequest request) {
        return UserResponse.from(accounts.changeStatus(id, request.status(), CurrentUser.from(auth).id()));
    }

    @PutMapping("/{id}/roles")
    @PreAuthorize("hasRole('ADMIN')")
    UserResponse changeRoles(JwtAuthenticationToken auth, @PathVariable UUID id,
            @Valid @RequestBody UpdateRolesRequest request) {
        return UserResponse.from(accounts.changeRoles(id, request.roles(), CurrentUser.from(auth).id()));
    }

    @GetMapping("/{id}/audit-logs")
    @PreAuthorize("hasRole('ADMIN')")
    List<AuditLogResponse> auditLogs(@PathVariable UUID id) {
        return accounts.auditTrail(id).stream()
                .map(a -> new AuditLogResponse(a.getAction(), a.getDetail(), a.getActorId(), a.getCreatedAt()))
                .toList();
    }
}
