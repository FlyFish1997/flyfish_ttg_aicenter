package com.flyfish.aicenter.dashboard;

import com.flyfish.aicenter.calllog.AiCallLogRepository;
import com.flyfish.aicenter.calllog.CallLogDtos;
import com.flyfish.aicenter.calllog.CallLogService;
import com.flyfish.aicenter.common.Times;
import com.flyfish.aicenter.persona.PersonaRepository;
import com.flyfish.aicenter.provider.ModelProviderRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 仪表盘统计。只做聚合查询，不改数据。
 */
@Service
public class DashboardService {

    private final ModelProviderRepository providerRepository;
    private final PersonaRepository personaRepository;
    private final AiCallLogRepository callLogRepository;
    private final DataSource dataSource;
    private final String appName;
    private final String appVersion;

    public DashboardService(ModelProviderRepository providerRepository, PersonaRepository personaRepository,
                            AiCallLogRepository callLogRepository, DataSource dataSource,
                            @Value("${spring.application.name:flyfish-aicenter}") String appName,
                            @Value("${app.version:0.1.0-SNAPSHOT}") String appVersion) {
        this.providerRepository = providerRepository;
        this.personaRepository = personaRepository;
        this.callLogRepository = callLogRepository;
        this.dataSource = dataSource;
        this.appName = appName;
        this.appVersion = appVersion;
    }

    @Transactional(readOnly = true)
    public DashboardDtos.DashboardOverview overview() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime dayStart = LocalDate.now().atStartOfDay();
        long todayCalls = callLogRepository.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                dayStart, dayStart.plusDays(1));
        List<CallLogDtos.CallLogView> recent = callLogRepository.findTop8ByOrderByCreatedAtDesc()
                .stream().map(CallLogService::toView).toList();
        return new DashboardDtos.DashboardOverview(
                providerRepository.count(), providerRepository.countByEnabled(1),
                personaRepository.count(), personaRepository.countByEnabled(1),
                callLogRepository.count(), callLogRepository.countBySuccess(1),
                callLogRepository.countBySuccess(0), todayCalls,
                recent, systemInfo(now));
    }

    private DashboardDtos.SystemInfo systemInfo(LocalDateTime now) {
        String dbProduct = "H2";
        String dbVersion = "未确认";
        try (Connection connection = dataSource.getConnection()) {
            dbProduct = connection.getMetaData().getDatabaseProductName();
            dbVersion = connection.getMetaData().getDatabaseProductVersion();
        } catch (SQLException ignored) {
            // 元数据读取失败不影响仪表盘其他统计
        }
        return new DashboardDtos.SystemInfo(appName, appVersion, System.getProperty("java.version"),
                System.getProperty("os.name") + " " + System.getProperty("os.version"),
                Times.format(now), dbProduct, dbVersion);
    }
}
