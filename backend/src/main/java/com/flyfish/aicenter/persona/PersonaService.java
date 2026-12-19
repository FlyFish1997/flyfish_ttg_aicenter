package com.flyfish.aicenter.persona;

import com.flyfish.aicenter.auth.AdminUserEntity;
import com.flyfish.aicenter.common.BizException;
import com.flyfish.aicenter.common.Ids;
import com.flyfish.aicenter.common.PageResult;
import com.flyfish.aicenter.common.Times;
import com.flyfish.aicenter.worldview.WorldviewEntity;
import com.flyfish.aicenter.worldview.WorldviewRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * 人格只读查询。人格由 PRD 推送，AI 中心不提供新增、修改、删除或启停入口。
 */
@Service
public class PersonaService {

    private final PersonaRepository repository;
    private final WorldviewRepository worldviewRepository;

    public PersonaService(PersonaRepository repository, WorldviewRepository worldviewRepository) {
        this.repository = repository;
        this.worldviewRepository = worldviewRepository;
    }

    @Transactional(readOnly = true)
    public PageResult<PersonaDtos.PersonaView> list(String keyword, Integer page, Integer size, String worldviewId,
                                                    boolean superAdmin, String currentUserId) {
        int p = PageResult.normalizedPage(page);
        int s = PageResult.normalizedSize(size);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        String filterWorldview = worldviewId == null ? "" : worldviewId.trim();
        List<PersonaEntity> filtered = repository.findAll(Sort.by(Sort.Direction.DESC, "updatedAt")).stream()
                .filter(e -> superAdmin || ownsWorldview(e.getWorldviewId(), currentUserId))
                .filter(e -> filterWorldview.isEmpty() || filterWorldview.equals(e.getWorldviewId()))
                .filter(e -> kw.isEmpty() || contains(e.getName(), kw) || contains(e.getTitle(), kw)
                        || contains(e.getTags(), kw) || contains(e.getDescription(), kw))
                .toList();
        int from = Math.min(filtered.size(), (p - 1) * s);
        int to = Math.min(filtered.size(), from + s);
        List<PersonaDtos.PersonaView> items = filtered.subList(from, to).stream().map(this::toView).toList();
        return new PageResult<>(items, filtered.size(), p, s);
    }

    @Transactional(readOnly = true)
    public PersonaDtos.PersonaView get(String personaId, boolean superAdmin, String currentUserId) {
        PersonaEntity entity = repository.findById(personaId).orElseThrow(() -> BizException.notFound("人格不存在：" + personaId));
        if (!superAdmin && !ownsWorldview(entity.getWorldviewId(), currentUserId)) {
            throw BizException.notFound("人格不存在：" + personaId);
        }
        return toView(entity);
    }

    /** PRD 推送人格：挂靠其当前管理员名下的世界观；按 aicenter 人格ID或 (worldviewId,externalId) 幂等更新。 */
    @Transactional
    public PersonaDtos.SyncPersonaResult sync(AdminUserEntity current, PersonaDtos.SyncPersonaRequest request) {
        WorldviewEntity worldview = worldviewRepository.findById(request.worldviewId().trim())
                .orElseThrow(() -> BizException.badRequest("所属世界观不存在或尚未同步：" + request.worldviewId()));
        if (!current.getUserId().equals(worldview.getOwnerUserId())) {
            throw BizException.forbidden("无权向其他用户的世界观推送人格");
        }
        String worldviewId = worldview.getWorldviewId();
        String externalId = request.externalId().trim();
        String name = request.name().trim();
        LocalDateTime now = LocalDateTime.now();
        boolean created = false;
        PersonaEntity entity = null;
        if (request.personaId() != null && !request.personaId().isBlank()) {
            entity = repository.findById(request.personaId().trim())
                    .orElseThrow(() -> BizException.notFound("人格不存在：" + request.personaId()));
            if (!ownsWorldview(entity.getWorldviewId(), current.getUserId())) {
                throw BizException.forbidden("无权修改其他用户的人格");
            }
        } else {
            entity = repository.findByWorldviewIdAndExternalId(worldviewId, externalId).orElse(null);
        }
        if (entity == null) {
            entity = new PersonaEntity();
            entity.setPersonaId(Ids.newId());
            entity.setCreatedAt(now);
            created = true;
        }
        String entityId = entity.getPersonaId();
        repository.findByWorldviewIdAndExternalId(worldviewId, externalId)
                .filter(other -> !other.getPersonaId().equals(entityId))
                .ifPresent(other -> { throw BizException.conflict("来源人格ID已被同一世界观下另一条记录使用：" + externalId); });
        repository.findByWorldviewIdAndNameIgnoreCase(worldviewId, name)
                .filter(other -> !other.getPersonaId().equals(entityId))
                .ifPresent(other -> { throw BizException.conflict("同一世界观下已存在同名人格：" + name); });
        entity.setWorldviewId(worldviewId);
        entity.setExternalId(externalId);
        entity.setName(name);
        entity.setTitle(clean(request.title()));
        entity.setDescription(clean(request.description()));
        entity.setSystemPrompt(clean(request.systemPrompt()));
        entity.setTags(normalizeTags(request.tags()));
        entity.setEnabled(request.enabled() == null || request.enabled());
        entity.setUpdatedAt(now);
        PersonaEntity saved = repository.save(entity);
        return new PersonaDtos.SyncPersonaResult(saved.getPersonaId(), saved.getWorldviewId(), saved.getExternalId(),
                created, Times.format(saved.getUpdatedAt()));
    }

    private static String clean(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String normalizeTags(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String joined = Arrays.stream(raw.split("[,，]")).map(String::trim).filter(s -> !s.isEmpty())
                .distinct().collect(Collectors.joining(","));
        return joined.isEmpty() ? null : joined;
    }

    private boolean ownsWorldview(String worldviewId, String currentUserId) {
        return worldviewId != null && worldviewRepository.findById(worldviewId)
                .map(w -> currentUserId.equals(w.getOwnerUserId())).orElse(false);
    }

    private PersonaDtos.PersonaView toView(PersonaEntity e) {
        String worldviewName = e.getWorldviewId() == null ? null
                : worldviewRepository.findById(e.getWorldviewId()).map(WorldviewEntity::getName).orElse(null);
        return new PersonaDtos.PersonaView(e.getPersonaId(), e.getWorldviewId(), worldviewName, e.getName(), e.getTitle(),
                e.getDescription(), e.getSystemPrompt(), e.getTags(), e.isEnabled(),
                Times.format(e.getCreatedAt()), Times.format(e.getUpdatedAt()));
    }

    private static boolean contains(String value, String kw) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(kw);
    }
}
