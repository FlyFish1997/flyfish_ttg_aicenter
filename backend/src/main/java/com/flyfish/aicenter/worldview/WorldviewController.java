package com.flyfish.aicenter.worldview;

import com.flyfish.aicenter.common.ApiResponse;
import com.flyfish.aicenter.common.PageResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 世界观库只读查询。AI 中心不提供新增/编辑/删除：世界观与人格都由 PRD 推送，
 * 写入唯一入口是 {@code POST /api/integration/worldviews/sync}（及后续人格同步接口）。
 */
@RestController
@RequestMapping("/api/worldviews")
public class WorldviewController {

    private final WorldviewService service;

    public WorldviewController(WorldviewService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<PageResult<WorldviewDtos.WorldviewView>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(service.list(keyword, page, size));
    }

    @GetMapping("/{worldviewId}")
    public ApiResponse<WorldviewDtos.WorldviewView> get(@PathVariable String worldviewId) {
        return ApiResponse.ok(service.get(worldviewId));
    }

    // 写入口封闭：世界观只能由 PRD 通过 /api/integration/worldviews/sync 推送
    @PostMapping
    @PreAuthorize("denyAll()")
    public ApiResponse<Void> createDenied(@RequestBody(required = false) String ignored) {
        return ApiResponse.error(40300, "世界观只能由 PRD 推送，AI 中心不提供新增");
    }

    @PutMapping("/{worldviewId}")
    @PreAuthorize("denyAll()")
    public ApiResponse<Void> updateDenied(@PathVariable String worldviewId, @RequestBody(required = false) String ignored) {
        return ApiResponse.error(40300, "世界观只能由 PRD 推送更新，AI 中心不提供编辑");
    }

    @DeleteMapping("/{worldviewId}")
    @PreAuthorize("denyAll()")
    public ApiResponse<Void> deleteDenied(@PathVariable String worldviewId) {
        return ApiResponse.error(40300, "世界观只能由 PRD 推送，AI 中心不提供删除");
    }
}
