package com.ecommerce.user.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.ecommerce.user.api.UserDtos.RegisterRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class UserValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void start() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void stop() {
        factory.close();
    }

    @ParameterizedTest(name = "{0} / {1} / {2} -> invalid field: {3}")
    @CsvSource(nullValues = "-", value = {
        "good@example.com,  Passw0rdx, +15551234567, -",
        "good@example.com,  Passw0rdx, -,            -",
        "no-at-sign,        Passw0rdx, -,            email",
        "user@localhost,    Passw0rdx, -,            email",
        "good@example.com,  short1,    -,            password",
        "good@example.com,  onlyletters, -,          password",
        "good@example.com,  Passw0rdx, 12ab,         phone",
        "good@example.com,  Passw0rdx, 0123456789,   phone"
    })
    void validatesRegistration(String email, String password, String phone, String invalidField) {
        Set<String> invalid = validator.validate(new RegisterRequest(email, password, "A", "B", phone)).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());

        if (invalidField == null) {
            assertThat(invalid).isEmpty();
        } else {
            assertThat(invalid).containsExactly(invalidField);
        }
    }
}
