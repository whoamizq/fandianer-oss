package com.fandianer.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fandianer.domain.entity.Ingredient;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface IngredientMapper extends BaseMapper<Ingredient> {
}
