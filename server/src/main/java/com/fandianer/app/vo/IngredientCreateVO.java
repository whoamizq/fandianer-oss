package com.fandianer.app.vo;

/** created 为 false 时复用已有食材及其计量单位。 */
public record IngredientCreateVO(Long id, String name, String unit, Integer category, boolean created) {
}
