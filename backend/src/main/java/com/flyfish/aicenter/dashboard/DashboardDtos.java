package com.flyfish.aicenter.dashboard;

import com.flyfish.aicenter.calllog.CallLogDtos;

import java.util.List;

/**
 * 仪表盘聚合视图。
 */
public final class DashboardDtos {

    private DashboardDtos() {
    }

    public record SystemInfo(
            String appName, String version, String javaVersion, String osName,
            String serverTime, String dbProduct, String dbVersion) {
    }

    public record DashboardOverview(
            long providerTotal, long providerEnabled,
            long personaTotal, long personaEnabled,
            long callTotal, long callSuccess, long callFailure, long todayCalls,
            List<CallLogDtos.CallLogView> recentLogs,
            SystemInfo system) {
    }
}
