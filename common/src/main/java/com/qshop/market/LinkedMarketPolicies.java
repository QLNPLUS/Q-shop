package com.qshop.market;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.qshop.shop.DynamicPricing;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** The one authoritative set of world market policies, independent of individual offers. */
public final class LinkedMarketPolicies {
    public record Policy(String key, DynamicPricing pricing) {}
    public record Loaded(Map<String, Policy> markets, Map<String, String> problems) {
        public Loaded {
            markets = Map.copyOf(markets);
            problems = Map.copyOf(problems);
        }
    }

    private LinkedMarketPolicies() {}

    public static Loaded read(Path path) throws IOException {
        if (!Files.isRegularFile(path)) return new Loaded(Map.of(), Map.of());
        if (Files.size(path) > 1_048_576) throw new IllegalArgumentException("markets.json exceeds 1 MiB");
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return parse(JsonParser.parseReader(reader).getAsJsonObject());
        }
    }

    public static Loaded parse(JsonObject root) {
        if (number(root, "schemaVersion", 1, 1, 1) != 1) throw new IllegalArgumentException("unsupported schemaVersion");
        var groups = root.getAsJsonObject("markets");
        if (groups == null || groups.size() > MarketLinkRules.MAX_MARKETS) {
            throw new IllegalArgumentException("markets must be an object with at most " + MarketLinkRules.MAX_MARKETS + " groups");
        }
        Map<String, Policy> valid = new LinkedHashMap<>();
        Map<String, String> bad = new LinkedHashMap<>();
        for (var group : groups.entrySet()) {
            String id = group.getKey();
            try {
                if (!MarketLinkRules.validId(id)) throw new IllegalArgumentException("invalid market ID");
                valid.put(id, policy(group.getValue().getAsJsonObject()));
            } catch (RuntimeException badPolicy) {
                bad.put(id, badPolicy.getMessage() == null ? "invalid policy" : badPolicy.getMessage());
            }
        }
        return new Loaded(valid, bad);
    }

    private static Policy policy(JsonObject flags) {
        DynamicPricing p = new DynamicPricing();
        p.enabled = true;
        p.mode = DynamicPricing.CurveMode.RANDOM;
        p.randomV2 = true;
        p.scope = DynamicPricing.Scope.GLOBAL;
        p.direction = DynamicPricing.Direction.AUTO;
        if (flags.has("randomInterval")) {
            if (!flags.get("randomInterval").isJsonPrimitive() || !flags.getAsJsonPrimitive("randomInterval").isString()) {
                throw new IllegalArgumentException("randomInterval must be a string");
            }
            p.randomInterval = DynamicPricing.RandomInterval.valueOf(flags.get("randomInterval").getAsString());
        }
        p.stepVolume = number(flags, "stepVolume", p.stepVolume, 1, 1_000_000_000L);
        p.stepPercent = scalar(flags, "stepPercent", p.stepPercent, 0, 200);
        p.minMultiplier = scalar(flags, "minMultiplier", p.minMultiplier, 0.0001, 1);
        p.maxMultiplier = scalar(flags, "maxMultiplier", p.maxMultiplier, 1, 100);
        p.randomVolumeImpactPercent = scalar(flags, "randomVolumeImpactPercent", p.randomVolumeImpactPercent, 0, 100);
        p.referenceUnits = number(flags, "referenceUnits", p.referenceUnits, 1, 1_000_000_000L);
        p.maxPeriods = (int)number(flags, "maxPeriods", p.maxPeriods, 0, 64);
        p.maxImpactPercent = scalar(flags, "maxImpactPercent", p.maxImpactPercent, 0, 99.99);
        p.idleGrace = (int)number(flags, "idleGrace", p.idleGrace, 0, 1_000_000);
        p.idleGainPercent = scalar(flags, "idleGainPercent", p.idleGainPercent, 0, 100);
        p.idleCapPercent = scalar(flags, "idleCapPercent", p.idleCapPercent, 0, 100);
        p.periodCapPercent = scalar(flags, "periodCapPercent", p.periodCapPercent, 0, 99.99);
        p.totalCapPercent = scalar(flags, "totalCapPercent", p.totalCapPercent, 0, 99.99);
        p.sanitize();
        // Canonical identity of the applied values, independent of JSON key order and omitted defaults.
        String key = p.randomInterval + "|" + p.stepVolume + "|" + p.stepPercent + "|" + p.minMultiplier + "|"
                + p.maxMultiplier + "|" + p.randomVolumeImpactPercent + "|" + p.marketParams();
        return new Policy(key, p);
    }

    private static long number(JsonObject o, String key, long fallback, long min, long max) {
        var elem = o.get(key);
        if (elem == null) return fallback;
        requireNumber(elem, key);
        try {
            long n = elem.getAsBigDecimal().longValueExact();
            if (n >= min && n <= max) return n;
        } catch (ArithmeticException ignored) {
        }
        throw new IllegalArgumentException(key + " must be an integer in [" + min + ", " + max + "]");
    }

    private static double scalar(JsonObject o, String key, double fallback, double min, double max) {
        var elem = o.get(key);
        if (elem == null) return fallback;
        requireNumber(elem, key);
        double n = elem.getAsDouble();
        if (Double.isFinite(n) && n >= min && n <= max) return n;
        throw new IllegalArgumentException(key + " must be in [" + min + ", " + max + "]");
    }

    private static void requireNumber(JsonElement value, String key) {
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(key + " must be numeric");
        }
    }
}
