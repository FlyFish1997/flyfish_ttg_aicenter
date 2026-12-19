package com.flyfish.aicenter.common;

import java.util.List;

/**
 * 分页结果。page 从 1 起。
 */
public record PageResult<T>(List<T> items, long total, int page, int size) {

    public static int normalizedPage(Integer page) {
        return page == null || page < 1 ? 1 : page;
    }

    public static int normalizedSize(Integer size) {
        if (size == null) {
            return 10;
        }
        return Math.max(1, Math.min(size, 100));
    }
}
