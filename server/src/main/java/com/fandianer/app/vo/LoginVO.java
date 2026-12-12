package com.fandianer.app.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
@Schema(description = "登录结果")
public class LoginVO {

    @Schema(description = "令牌，后续请求放在 header 里")
    private String token;

    @Schema(description = "令牌名称，默认 fandianer-token")
    private String tokenName;

    private Long memberId;

    private String nickname;

    private String avatarUrl;

    @Schema(description = "家庭 id，未加入为 null")
    private Long familyId;

    @Schema(description = "1 点单人 2 做饭人 3 双角色")
    private Integer role;

    @Schema(description = "是否已加入家庭")
    private Boolean hasFamily;
}
