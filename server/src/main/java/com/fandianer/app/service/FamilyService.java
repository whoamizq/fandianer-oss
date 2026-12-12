package com.fandianer.app.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fandianer.app.dto.FamilyUpdateDTO;
import com.fandianer.app.vo.FamilyVO;
import com.fandianer.common.context.FamilyContext;
import com.fandianer.common.exception.BizException;
import com.fandianer.common.result.ResultCode;
import com.fandianer.domain.entity.Family;
import com.fandianer.domain.entity.FamilyMember;
import com.fandianer.domain.mapper.FamilyMapper;
import com.fandianer.domain.mapper.FamilyMemberMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 家庭。
 * <p>
 * 系统菜谱通过 family_id = 0 共享，创建家庭时无需复制。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FamilyService {

    /** 排除易混淆字符 0/O、1/I */
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 6;
    private static final int CODE_TTL_DAYS = 7;
    /** 每个家庭的成员上限 */
    private static final int MAX_MEMBERS = 2;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final FamilyMapper familyMapper;
    private final FamilyMemberMapper memberMapper;
    private final FamilyContext familyContext;

    /* ------------------------------------------------------------ 创建 / 加入 */

    @Transactional(rollbackFor = Exception.class)
    public FamilyVO create(String name) {
        FamilyMember member = familyContext.member();
        if (member.getFamilyId() != null) {
            throw new BizException(ResultCode.BIZ_ERROR, "你已经在一个家里了");
        }

        Family family = new Family();
        family.setName(StringUtils.hasText(name) ? name.trim() : "我家");
        family.setInviteCode(nextInviteCode());
        family.setInviteExpireTime(LocalDateTime.now().plusDays(CODE_TTL_DAYS));
        // 新家庭默认 2 份，可在设置中调整
        family.setDefaultServings(2);
        family.setSpicyLimit(3);
        family.setBudgetLevel(2);
        familyMapper.insert(family);

        member.setFamilyId(family.getId());
        if (member.getNickname() == null || "新成员".equals(member.getNickname())) {
            member.setNickname("创建者");
        }
        memberMapper.updateById(member);

        log.info("创建家庭: familyId={}, memberId={}", family.getId(), member.getId());
        return info();
    }

    @Transactional(rollbackFor = Exception.class)
    public FamilyVO join(String inviteCode) {
        FamilyMember member = familyContext.member();
        if (member.getFamilyId() != null) {
            throw new BizException(ResultCode.BIZ_ERROR, "你已经在一个家里了");
        }

        Family family = familyMapper.selectOne(Wrappers.<Family>lambdaQuery()
                .eq(Family::getInviteCode, inviteCode.trim().toUpperCase())
                .last("LIMIT 1"));
        if (family == null) {
            throw new BizException(ResultCode.NOT_FOUND, "邀请码不对");
        }
        if (family.getInviteExpireTime() != null && family.getInviteExpireTime().isBefore(LocalDateTime.now())) {
            throw new BizException(ResultCode.BIZ_ERROR, "邀请码已过期，请联系家庭成员重新生成");
        }

        Long count = memberMapper.selectCount(Wrappers.<FamilyMember>lambdaQuery()
                .eq(FamilyMember::getFamilyId, family.getId()));
        if (count != null && count >= MAX_MEMBERS) {
            throw new BizException(ResultCode.FAMILY_FULL);
        }

        member.setFamilyId(family.getId());
        if (member.getNickname() == null || "新成员".equals(member.getNickname())) {
            member.setNickname("成员");
        }
        memberMapper.updateById(member);

        log.info("加入家庭: familyId={}, memberId={}", family.getId(), member.getId());
        return info();
    }

    /* ------------------------------------------------------------ 查 / 改 */

    public FamilyVO info() {
        Long familyId = familyContext.familyId();
        Family family = familyMapper.selectById(familyId);
        if (family == null) {
            throw new BizException(ResultCode.NOT_IN_FAMILY);
        }
        List<FamilyMember> members = memberMapper.selectList(Wrappers.<FamilyMember>lambdaQuery()
                .eq(FamilyMember::getFamilyId, familyId)
                .orderByAsc(FamilyMember::getId));

        Long me = familyContext.memberId();
        List<FamilyVO.Member> memberVOs = members.stream()
                .map(m -> new FamilyVO.Member(
                        m.getId(), m.getNickname(), m.getAvatarUrl(), m.getRole(), roleText(m.getRole()),
                        m.getTasteTags(), m.getSpicyLimit(), Objects.equals(m.getId(), me)))
                .toList();

        boolean expired = family.getInviteExpireTime() != null
                && family.getInviteExpireTime().isBefore(LocalDateTime.now());

        return new FamilyVO(family.getId(), family.getName(), family.getInviteCode(),
                family.getInviteExpireTime(), family.getDefaultServings(), family.getSpicyLimit(),
                family.getAvoidIngredients(), family.getBudgetLevel(), expired, memberVOs);
    }

    /**
     * 只改传了值的字段。前端漏传不该把别人的设置清空。
     */
    @Transactional(rollbackFor = Exception.class)
    public FamilyVO update(FamilyUpdateDTO dto) {
        Long familyId = familyContext.familyId();
        Family family = familyMapper.selectById(familyId);
        if (family == null) {
            throw new BizException(ResultCode.NOT_IN_FAMILY);
        }

        if (dto.getName() != null) {
            family.setName(dto.getName().trim());
        }
        if (dto.getDefaultServings() != null) {
            family.setDefaultServings(dto.getDefaultServings());
        }
        if (dto.getSpicyLimit() != null) {
            family.setSpicyLimit(dto.getSpicyLimit());
        }
        if (dto.getAvoidIngredients() != null) {
            family.setAvoidIngredients(dto.getAvoidIngredients());
        }
        if (dto.getBudgetLevel() != null) {
            family.setBudgetLevel(dto.getBudgetLevel());
        }
        familyMapper.updateById(family);

        FamilyMember member = familyContext.member();
        boolean changed = false;
        if (dto.getNickname() != null) {
            member.setNickname(dto.getNickname().trim());
            changed = true;
        }
        if (dto.getTasteTags() != null) {
            member.setTasteTags(dto.getTasteTags());
            changed = true;
        }
        if (dto.getMySpicyLimit() != null) {
            // -1 = 跟家里一样，0-3 = 自己的上限（0 是「不辣」，是个有效值，不是「没设」）
            member.setSpicyLimit(dto.getMySpicyLimit());
            changed = true;
        }
        if (dto.getMyAvoidIngredients() != null) {
            member.setAvoidIngredients(dto.getMyAvoidIngredients());
            changed = true;
        }
        if (changed) {
            memberMapper.updateById(member);
        }

        return info();
    }

    /** 换一个邀请码。旧码立刻失效。 */
    @Transactional(rollbackFor = Exception.class)
    public FamilyVO refreshInvite() {
        Long familyId = familyContext.familyId();
        Family family = familyMapper.selectById(familyId);
        if (family == null) {
            throw new BizException(ResultCode.NOT_IN_FAMILY);
        }
        family.setInviteCode(nextInviteCode());
        family.setInviteExpireTime(LocalDateTime.now().plusDays(CODE_TTL_DAYS));
        familyMapper.updateById(family);
        return info();
    }

    /* ------------------------------------------------------------ 工具 */

    /** 撞码概率约 1/10 亿，还是查一下，唯一索引会直接报错 */
    private String nextInviteCode() {
        for (int i = 0; i < 10; i++) {
            StringBuilder sb = new StringBuilder(CODE_LENGTH);
            for (int j = 0; j < CODE_LENGTH; j++) {
                sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
            }
            String code = sb.toString();
            Long exists = familyMapper.selectCount(Wrappers.<Family>lambdaQuery()
                    .eq(Family::getInviteCode, code));
            if (exists == null || exists == 0) {
                return code;
            }
        }
        throw new BizException(ResultCode.SYSTEM_ERROR, "邀请码生成失败，再试一次");
    }

    private String roleText(Integer role) {
        if (role == null) {
            return "";
        }
        return switch (role) {
            case 1 -> "点单人";
            case 2 -> "做饭人";
            case 3 -> "双角色";
            default -> "";
        };
    }
}
