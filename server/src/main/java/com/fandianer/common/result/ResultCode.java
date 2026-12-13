package com.fandianer.common.result;

import lombok.Getter;

/**
 * 业务错误码。
 * 约定：0 成功；1xxx 业务；4xxx 鉴权/参数；5xxx 系统。
 */
@Getter
public enum ResultCode {

    SUCCESS(0, "ok"),

    PARAM_ERROR(400, "参数不对"),
    UNAUTHORIZED(401, "还没登录"),
    FORBIDDEN(403, "没有权限"),
    NOT_FOUND(404, "找不到"),
    TOO_MANY_REQUESTS(429, "慢一点，太频繁了"),
    SYSTEM_ERROR(500, "系统开小差了"),

    BIZ_ERROR(1000, "操作失败"),
    WX_LOGIN_FAILED(1001, "微信登录失败"),
    NOT_IN_FAMILY(1002, "还没加入家庭"),
    FAMILY_FULL(1003, "每个家庭最多可加入 2 名成员"),
    DISH_NAME_DUPLICATE(1004, "家庭中已有同名菜谱");

    private final int code;
    private final String msg;

    ResultCode(int code, String msg) {
        this.code = code;
        this.msg = msg;
    }
}
