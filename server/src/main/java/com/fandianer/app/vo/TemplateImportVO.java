package com.fandianer.app.vo;

/** created 为 false 时，id 指向家庭已有的同名菜谱。 */
public record TemplateImportVO(Long id, String name, boolean created) {
}
