package com.ecommerce.user.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "user_preferences")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserPreferences implements Persistable<UUID> {

    @Id
    private UUID userId;
    private String language;
    private String currency;
    private boolean marketingEmails;
    private Instant updatedAt;

    @jakarta.persistence.Transient
    private boolean isNew;

    public static UserPreferences defaults(UUID userId) {
        UserPreferences preferences = new UserPreferences();
        preferences.userId = userId;
        preferences.language = "en";
        preferences.currency = "USD";
        preferences.updatedAt = Instant.now();
        preferences.isNew = true;
        return preferences;
    }

    public void update(String language, String currency, boolean marketingEmails) {
        this.language = language;
        this.currency = currency;
        this.marketingEmails = marketingEmails;
        this.updatedAt = Instant.now();
    }

    @Override
    public UUID getId() {
        return userId;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }
}
