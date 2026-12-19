package com.flyfish.aicenter.auth;

/** 管理端角色。SUPER_ADMIN 是引导管理员；USER 对应 PRD 管理员，只能查阅自己的世界观与维护本人令牌/密码。 */
public final class Roles {

    public static final String SUPER_ADMIN = "SUPER_ADMIN";
    public static final String USER = "USER";

    private Roles() {
    }
}
