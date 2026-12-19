package com.flyfish.aicenter.persona;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PersonaRepository extends JpaRepository<PersonaEntity, String> {

    Optional<PersonaEntity> findByNameIgnoreCase(String name);

    Page<PersonaEntity> findByNameContainingIgnoreCaseOrTitleContainingIgnoreCaseOrTagsContainingIgnoreCase(
            String name, String title, String tags, Pageable pageable);

    long countByEnabled(int enabled);
}
