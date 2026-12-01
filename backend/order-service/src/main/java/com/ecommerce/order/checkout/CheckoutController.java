package com.ecommerce.order.checkout;

import com.ecommerce.order.ordering.OrderViews.OrderView;
import com.ecommerce.platform.security.CurrentUser;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/checkout")
public class CheckoutController {

    private final CheckoutService checkout;

    public CheckoutController(CheckoutService checkout) {
        this.checkout = checkout;
    }

    /**
     * 201 for a new order. A repeat with the same {@code Idempotency-Key} returns 200 with the
     * original order and {@code Idempotent-Replayed: true}.
     */
    @PostMapping
    ResponseEntity<OrderView> checkout(JwtAuthenticationToken auth,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CheckoutRequest request) {
        CheckoutService.Result result =
                checkout.checkout(CurrentUser.from(auth).id(), idempotencyKey, request);
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .location(URI.create("/api/v1/orders/" + result.order().id()))
                .header("Idempotent-Replayed", Boolean.toString(result.replayed()))
                .body(result.order());
    }
}
