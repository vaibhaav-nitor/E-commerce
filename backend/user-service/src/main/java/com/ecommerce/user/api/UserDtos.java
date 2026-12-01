package com.ecommerce.user.api;

import com.ecommerce.user.domain.AccountStatus;
import com.ecommerce.user.domain.Address;
import com.ecommerce.user.domain.Role;
import com.ecommerce.user.domain.User;
import com.ecommerce.user.domain.UserPreferences;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Request and response contracts. Entities never leave the service layer. */
public final class UserDtos {

    /** Stricter than {@code @Email} alone, which accepts addresses without a domain suffix. */
    public static final String EMAIL_PATTERN = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$";
    /** E.164 style: optional plus, 7 to 15 digits, no leading zero. */
    public static final String PHONE_PATTERN = "^\\+?[1-9]\\d{6,14}$";
    public static final String PASSWORD_PATTERN = "^(?=.*[A-Za-z])(?=.*\\d).{8,72}$";

    private UserDtos() {
    }

    public record RegisterRequest(
            @NotBlank @Email @Pattern(regexp = EMAIL_PATTERN, message = "must be a valid email address")
            @Size(max = 254) String email,
            @NotNull @Pattern(regexp = PASSWORD_PATTERN,
                    message = "must be 8-72 characters and contain a letter and a digit") String password,
            @NotBlank @Size(max = 80) String firstName,
            @NotBlank @Size(max = 80) String lastName,
            @Pattern(regexp = PHONE_PATTERN, message = "must be a valid phone number such as +15551234567")
            String phone) {

        @Override
        public String toString() {
            return "RegisterRequest[redacted]";
        }
    }

    public record LoginRequest(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 72) String password) {

        @Override
        public String toString() {
            return "LoginRequest[redacted]";
        }
    }

    public record TokenResponse(String accessToken, String tokenType, long expiresIn, UserResponse user) {
    }

    public record UpdateProfileRequest(
            @NotBlank @Size(max = 80) String firstName,
            @NotBlank @Size(max = 80) String lastName,
            @Pattern(regexp = PHONE_PATTERN, message = "must be a valid phone number such as +15551234567")
            String phone) {
    }

    public record UpdateStatusRequest(@NotNull AccountStatus status) {
    }

    public record UpdateRolesRequest(@NotEmpty Set<@NotNull Role> roles) {
    }

    public record UserResponse(UUID id, String email, String firstName, String lastName, String phone,
            AccountStatus status, List<Role> roles, Instant createdAt) {

        public static UserResponse from(User user) {
            return new UserResponse(user.getId(), user.getEmail(), user.getFirstName(), user.getLastName(),
                    user.getPhone(), user.getStatus(), user.getRoles().stream().sorted().toList(),
                    user.getCreatedAt());
        }
    }

    public record AddressRequest(
            @NotBlank @Size(max = 40) String label,
            @NotBlank @Size(max = 160) String recipient,
            @NotBlank @Size(max = 160) String line1,
            @Size(max = 160) String line2,
            @NotBlank @Size(max = 80) String city,
            @Size(max = 80) String state,
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9 -]{3,20}$", message = "must be a valid postal code")
            String postalCode,
            @NotNull @Pattern(regexp = "^[A-Z]{2}$", message = "must be a two-letter country code") String country,
            @Pattern(regexp = PHONE_PATTERN, message = "must be a valid phone number such as +15551234567")
            String phone,
            boolean defaultAddress) {

        public Address.Details toDetails() {
            return new Address.Details(label, recipient, line1, line2, city, state, postalCode, country, phone);
        }
    }

    public record AddressResponse(UUID id, String label, String recipient, String line1, String line2,
            String city, String state, String postalCode, String country, String phone, boolean defaultAddress) {

        public static AddressResponse from(Address a) {
            return new AddressResponse(a.getId(), a.getLabel(), a.getRecipient(), a.getLine1(), a.getLine2(),
                    a.getCity(), a.getState(), a.getPostalCode(), a.getCountry(), a.getPhone(),
                    a.isDefaultAddress());
        }
    }

    public record PreferencesRequest(
            @NotNull @Pattern(regexp = "^[a-z]{2}(-[A-Z]{2})?$") String language,
            @NotNull @Pattern(regexp = "^[A-Z]{3}$") String currency,
            boolean marketingEmails) {
    }

    public record PreferencesResponse(String language, String currency, boolean marketingEmails) {

        public static PreferencesResponse from(UserPreferences p) {
            return new PreferencesResponse(p.getLanguage(), p.getCurrency(), p.isMarketingEmails());
        }
    }

    public record AuditLogResponse(String action, String detail, UUID actorId, Instant createdAt) {
    }
}
