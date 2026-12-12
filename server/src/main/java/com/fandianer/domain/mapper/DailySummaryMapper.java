package com.fandianer.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fandianer.domain.entity.DailySummary;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface DailySummaryMapper extends BaseMapper<DailySummary> {

    /** 连续性判定：取该日之前最近 N 条，逐条往前数 */
    @Select("""
            SELECT * FROM daily_summary
            WHERE family_id = #{familyId} AND stat_date < #{statDate}
            ORDER BY stat_date DESC LIMIT #{limit}
            """)
    List<DailySummary> selectBefore(@Param("familyId") Long familyId,
                                    @Param("statDate") LocalDate statDate,
                                    @Param("limit") int limit);
}
