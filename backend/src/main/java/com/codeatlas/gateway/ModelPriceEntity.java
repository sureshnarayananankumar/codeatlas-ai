package com.codeatlas.gateway;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "model_prices")
public class ModelPriceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private String provider;
    private String model;
    private BigDecimal inputPerMillion;
    private BigDecimal outputPerMillion;
    private String source;
    private Instant updatedAt = Instant.now();

    protected ModelPriceEntity() {
    }

    public UUID getId() {
        return id;
    }

    public String getProvider() {
        return provider;
    }

    public ModelPriceEntity setProvider(String provider) {
        this.provider = provider;
        return this;
    }

    public String getModel() {
        return model;
    }

    public ModelPriceEntity setModel(String model) {
        this.model = model;
        return this;
    }

    public BigDecimal getInputPerMillion() {
        return inputPerMillion;
    }

    public ModelPriceEntity setInputPerMillion(BigDecimal inputPerMillion) {
        this.inputPerMillion = inputPerMillion;
        return this;
    }

    public BigDecimal getOutputPerMillion() {
        return outputPerMillion;
    }

    public ModelPriceEntity setOutputPerMillion(BigDecimal outputPerMillion) {
        this.outputPerMillion = outputPerMillion;
        return this;
    }

    public String getSource() {
        return source;
    }

    public ModelPriceEntity setSource(String source) {
        this.source = source;
        return this;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public ModelPriceEntity setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
        return this;
    }

    /** Factory for new instances. */
    public static ModelPriceEntity create() {
        return new ModelPriceEntity();
    }
}
