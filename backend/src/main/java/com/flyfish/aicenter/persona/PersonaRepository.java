package com.flyfish.aicenter.persona;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PersonaRepository extends JpaRepository<PersonaEntity, String> {

    Optional<PersonaEntity> findByNameIgnoreCase(String name);

    Page<PersonaEntity> findByNameContainingIgnoreCaseOrTitleContainingIgnoreCaseOrTagsContainingIgnoreCase(
            String name, String title, String tags, Pageable pageable);

    long countByEnabled(int enabled);

    long countByWorldviewId(String worldviewId);

    List<PersonaEntity> findByWorldviewIdOrderByUpdatedAtDesc(String worldviewId);

    Optional<PersonaEntity> findByWorldviewIdAndExternalId(String worldviewId, String externalId);

    Optional<PersonaEntity> findByWorldviewIdAndNameIgnoreCase(String worldviewId, String name);
}
