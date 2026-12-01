package com.ecommerce.order.catalog;

import com.ecommerce.order.config.OrderServiceProperties;
import com.ecommerce.platform.web.ApiException;
import com.ecommerce.platform.web.CorrelationContext;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** The only synchronous call between services. */
@Component
public class ProductCatalogClient {

    private static final Logger log = LoggerFactory.getLogger(ProductCatalogClient.class);
    private static final int ATTEMPTS = 2;

    public record CatalogItem(UUID productId, String productName, String sku, String variantName, BigDecimal price,
            String currency, boolean purchasable, String imageUrl) {

        /** The name stored on cart and order lines. */
        public String displayName() {
            return "Standard".equals(variantName) ? productName : productName + " (" + variantName + ")";
        }
    }

    private final RestClient client;

    public ProductCatalogClient(RestClient.Builder builder, OrderServiceProperties properties) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.productConnectTimeout())
                .build());
        factory.setReadTimeout(properties.productReadTimeout());
        this.client = builder.baseUrl(properties.productServiceUrl().toString()).requestFactory(factory).build();
    }

    /**
     * @return empty when the SKU does not exist
     * @throws ApiException 503 when product-service cannot answer
     */
    public Optional<CatalogItem> findBySku(String sku) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Remote calls are not allowed inside a database transaction");
        }
        RestClientException lastFailure = null;
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            try {
                return Optional.ofNullable(client.get()
                        .uri("/api/v1/products/sku/{sku}", sku)
                        .header(CorrelationContext.HEADER, CorrelationContext.currentOrNew().toString())
                        .retrieve()
                        .body(CatalogItem.class));
            } catch (HttpClientErrorException.NotFound notFound) {
                return Optional.empty();
            } catch (RestClientException ex) {
                lastFailure = ex;
                log.warn("Product lookup attempt {}/{} for {} failed: {}", attempt, ATTEMPTS, sku, ex.getMessage());
            }
        }
        log.error("Product service is unavailable", lastFailure);
        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PRODUCT_SERVICE_UNAVAILABLE",
                "The product catalogue is temporarily unavailable; please retry");
    }
}
