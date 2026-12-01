package com.ecommerce.user.api;

import com.ecommerce.platform.security.CurrentUser;
import com.ecommerce.user.api.UserDtos.AddressRequest;
import com.ecommerce.user.api.UserDtos.AddressResponse;
import com.ecommerce.user.service.AddressService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me/addresses")
public class AddressController {

    private final AddressService addresses;

    public AddressController(AddressService addresses) {
        this.addresses = addresses;
    }

    @GetMapping
    List<AddressResponse> list(JwtAuthenticationToken auth) {
        return addresses.list(CurrentUser.from(auth).id()).stream().map(AddressResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    AddressResponse add(JwtAuthenticationToken auth, @Valid @RequestBody AddressRequest request) {
        return AddressResponse.from(addresses.add(CurrentUser.from(auth).id(), request));
    }

    @PutMapping("/{id}")
    AddressResponse update(JwtAuthenticationToken auth, @PathVariable UUID id,
            @Valid @RequestBody AddressRequest request) {
        return AddressResponse.from(addresses.update(CurrentUser.from(auth).id(), id, request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(JwtAuthenticationToken auth, @PathVariable UUID id) {
        addresses.delete(CurrentUser.from(auth).id(), id);
    }
}
