package com.flyfish.aicenter.provider;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ModelProviderRepository extends JpaRepository<ModelProviderEntity, String> {

    Optional<ModelProviderEntity> findByNameIgnoreCase(String name);

    Page<ModelProviderEntity> findByNameContainingIgnoreCaseOrBaseUrlContainingIgnoreCaseOrModelNameContainingIgnoreCase(
            String name, String baseUrl, String modelName, Pageable pageable);

    long countByEnabled(int enabled);
}
