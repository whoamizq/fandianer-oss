package com.fandianer.app.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fandianer.app.vo.LoginVO;
import com.fandianer.common.constant.RedisKeyConst;
import com.fandianer.common.exception.BizException;
import com.fandianer.common.result.ResultCode;
import com.fandianer.domain.entity.FamilyMember;
import com.fandianer.domain.mapper.FamilyMemberMapper;
import cn.binarywang.wx.miniapp.api.WxMaService;
import cn.binarywang.wx.miniapp.bean.WxMaJscode2SessionResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.chanjar.weixin.common.error.WxErrorException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;

/**
 * 小程序登录。
 * 流程：wx.login 拿 code -> 换 openid -> 查/建成员 -> 发 token。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int LOGIN_LIMIT_PER_MINUTE = 30;

    private final WxMaService wxMaService;
    private final FamilyMemberMapper memberMapper;
    private final StringRedisTemplate stringRedisTemplate;

    @Value("${app.wx.mock-enabled:false}")
    private boolean mockEnabled;

    @Transactional(rollbackFor = Exception.class)
    public LoginVO login(String code) {
        String openid = resolveOpenid(code);
        rateLimit(openid);

        FamilyMember member = memberMapper.selectOne(
                Wrappers.<FamilyMember>lambdaQuery().eq(FamilyMember::getOpenid, openid));

        if (member == null) {
            member = new FamilyMember();
            member.setOpenid(openid);
            member.setNickname("新成员");
            member.setRole(3);
            member.setNotifyEnabled(1);
            memberMapper.insert(member);
            log.info("新用户注册: memberId={}", member.getId());
        }

        StpUtil.login(member.getId());
        return toVO(member, StpUtil.getTokenValue());
    }

    public LoginVO currentUser() {
        long memberId = StpUtil.getLoginIdAsLong();
        FamilyMember member = memberMapper.selectById(memberId);
        if (member == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return toVO(member, StpUtil.getTokenValue());
    }

    public void logout() {
        StpUtil.logout();
    }

    /** 正式走微信，本地可用 mock_ 前缀绕过 */
    private String resolveOpenid(String code) {
        if (mockEnabled && code.startsWith("mock_")) {
            return code;
        }
        if (!StringUtils.hasText(code)) {
            throw new BizException(ResultCode.WX_LOGIN_FAILED, "code 不能为空");
        }
        try {
            WxMaJscode2SessionResult session = wxMaService.getUserService().getSessionInfo(code);
            if (session == null || !StringUtils.hasText(session.getOpenid())) {
                throw new BizException(ResultCode.WX_LOGIN_FAILED);
            }
            return session.getOpenid();
        } catch (WxErrorException e) {
            log.warn("微信 code2session 失败");
            throw new BizException(ResultCode.WX_LOGIN_FAILED);
        }
    }

    private void rateLimit(String openid) {
        String key = String.format(RedisKeyConst.RATE_LIMIT_LOGIN, openid);
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            stringRedisTemplate.expire(key, Duration.ofMinutes(1));
        }
        if (count != null && count > LOGIN_LIMIT_PER_MINUTE) {
            throw new BizException(ResultCode.TOO_MANY_REQUESTS);
        }
    }

    private LoginVO toVO(FamilyMember member, String token) {
        return LoginVO.builder()
                .token(token)
                .tokenName(StpUtil.getTokenName())
                .memberId(member.getId())
                .nickname(member.getNickname())
                .avatarUrl(member.getAvatarUrl())
                .familyId(member.getFamilyId())
                .role(member.getRole())
                .hasFamily(member.getFamilyId() != null)
                .build();
    }
}
