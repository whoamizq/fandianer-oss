package com.fandianer.app.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** share 为 true 时所有家庭可见，为 false 时仅当前家庭可见。 */
public record IngredientCreateDTO(
        @NotBlank(message = "食材名不能为空")
        @Size(max = 20, message = "食材名最多 20 个字") String name,
        @Size(max = 10, message = "单位最多 10 个字") String unit,
        @Min(1) @Max(6) Integer category,
        Boolean share
) {
    public IngredientCreateDTO {
        name = name == null ? null : name.strip();
        unit = unit == null ? null : unit.strip();
    }
}
