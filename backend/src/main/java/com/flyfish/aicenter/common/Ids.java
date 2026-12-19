package com.flyfish.aicenter.common;

import java.util.UUID;

/**
 * 32 位十六进制业务主键。
 */
public final class Ids {

    private Ids() {
    }

    public static String newId() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
