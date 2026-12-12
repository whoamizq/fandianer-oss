package com.fandianer.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fandianer.domain.entity.DishHidden;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DishHiddenMapper extends BaseMapper<DishHidden> {

    /**
     * 重复隐藏不该报错（唯一键撞了就忽略），用户点两次是常事。
     */
    @Insert("""
            INSERT IGNORE INTO dish_hidden (family_id, dish_id, create_time)
            VALUES (#{familyId}, #{dishId}, NOW())
            """)
    int insertIgnore(@Param("familyId") Long familyId, @Param("dishId") Long dishId);
}
