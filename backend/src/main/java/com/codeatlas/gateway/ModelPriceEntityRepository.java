package com.codeatlas.gateway;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ModelPriceEntityRepository extends JpaRepository<ModelPriceEntity, UUID> {

    Optional<ModelPriceEntity> findByProviderAndModel(String provider, String model);
}
