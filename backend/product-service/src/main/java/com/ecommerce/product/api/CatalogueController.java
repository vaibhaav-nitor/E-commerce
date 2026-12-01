package com.ecommerce.product.api;

import com.ecommerce.product.api.ProductDtos.BrandRequest;
import com.ecommerce.product.api.ProductDtos.BrandResponse;
import com.ecommerce.product.api.ProductDtos.CategoryRequest;
import com.ecommerce.product.api.ProductDtos.CategoryResponse;
import com.ecommerce.product.service.CatalogueService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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
@RequestMapping("/api/v1")
public class CatalogueController {

    private final CatalogueService catalogue;

    public CatalogueController(CatalogueService catalogue) {
        this.catalogue = catalogue;
    }

    @GetMapping("/categories")
    List<CategoryResponse> categories() {
        return catalogue.listCategories();
    }

    @PostMapping("/categories")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    CategoryResponse createCategory(@Valid @RequestBody CategoryRequest request) {
        return catalogue.createCategory(request);
    }

    @PutMapping("/categories/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    CategoryResponse updateCategory(@PathVariable UUID id, @Valid @RequestBody CategoryRequest request) {
        return catalogue.updateCategory(id, request);
    }

    @DeleteMapping("/categories/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteCategory(@PathVariable UUID id) {
        catalogue.deleteCategory(id);
    }

    @GetMapping("/brands")
    List<BrandResponse> brands() {
        return catalogue.listBrands();
    }

    @PostMapping("/brands")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    BrandResponse createBrand(@Valid @RequestBody BrandRequest request) {
        return catalogue.createBrand(request);
    }

    @PutMapping("/brands/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    BrandResponse updateBrand(@PathVariable UUID id, @Valid @RequestBody BrandRequest request) {
        return catalogue.updateBrand(id, request);
    }

    @DeleteMapping("/brands/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteBrand(@PathVariable UUID id) {
        catalogue.deleteBrand(id);
    }
}
