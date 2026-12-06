package com.codeatlas.gateway;

import com.codeatlas.engine.cost.CostEstimator;
import com.codeatlas.engine.cost.ModelPrice;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Model prices (USD per 1M tokens) used for cost estimation. Seeded only with prices verified from the vendor's
 * public pricing page on the date in {@code source}; administrators maintain the rest. Unpriced models cost 0
 * and are flagged as "unpriced" in analytics rather than guessed.
 */
@Service
public class PricingService {

    private static final String GEMINI_SOURCE = "https://ai.google.dev/gemini-api/docs/pricing (paid tier, checked 2026-12-06)";

    private final ModelPriceEntityRepository repo;
    private volatile CostEstimator estimator = new CostEstimator();

    public PricingService(ModelPriceEntityRepository repo) {
        this.repo = repo;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void seedAndLoad() {
        seed("gemini", "gemini-3.5-flash-lite", "0.30", "2.50", GEMINI_SOURCE);
        seed("gemini", "gemini-embedding-001", "0.15", "0", GEMINI_SOURCE);
        reload();
    }

    private void seed(String provider, String model, String in, String out, String source) {
        if (repo.findByProviderAndModel(provider, model).isEmpty()) {
            repo.save(ModelPriceEntity.create().setProvider(provider).setModel(model)
                    .setInputPerMillion(new BigDecimal(in)).setOutputPerMillion(new BigDecimal(out)).setSource(source));
        }
    }

    public void reload() {
        CostEstimator e = new CostEstimator();
        for (ModelPriceEntity p : repo.findAll()) {
            e.put(new ModelPrice(p.getProvider(), p.getModel(), p.getInputPerMillion().doubleValue(), p.getOutputPerMillion().doubleValue()));
        }
        estimator = e;
    }

    public double cost(String provider, String model, long in, long out) {
        return estimator.estimate(provider, model, in, out);
    }

    public boolean priced(String provider, String model) {
        return estimator.find(provider, model) != null;
    }

    public List<Map<String, Object>> list() {
        return repo.findAll().stream().map(p -> Map.<String, Object>of("id", p.getId().toString(), "provider", p.getProvider(), "model", p.getModel(),
                "inputPerMillion", p.getInputPerMillion(), "outputPerMillion", p.getOutputPerMillion(),
                "source", p.getSource() == null ? "" : p.getSource(), "updatedAt", p.getUpdatedAt().toString())).toList();
    }

    public void upsert(String provider, String model, BigDecimal in, BigDecimal out, String source) {
        ModelPriceEntity p = repo.findByProviderAndModel(provider, model)
                .orElseGet(() -> ModelPriceEntity.create().setProvider(provider).setModel(model));
        repo.save(p.setInputPerMillion(in).setOutputPerMillion(out).setSource(source).setUpdatedAt(Instant.now()));
        reload();
    }
}
