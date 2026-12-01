package com.ecommerce.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "addresses")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Address {

    @Id
    private UUID id;
    private UUID userId;
    private String label;
    private String recipient;

    @Column(name = "line1")
    private String line1;

    @Column(name = "line2")
    private String line2;

    private String city;
    private String state;
    private String postalCode;
    private String country;
    private String phone;

    @Column(name = "is_default")
    private boolean defaultAddress;

    private Instant createdAt;
    private Instant updatedAt;

    public record Details(String label, String recipient, String line1, String line2, String city, String state,
            String postalCode, String country, String phone) {
    }

    public static Address create(UUID userId, Details details) {
        Address address = new Address();
        address.id = UUID.randomUUID();
        address.userId = userId;
        address.createdAt = Instant.now();
        address.update(details);
        return address;
    }

    public void update(Details details) {
        label = details.label();
        recipient = details.recipient();
        line1 = details.line1();
        line2 = details.line2();
        city = details.city();
        state = details.state();
        postalCode = details.postalCode();
        country = details.country();
        phone = details.phone();
        updatedAt = Instant.now();
    }

    public void markDefault(boolean value) {
        defaultAddress = value;
        updatedAt = Instant.now();
    }
}
