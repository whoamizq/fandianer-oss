package com.fandianer.app.vo;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 家庭信息。邀请码只在「只有一个人」的时候才有意义，界面按 members.size() 判断。
 */
public record FamilyVO(
        Long id,
        String name,
        String inviteCode,
        LocalDateTime inviteExpireTime,
        Integer defaultServings,
        Integer spicyLimit,
        String avoidIngredients,
        Integer budgetLevel,
        boolean inviteExpired,
        List<Member> members) {

    public record Member(
            Long id,
            String nickname,
            String avatarUrl,
            Integer role,
            String roleText,
            String tasteTags,
            Integer spicyLimit,
            /** 是不是当前登录的人 */
            boolean me) {
    }
}
