package com.flyfish.aicenter;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * flyfish AI 中心。管理端与模型调用网关。
 */
@SpringBootApplication
public class AiCenterApplication {

    public static void main(String[] args) {
        SpringApplication.run(AiCenterApplication.class, args);
    }
}
