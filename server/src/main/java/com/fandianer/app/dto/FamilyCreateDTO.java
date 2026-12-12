package com.fandianer.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class FamilyCreateDTO {

    @NotBlank(message = "给家起个名字")
    @Size(max = 20, message = "家庭名最多 20 个字")
    private String name;
}
