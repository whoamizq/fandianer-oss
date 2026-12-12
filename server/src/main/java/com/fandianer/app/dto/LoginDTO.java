package com.fandianer.app.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
@Schema(description = "小程序登录入参")
public class LoginDTO {

    @NotBlank(message = "code 不能为空")
    @Schema(description = "wx.login 拿到的 code；本地调试可传 mock_xxx", example = "mock_1001")
    private String code;
}
