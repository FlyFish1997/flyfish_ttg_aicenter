package com.flyfish.aicenter.persona;

import com.flyfish.aicenter.auth.AuthService;
import com.flyfish.aicenter.common.ApiResponse;
import com.flyfish.aicenter.common.PageResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 人格库只读查询 + PRD 同步入口。AI 中心不提供新增/编辑/删除/启停。
 */
@RestController
@RequestMapping("/api")
public class PersonaController {

    private final PersonaService personaService;
    private final AuthService authService;

    public PersonaController(PersonaService personaService, AuthService authService) {
        this.personaService = personaService;
        this.authService = authService;
    }

    @GetMapping("/personas")
    public ApiResponse<PageResult<PersonaDtos.PersonaView>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String worldviewId) {
        var user = authService.currentUser();
        return ApiResponse.ok(personaService.list(keyword, page, size, worldviewId, authService.isSuperAdmin(user), user.getUserId()));
    }

    @GetMapping("/personas/{personaId}")
    public ApiResponse<PersonaDtos.PersonaView> get(@PathVariable String personaId) {
        var user = authService.currentUser();
        return ApiResponse.ok(personaService.get(personaId, authService.isSuperAdmin(user), user.getUserId()));
    }

    /** PRD 推送人格唯一入口：Bearer API 鉴权令牌。 */
    @PostMapping("/integration/personas/sync")
    public ApiResponse<PersonaDtos.SyncPersonaResult> sync(@jakarta.validation.Valid @RequestBody PersonaDtos.SyncPersonaRequest request) {
        return ApiResponse.ok(personaService.sync(authService.currentUser(), request));
    }

    // 写入口封闭：人格只能由 PRD 推送
    @PostMapping("/personas")
    @PreAuthorize("denyAll()")
    public ApiResponse<Void> createDenied(@RequestBody(required = false) String ignored) {
        return ApiResponse.error(40300, "人格只能由 PRD 推送，AI 中心不提供新增");
    }

    @PutMapping("/personas/{personaId}")
    @PreAuthorize("denyAll()")
    public ApiResponse<Void> updateDenied(@PathVariable String personaId, @RequestBody(required = false) String ignored) {
        return ApiResponse.error(40300, "人格只能由 PRD 推送，AI 中心不提供编辑");
    }

    @DeleteMapping("/personas/{personaId}")
    @PreAuthorize("denyAll()")
    public ApiResponse<Void> deleteDenied(@PathVariable String personaId) {
        return ApiResponse.error(40300, "人格只能由 PRD 推送，AI 中心不提供删除");
    }
}
