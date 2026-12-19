package com.flyfish.aicenter.web;

import com.flyfish.aicenter.common.ApiResponse;
import com.flyfish.aicenter.common.Times;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 匿名健康检查。只回服务名、状态与时间，不暴露任何配置。
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    @GetMapping
    public ApiResponse<Map<String, Object>> health() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", "UP");
        data.put("service", "flyfish-aicenter");
        data.put("time", Times.format(LocalDateTime.now()));
        return ApiResponse.ok(data);
    }
}
