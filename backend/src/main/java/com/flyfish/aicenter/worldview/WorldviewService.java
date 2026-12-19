package com.flyfish.aicenter.worldview;

import com.flyfish.aicenter.auth.AdminUserEntity;
import com.flyfish.aicenter.auth.AuthService;
import com.flyfish.aicenter.common.BizException;
import com.flyfish.aicenter.common.Ids;
import com.flyfish.aicenter.common.PageResult;
import com.flyfish.aicenter.common.Times;
import com.flyfish.aicenter.persona.PersonaEntity;
import com.flyfish.aicenter.persona.PersonaRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * 世界观库。普通用户（对应 PRD 管理员）只能查阅归属自己的世界观；超级管理员可管理全部。
 */
@Service
public class WorldviewService {

    private final WorldviewRepository repository;
    private final PersonaRepository personaRepository;
    private final AuthService authService;

    public WorldviewService(WorldviewRepository repository, PersonaRepository personaRepository, AuthService authService) {
        this.repository = repository;
        this.personaRepository = personaRepository;
        this.authService = authService;
    }

    @Transactional(readOnly = true)
    public PageResult<WorldviewDtos.WorldviewView> list(String keyword, Integer page, Integer size) {
        AdminUserEntity current = authService.currentUser();
        boolean admin = authService.isSuperAdmin(current);
        int p = PageResult.normalizedPage(page);
        int s = PageResult.normalizedSize(size);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<WorldviewEntity> filtered = repository.findAll(Sort.by(Sort.Direction.DESC, "updatedAt")).stream()
                .filter(w -> admin || current.getUserId().equals(w.getOwnerUserId()))
                .filter(w -> kw.isEmpty() || contains(w.getName(), kw) || contains(w.getDimension(), kw)
                        || contains(w.getExternalId(), kw) || contains(w.getOwnerUserId(), kw))
                .toList();
        int from = Math.min(filtered.size(), (p - 1) * s);
        int to = Math.min(filtered.size(), from + s);
        List<WorldviewDtos.WorldviewView> items = filtered.subList(from, to).stream().map(w -> toView(w, false)).toList();
        return new PageResult<>(items, filtered.size(), p, s);
    }

    @Transactional(readOnly = true)
    public WorldviewDtos.WorldviewView get(String worldviewId) {
        AdminUserEntity current = authService.currentUser();
        WorldviewEntity entity = require(worldviewId);
        if (!authService.isSuperAdmin(current) && !current.getUserId().equals(entity.getOwnerUserId())) {
            throw BizException.notFound("世界观不存在：" + worldviewId);
        }
        return toView(entity, true);
    }

    /**
     * PRD 同步入口：按鉴权令牌所属用户与维度创建或更新世界观。
     * worldviewId 为空且同一 owner+externalId 已存在时按更新处理，保证重复调用幂等。
     */
    @Transactional
    public WorldviewDtos.SyncResult sync(WorldviewDtos.SyncWorldviewRequest request) {
        AdminUserEntity current = authService.currentUser();
        String[] parts = request.dimension().trim().split("/", -1);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            throw BizException.badRequest("dimension 格式必须为 管理员用户id/店家id 或 管理员用户id/管理员用户id");
        }
        if (!parts[0].equals(current.getUserId())) {
            throw BizException.forbidden("维度中的管理员用户ID必须等于当前鉴权用户ID");
        }
        String dimension = parts[0] + "/" + parts[1];
        String externalId = request.externalId().trim();
        String name = request.name().trim();
        String content = clean(request.content());
        LocalDateTime now = LocalDateTime.now();
        boolean created = false;
        WorldviewEntity entity;
        if (request.worldviewId() != null && !request.worldviewId().isBlank()) {
            entity = repository.findById(request.worldviewId().trim())
                    .orElseThrow(() -> BizException.notFound("世界观不存在：" + request.worldviewId()));
            if (!current.getUserId().equals(entity.getOwnerUserId())) {
                throw BizException.forbidden("无权更新其他用户的世界观");
            }
        } else {
            entity = repository.findByOwnerUserIdAndExternalId(current.getUserId(), externalId).orElse(null);
        }
        if (entity == null) {
            entity = new WorldviewEntity();
            entity.setWorldviewId(Ids.newId());
            entity.setOwnerUserId(current.getUserId());
            entity.setCreatedAt(now);
            created = true;
        } else {
            WorldviewEntity other = repository.findByOwnerUserIdAndExternalId(current.getUserId(), externalId).orElse(null);
            if (other != null && !other.getWorldviewId().equals(entity.getWorldviewId())) {
                throw BizException.conflict("来源世界观ID已被另一条记录使用：" + externalId);
            }
        }
        entity.setName(name);
        entity.setContent(content);
        entity.setDimension(dimension);
        entity.setExternalId(externalId);
        entity.setUpdatedAt(now);
        WorldviewEntity saved = repository.save(entity);
        return new WorldviewDtos.SyncResult(saved.getWorldviewId(), created, saved.getName(), saved.getDimension(),
                saved.getExternalId(), Times.format(saved.getUpdatedAt()));
    }

    private WorldviewEntity require(String worldviewId) {
        return repository.findById(worldviewId).orElseThrow(() -> BizException.notFound("世界观不存在：" + worldviewId));
    }

    private WorldviewDtos.WorldviewView toView(WorldviewEntity e, boolean withPersonas) {
        long count = personaRepository.countByWorldviewId(e.getWorldviewId());
        List<WorldviewDtos.PersonaBrief> personas = withPersonas
                ? personaRepository.findByWorldviewIdOrderByUpdatedAtDesc(e.getWorldviewId()).stream()
                    .map(p -> new WorldviewDtos.PersonaBrief(p.getPersonaId(), p.getName(), p.getTitle(), p.isEnabled()))
                    .toList()
                : List.of();
        return new WorldviewDtos.WorldviewView(e.getWorldviewId(), e.getName(), e.getContent(), e.getDimension(),
                e.getOwnerUserId(), e.getExternalId(), count, personas,
                Times.format(e.getCreatedAt()), Times.format(e.getUpdatedAt()));
    }

    private static boolean contains(String value, String kw) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(kw);
    }

    private static String clean(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
