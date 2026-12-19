package com.flyfish.aicenter.dashboard;

import com.flyfish.aicenter.common.ApiResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 仪表盘聚合接口。
 */
@RestController
@RequestMapping("/api/dashboard")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/overview")
    public ApiResponse<DashboardDtos.DashboardOverview> overview() {
        return ApiResponse.ok(dashboardService.overview());
    }
}
