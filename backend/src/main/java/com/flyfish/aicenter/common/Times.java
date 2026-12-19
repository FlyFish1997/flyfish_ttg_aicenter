package com.flyfish.aicenter.common;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 统一的时间字符串格式：yyyy-MM-dd HH:mm:ss（服务器本地时区）。
 */
public final class Times {

    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private Times() {
    }

    public static String format(LocalDateTime value) {
        return value == null ? null : FORMAT.format(value);
    }
}
