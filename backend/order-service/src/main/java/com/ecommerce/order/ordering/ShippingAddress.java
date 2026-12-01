package com.ecommerce.order.ordering;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Copied onto the order, so later address edits do not change where it was sent. */
@Embeddable
public record ShippingAddress(
        @Column(name = "ship_recipient") @NotBlank @Size(max = 160) String recipient,
        @Column(name = "ship_line1") @NotBlank @Size(max = 160) String line1,
        @Column(name = "ship_line2") @Size(max = 160) String line2,
        @Column(name = "ship_city") @NotBlank @Size(max = 80) String city,
        @Column(name = "ship_state") @Size(max = 80) String state,
        @Column(name = "ship_postal_code") @NotBlank @Pattern(regexp = "^[A-Za-z0-9 -]{3,20}$",
                message = "must be a valid postal code") String postalCode,
        @Column(name = "ship_country") @NotNull @Pattern(regexp = "^[A-Z]{2}$",
                message = "must be a two-letter country code") String country,
        @Column(name = "ship_phone") @Pattern(regexp = "^\\+?[1-9]\\d{6,14}$",
                message = "must be a valid phone number") String phone) {
}
