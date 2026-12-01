package com.ecommerce.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/** A real HTTP stand-in for product-service, so timeouts and status codes behave truthfully. */
final class StubProductService {

    private record Item(UUID productId, String productName, String sku, String variantName, BigDecimal price,
            String currency, boolean purchasable, String imageUrl) {
    }

    private final Map<String, Item> items = new ConcurrentHashMap<>();
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpServer server;
    private volatile boolean down;

    StubProductService() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        server.createContext("/api/v1/products/sku/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            Item item = items.get(path.substring(path.lastIndexOf('/') + 1));
            int status = down ? 500 : item == null ? 404 : 200;
            byte[] body = status == 200 ? mapper.writeValueAsBytes(item) : "{}".getBytes();
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.setExecutor(Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "stub-product-service");
            thread.setDaemon(true);
            return thread;
        }));
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    void put(String sku, String price, boolean purchasable) {
        items.put(sku, new Item(UUID.randomUUID(), "Product " + sku, sku, "Standard", new BigDecimal(price), "USD",
                purchasable, "/images/products/toys.svg"));
    }

    void setDown(boolean value) {
        down = value;
    }
}
