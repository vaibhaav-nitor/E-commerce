package com.ecommerce.product.api;

import com.ecommerce.platform.web.ApiException;
import com.ecommerce.platform.web.PageResponse;
import com.ecommerce.platform.web.Paging;
import com.ecommerce.product.api.ProductDtos.ProductRequest;
import com.ecommerce.product.api.ProductDtos.ProductResponse;
import com.ecommerce.product.api.ProductDtos.ProductSummary;
import com.ecommerce.product.api.ProductDtos.SkuResponse;
import com.ecommerce.product.domain.ProductStatus;
import com.ecommerce.product.repository.ProductSpecifications;
import com.ecommerce.product.service.ProductCommandService;
import com.ecommerce.product.service.ProductQueryService;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.net.URI;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/products")
public class ProductController {

    private static final Map<String, String> SORT_KEYS =
            Map.of("name", "name", "price", "minPrice", "createdAt", "createdAt");

    private final ProductQueryService queries;
    private final ProductCommandService commands;

    public ProductController(ProductQueryService queries, ProductCommandService commands) {
        this.queries = queries;
        this.commands = commands;
    }

    @GetMapping
    PageResponse<ProductSummary> list(Authentication auth,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) ProductStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        // Only administrators may look beyond published products; null means any status.
        ProductStatus visible = isAdmin(auth) ? status : ProductStatus.PUBLISHED;
        return queries.search(new ProductSpecifications.Filter(q, category, brand, minPrice, maxPrice, visible),
                Paging.of(page, size, sort, SORT_KEYS, Sort.by(Sort.Direction.DESC, "createdAt")));
    }

    @GetMapping("/search")
    PageResponse<ProductSummary> search(Authentication auth,
            @RequestParam String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        if (q.isBlank() || q.length() > 100) {
            throw ApiException.badRequest("INVALID_PARAMETER", "q must contain 1 to 100 characters");
        }
        return list(auth, q, category, brand, minPrice, maxPrice, null, page, size, sort);
    }

    @GetMapping("/sku/{sku}")
    SkuResponse bySku(@PathVariable String sku) {
        return queries.findBySku(sku);
    }

    @GetMapping("/{id}")
    ProductResponse byId(Authentication auth, @PathVariable UUID id) {
        ProductResponse product = queries.findById(id);
        if (product.status() != ProductStatus.PUBLISHED && !isAdmin(auth)) {
            throw ApiException.notFound("Product");
        }
        return product;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    ResponseEntity<ProductResponse> create(@Valid @RequestBody ProductRequest request) {
        ProductResponse created = commands.create(request);
        return ResponseEntity.created(URI.create("/api/v1/products/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    ProductResponse update(@PathVariable UUID id, @Valid @RequestBody ProductRequest request) {
        return commands.update(id, request);
    }

    @PatchMapping("/{id}/publish")
    @PreAuthorize("hasRole('ADMIN')")
    ProductResponse publish(@PathVariable UUID id) {
        return commands.publish(id);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void archive(@PathVariable UUID id) {
        commands.archive(id);
    }

    private static boolean isAdmin(Authentication auth) {
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
    }
}
