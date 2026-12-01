package com.ecommerce.product.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.Predicate;

final class Slugs {

    private Slugs() {
    }

    static String of(String name) {
        String ascii = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String slug = ascii.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-+)|(-+$)", "");
        return slug.isEmpty() ? "item" : slug;
    }

    static String unique(String name, Predicate<String> taken) {
        String base = of(name);
        String candidate = base;
        for (int suffix = 2; taken.test(candidate); suffix++) {
            candidate = base + "-" + suffix;
        }
        return candidate;
    }
}
