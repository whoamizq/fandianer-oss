package com.fandianer.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class FamilyJoinDTO {

    @NotBlank(message = "邀请码不能空")
    @Size(min = 6, max = 6, message = "邀请码是 6 位")
    private String inviteCode;
}
