package com.ecommerce.order.cart;

import com.ecommerce.order.cart.CartService.CartView;
import com.ecommerce.platform.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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

/** A caller can only ever reach their own cart: the owner comes from the token. */
@RestController
@RequestMapping("/api/v1/cart")
public class CartController {

    public record AddItemRequest(
            @NotBlank @Pattern(regexp = "^[A-Z0-9][A-Z0-9-]{2,63}$", message = "must be a valid SKU") String sku,
            @NotNull @Min(1) @Max(Cart.MAX_QUANTITY_PER_LINE) Integer quantity) {
    }

    public record UpdateItemRequest(@NotNull @Min(1) @Max(Cart.MAX_QUANTITY_PER_LINE) Integer quantity) {
    }

    private final CartService carts;

    public CartController(CartService carts) {
        this.carts = carts;
    }

    @GetMapping
    CartView view(JwtAuthenticationToken auth) {
        return carts.view(CurrentUser.from(auth).id());
    }

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.CREATED)
    CartView add(JwtAuthenticationToken auth, @Valid @RequestBody AddItemRequest request) {
        return carts.addItem(CurrentUser.from(auth).id(), request.sku(), request.quantity());
    }

    @PutMapping("/items/{id}")
    CartView update(JwtAuthenticationToken auth, @PathVariable UUID id,
            @Valid @RequestBody UpdateItemRequest request) {
        return carts.updateItem(CurrentUser.from(auth).id(), id, request.quantity());
    }

    @DeleteMapping("/items/{id}")
    CartView remove(JwtAuthenticationToken auth, @PathVariable UUID id) {
        return carts.removeItem(CurrentUser.from(auth).id(), id);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clear(JwtAuthenticationToken auth) {
        carts.clear(CurrentUser.from(auth).id());
    }
}
