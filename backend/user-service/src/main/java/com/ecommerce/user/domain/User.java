package com.ecommerce.user.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;

@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

    @Id
    private UUID id;
    private String email;
    private String passwordHash;
    private String firstName;
    private String lastName;
    private String phone;

    @Enumerated(EnumType.STRING)
    private AccountStatus status;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role")
    @Enumerated(EnumType.STRING)
    @BatchSize(size = 50)
    private Set<Role> roles = new HashSet<>();

    // A wrapper type lets Spring Data recognise new entities despite the assigned id.
    @Version
    private Long version;

    private Instant createdAt;
    private Instant updatedAt;

    public static User register(UUID id, String email, String passwordHash, String firstName, String lastName,
            String phone, Set<Role> roles) {
        User user = new User();
        user.id = id;
        user.email = normaliseEmail(email);
        user.passwordHash = passwordHash;
        user.firstName = firstName.strip();
        user.lastName = lastName.strip();
        user.phone = phone;
        user.status = AccountStatus.ACTIVE;
        user.roles = new HashSet<>(roles);
        user.createdAt = Instant.now();
        user.updatedAt = user.createdAt;
        return user;
    }

    public static String normaliseEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    public boolean canLogIn() {
        return status == AccountStatus.ACTIVE && passwordHash != null;
    }

    public void updateProfile(String firstName, String lastName, String phone) {
        this.firstName = firstName.strip();
        this.lastName = lastName.strip();
        this.phone = phone;
        touch();
    }

    public void changeStatus(AccountStatus newStatus) {
        this.status = newStatus;
        touch();
    }

    public void replaceRoles(Set<Role> newRoles) {
        if (newRoles.isEmpty()) {
            throw new IllegalArgumentException("A user must keep at least one role");
        }
        roles.clear();
        roles.addAll(EnumSet.copyOf(newRoles));
        touch();
    }

    private void touch() {
        updatedAt = Instant.now();
    }
}
