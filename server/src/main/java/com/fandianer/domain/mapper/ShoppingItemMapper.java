package com.fandianer.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fandianer.domain.entity.ShoppingItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface ShoppingItemMapper extends BaseMapper<ShoppingItem> {

    /**
     * 带版本号的勾选。返回 0 说明别人先改了，调用方必须当成「冲突」处理，
     * 而不是重试覆盖——覆盖会丢失其他成员的操作。
     */
    @Update("""
            UPDATE shopping_item
            SET check_status = #{checkStatus},
                checked_by = #{checkedBy},
                checked_time = #{checkedTime},
                version = version + 1,
                update_time = NOW()
            WHERE id = #{id} AND version = #{version} AND del_flag = 0
            """)
    int checkWithVersion(@Param("id") Long id,
                         @Param("version") Integer version,
                         @Param("checkStatus") Integer checkStatus,
                         @Param("checkedBy") Long checkedBy,
                         @Param("checkedTime") LocalDateTime checkedTime);
}
