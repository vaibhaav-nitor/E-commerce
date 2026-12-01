package com.ecommerce.product.service;

import com.ecommerce.platform.web.ApiException;
import com.ecommerce.product.api.ProductDtos.BrandRequest;
import com.ecommerce.product.api.ProductDtos.BrandResponse;
import com.ecommerce.product.api.ProductDtos.CategoryRequest;
import com.ecommerce.product.api.ProductDtos.CategoryResponse;
import com.ecommerce.product.config.CacheConfig;
import com.ecommerce.product.domain.Brand;
import com.ecommerce.product.domain.Category;
import com.ecommerce.product.repository.BrandRepository;
import com.ecommerce.product.repository.CategoryRepository;
import com.ecommerce.product.repository.ProductRepository;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Categories and brands. Renames clear cached products because they embed the names. */
@Service
@Transactional
public class CatalogueService {

    private final CategoryRepository categories;
    private final BrandRepository brands;
    private final ProductRepository products;

    public CatalogueService(CategoryRepository categories, BrandRepository brands, ProductRepository products) {
        this.categories = categories;
        this.brands = brands;
        this.products = products;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories() {
        return categories.findAllByOrderByNameAsc().stream().map(CategoryResponse::from).toList();
    }

    public CategoryResponse createCategory(CategoryRequest request) {
        String name = request.name().strip();
        if (categories.existsByNameIgnoreCase(name)) {
            throw ApiException.conflict("DUPLICATE_CATEGORY", "A category with this name already exists");
        }
        requireValidParent(null, request.parentId());
        return CategoryResponse.from(categories.save(Category.create(name,
                Slugs.unique(name, categories::existsBySlug), request.description(), request.parentId())));
    }

    @CacheEvict(cacheNames = CacheConfig.PRODUCTS, allEntries = true)
    public CategoryResponse updateCategory(UUID id, CategoryRequest request) {
        Category category = categories.findById(id).orElseThrow(() -> ApiException.notFound("Category"));
        String name = request.name().strip();
        if (!category.getName().equalsIgnoreCase(name) && categories.existsByNameIgnoreCase(name)) {
            throw ApiException.conflict("DUPLICATE_CATEGORY", "A category with this name already exists");
        }
        requireValidParent(id, request.parentId());
        // The slug is kept stable so that existing links and filters keep working.
        category.update(name, category.getSlug(), request.description(), request.parentId());
        return CategoryResponse.from(category);
    }

    public void deleteCategory(UUID id) {
        Category category = categories.findById(id).orElseThrow(() -> ApiException.notFound("Category"));
        if (products.existsByCategoryId(id) || categories.existsByParentId(id)) {
            throw ApiException.conflict("CATEGORY_IN_USE", "The category still has products or sub-categories");
        }
        categories.delete(category);
    }

    @Transactional(readOnly = true)
    public List<BrandResponse> listBrands() {
        return brands.findAllByOrderByNameAsc().stream().map(BrandResponse::from).toList();
    }

    public BrandResponse createBrand(BrandRequest request) {
        String name = request.name().strip();
        if (brands.existsByNameIgnoreCase(name)) {
            throw ApiException.conflict("DUPLICATE_BRAND", "A brand with this name already exists");
        }
        return BrandResponse.from(brands.save(
                Brand.create(name, Slugs.unique(name, brands::existsBySlug), request.description())));
    }

    @CacheEvict(cacheNames = CacheConfig.PRODUCTS, allEntries = true)
    public BrandResponse updateBrand(UUID id, BrandRequest request) {
        Brand brand = brands.findById(id).orElseThrow(() -> ApiException.notFound("Brand"));
        String name = request.name().strip();
        if (!brand.getName().equalsIgnoreCase(name) && brands.existsByNameIgnoreCase(name)) {
            throw ApiException.conflict("DUPLICATE_BRAND", "A brand with this name already exists");
        }
        brand.update(name, brand.getSlug(), request.description());
        return BrandResponse.from(brand);
    }

    public void deleteBrand(UUID id) {
        Brand brand = brands.findById(id).orElseThrow(() -> ApiException.notFound("Brand"));
        if (products.existsByBrandId(id)) {
            throw ApiException.conflict("BRAND_IN_USE", "The brand still has products");
        }
        brands.delete(brand);
    }

    private void requireValidParent(UUID categoryId, UUID parentId) {
        UUID ancestor = parentId;
        for (int depth = 0; ancestor != null; depth++) {
            if (Objects.equals(ancestor, categoryId) || depth > 10) {
                throw ApiException.unprocessable("INVALID_PARENT", "Category hierarchy would contain a cycle");
            }
            ancestor = categories.findById(ancestor)
                    .orElseThrow(() -> ApiException.unprocessable("UNKNOWN_CATEGORY", "Parent does not exist"))
                    .getParentId();
        }
    }
}
