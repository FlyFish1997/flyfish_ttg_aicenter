package com.flyfish.aicenter.worldview;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface WorldviewRepository extends JpaRepository<WorldviewEntity, String> {

    Optional<WorldviewEntity> findByOwnerUserIdAndExternalId(String ownerUserId, String externalId);
}
