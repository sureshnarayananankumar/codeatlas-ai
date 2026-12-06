package com.codeatlas.engine.cost;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Looks up prices by provider/model (exact, then longest prefix match) and computes request cost. */
public final class CostEstimator {

    private final Map<String, ModelPrice> prices = new ConcurrentHashMap<>();

    public void put(ModelPrice p) {
        prices.put(key(p.provider(), p.model()), p);
    }

    public Map<String, ModelPrice> all() {
        return Map.copyOf(prices);
    }

    public ModelPrice find(String provider, String model) {
        ModelPrice exact = prices.get(key(provider, model));
        if (exact != null) return exact;
        ModelPrice best = null;
        String m = model == null ? "" : model.toLowerCase(Locale.ROOT);
        for (ModelPrice p : prices.values()) {
            if (p.provider().equalsIgnoreCase(provider) && m.startsWith(p.model().toLowerCase(Locale.ROOT))
                    && (best == null || p.model().length() > best.model().length())) {
                best = p;
            }
        }
        return best;
    }

    /** @return cost in USD, or 0 when the model is unpriced (e.g. local Ollama). */
    public double estimate(String provider, String model, long inputTokens, long outputTokens) {
        ModelPrice p = find(provider, model);
        return p == null ? 0 : p.cost(inputTokens, outputTokens);
    }

    private static String key(String provider, String model) {
        return (provider + "/" + model).toLowerCase(Locale.ROOT);
    }
}
