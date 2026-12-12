package com.fandianer.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 阶段明细。一次会话最多三条（备菜 / 烹饪 / 收尾）。
 */
@Data
@TableName("cook_stage")
public class CookStage implements Serializable {

    public static final int TYPE_PREP = 1;
    public static final int TYPE_COOK = 2;
    public static final int TYPE_FINISH = 3;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long sessionId;

    private Integer stageType;

    private LocalDateTime startTime;

    /** 为空表示这一阶段还没结束 */
    private LocalDateTime endTime;

    private Integer durationSeconds;

    private Integer pauseSeconds;
}
