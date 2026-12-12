package com.fandianer.common.constant;

/**
 * Redis Key 统一在这里定义，禁止在业务代码里散写字符串。
 */
public final class RedisKeyConst {

    private RedisKeyConst() {
    }

    /** 今日推荐缓存：rec:{familyId}:{yyyy-MM-dd} */
    public static final String RECOMMEND = "rec:%d:%s";

    /** 订阅消息防重：msg:{orderId}:{type} */
    public static final String MSG_DEDUP = "msg:%d:%s";

    /** 登录限流：rl:login:{openid} */
    public static final String RATE_LIMIT_LOGIN = "rl:login:%s";

    /** 家庭邀请码：invite:{code} */
    public static final String INVITE_CODE = "invite:%s";
}
