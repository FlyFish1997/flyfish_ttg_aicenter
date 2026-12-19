package com.flyfish.aicenter.persona;

import com.flyfish.aicenter.common.BizException;
import com.flyfish.aicenter.common.Ids;
import com.flyfish.aicenter.common.PageResult;
import com.flyfish.aicenter.common.Times;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 人格库增删改查。本批不涉及记忆、世界观或模型调用。
 */
@Service
public class PersonaService {

    private final PersonaRepository repository;

    public PersonaService(PersonaRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public PageResult<PersonaDtos.PersonaView> list(String keyword, Integer page, Integer size) {
        int p = PageResult.normalizedPage(page);
        int s = PageResult.normalizedSize(size);
        Pageable pageable = PageRequest.of(p - 1, s, Sort.by(Sort.Direction.DESC, "updatedAt"));
        String kw = keyword == null ? "" : keyword.trim();
        Page<PersonaEntity> result = kw.isEmpty()
                ? repository.findAll(pageable)
                : repository.findByNameContainingIgnoreCaseOrTitleContainingIgnoreCaseOrTagsContainingIgnoreCase(
                        kw, kw, kw, pageable);
        List<PersonaDtos.PersonaView> items = result.getContent().stream().map(PersonaService::toView).toList();
        return new PageResult<>(items, result.getTotalElements(), p, s);
    }

    @Transactional(readOnly = true)
    public PersonaDtos.PersonaView get(String personaId) {
        return toView(require(personaId));
    }

    @Transactional
    public PersonaDtos.PersonaView create(PersonaDtos.PersonaRequest request) {
        String name = request.name().trim();
        if (repository.findByNameIgnoreCase(name).isPresent()) {
            throw BizException.conflict("人格名称已存在：" + name);
        }
        LocalDateTime now = LocalDateTime.now();
        PersonaEntity entity = new PersonaEntity();
        entity.setPersonaId(Ids.newId());
        apply(entity, request);
        entity.setEnabled(request.enabled() == null || request.enabled());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return toView(repository.save(entity));
    }

    @Transactional
    public PersonaDtos.PersonaView update(String personaId, PersonaDtos.PersonaRequest request) {
        PersonaEntity entity = require(personaId);
        String name = request.name().trim();
        repository.findByNameIgnoreCase(name).ifPresent(other -> {
            if (!other.getPersonaId().equals(personaId)) {
                throw BizException.conflict("人格名称已存在：" + name);
            }
        });
        apply(entity, request);
        if (request.enabled() != null) {
            entity.setEnabled(request.enabled());
        }
        entity.setUpdatedAt(LocalDateTime.now());
        return toView(repository.save(entity));
    }

    @Transactional
    public void delete(String personaId) {
        repository.delete(require(personaId));
    }

    private void apply(PersonaEntity entity, PersonaDtos.PersonaRequest request) {
        entity.setName(request.name().trim());
        entity.setTitle(clean(request.title()));
        entity.setDescription(clean(request.description()));
        entity.setSystemPrompt(clean(request.systemPrompt()));
        entity.setTags(normalizeTags(request.tags()));
    }

    private PersonaEntity require(String personaId) {
        return repository.findById(personaId)
                .orElseThrow(() -> BizException.notFound("人格不存在：" + personaId));
    }

    private static PersonaDtos.PersonaView toView(PersonaEntity e) {
        return new PersonaDtos.PersonaView(e.getPersonaId(), e.getName(), e.getTitle(), e.getDescription(),
                e.getSystemPrompt(), e.getTags(), e.isEnabled(),
                Times.format(e.getCreatedAt()), Times.format(e.getUpdatedAt()));
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** 英文逗号分隔；去空项、去首尾空白、去重保序。 */
    private static String normalizeTags(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String joined = Arrays.stream(raw.split("[,，]"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .collect(Collectors.joining(","));
        return joined.isEmpty() ? null : joined;
    }
}
