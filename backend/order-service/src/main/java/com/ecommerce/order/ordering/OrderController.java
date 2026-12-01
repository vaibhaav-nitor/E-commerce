package com.ecommerce.order.ordering;

import com.ecommerce.order.ordering.OrderViews.OrderStats;
import com.ecommerce.order.ordering.OrderViews.OrderView;
import com.ecommerce.platform.security.CurrentUser;
import com.ecommerce.platform.web.PageResponse;
import com.ecommerce.platform.web.Paging;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    public record CancelRequest(@Size(max = 200) String reason) {
    }

    public record StatusRequest(@NotNull OrderStatus status, @Size(max = 200) String reason) {
    }

    private final OrderService orders;

    public OrderController(OrderService orders) {
        this.orders = orders;
    }

    /** Returns the caller's orders. Administrators may pass {@code all=true} to see everyone's. */
    @GetMapping
    PageResponse<OrderView> list(JwtAuthenticationToken auth,
            @RequestParam(defaultValue = "false") boolean all,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        CurrentUser caller = CurrentUser.from(auth);
        if (all && !caller.admin()) {
            throw new org.springframework.security.access.AccessDeniedException("Administrator role required");
        }
        return orders.search(all ? null : caller.id(), status, Paging.of(page, size, sort,
                Map.of("createdAt", "createdAt", "total", "total"), Sort.by(Sort.Direction.DESC, "createdAt")));
    }

    @GetMapping("/stats")
    @PreAuthorize("hasRole('ADMIN')")
    OrderStats stats() {
        return orders.stats();
    }

    @GetMapping("/{id}")
    OrderView get(JwtAuthenticationToken auth, @PathVariable UUID id) {
        return orders.get(id, CurrentUser.from(auth));
    }

    @PostMapping("/{id}/cancel")
    OrderView cancel(JwtAuthenticationToken auth, @PathVariable UUID id,
            @Valid @RequestBody(required = false) CancelRequest request) {
        return orders.cancel(id, CurrentUser.from(auth), request == null ? null : request.reason());
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    OrderView advance(JwtAuthenticationToken auth, @PathVariable UUID id,
            @Valid @RequestBody StatusRequest request) {
        return orders.advance(id, request.status(), request.reason(), CurrentUser.from(auth));
    }
}
