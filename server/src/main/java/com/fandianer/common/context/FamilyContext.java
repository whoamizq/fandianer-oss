package com.fandianer.common.context;

import cn.dev33.satoken.stp.StpUtil;
import com.fandianer.common.exception.BizException;
import com.fandianer.common.result.ResultCode;
import com.fandianer.domain.entity.FamilyMember;
import com.fandianer.domain.mapper.FamilyMemberMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 当前登录人与所属家庭。
 * 所有业务查询都必须带上 familyId，否则两个家庭的数据会串。
 */
@Component
@RequiredArgsConstructor
public class FamilyContext {

    /** 系统模板数据的归属家庭，任何真实家庭都能看到 */
    public static final long TEMPLATE_FAMILY_ID = 0L;

    private final FamilyMemberMapper memberMapper;

    public Long memberId() {
        return StpUtil.getLoginIdAsLong();
    }

    public FamilyMember member() {
        FamilyMember member = memberMapper.selectById(memberId());
        if (member == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return member;
    }

    public Long familyId() {
        FamilyMember member = member();
        if (member.getFamilyId() == null) {
            throw new BizException(ResultCode.NOT_IN_FAMILY);
        }
        return member.getFamilyId();
    }
}
