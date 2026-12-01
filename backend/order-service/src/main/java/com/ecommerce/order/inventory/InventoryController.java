package com.ecommerce.order.inventory;

import com.ecommerce.platform.web.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.time.Instant;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/inventory")
public class InventoryController {

    static final int MAX_QUANTITY = 1_000_000;

    public record CreateInventoryRequest(
            @NotBlank @Pattern(regexp = "^[A-Z0-9][A-Z0-9-]{2,63}$", message = "must be a valid SKU") String sku,
            @NotNull @Min(0) @Max(MAX_QUANTITY) Integer quantity) {
    }

    public record UpdateInventoryRequest(@NotNull @Min(0) @Max(MAX_QUANTITY) Integer quantityOnHand) {
    }

    public record InventoryResponse(String sku, int quantityOnHand, int quantityReserved, int available,
            Instant updatedAt) {

        static InventoryResponse from(StockLevel s) {
            return new InventoryResponse(s.sku(), s.quantityOnHand(), s.quantityReserved(), s.available(),
                    s.updatedAt());
        }
    }

    private final InventoryService inventory;

    public InventoryController(InventoryService inventory) {
        this.inventory = inventory;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    PageResponse<InventoryResponse> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        PageResponse<StockLevel> result = inventory.list(page, size);
        return new PageResponse<>(result.items().stream().map(InventoryResponse::from).toList(), result.page(),
                result.size(), result.totalElements(), result.totalPages());
    }

    @GetMapping("/{sku}")
    InventoryResponse get(@PathVariable String sku) {
        return InventoryResponse.from(inventory.get(sku));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    ResponseEntity<InventoryResponse> create(@Valid @RequestBody CreateInventoryRequest request) {
        InventoryResponse created = InventoryResponse.from(inventory.create(request.sku(), request.quantity()));
        return ResponseEntity.created(URI.create("/api/v1/inventory/" + created.sku())).body(created);
    }

    @PutMapping("/{sku}")
    @PreAuthorize("hasRole('ADMIN')")
    InventoryResponse update(@PathVariable String sku, @Valid @RequestBody UpdateInventoryRequest request) {
        return InventoryResponse.from(inventory.setOnHand(sku, request.quantityOnHand()));
    }
}
