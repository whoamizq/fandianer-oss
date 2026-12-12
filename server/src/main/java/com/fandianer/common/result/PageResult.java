package com.fandianer.common.result;

import com.baomidou.mybatisplus.core.metadata.IPage;

import java.util.List;
import java.util.function.Function;

/**
 * 分页返回体。契约固定为 { total, list }，前后端都按这个来。
 */
public record PageResult<T>(long total, List<T> list) {

    public static <T> PageResult<T> of(IPage<T> page) {
        return new PageResult<>(page.getTotal(), page.getRecords());
    }

    public static <E, T> PageResult<T> of(IPage<E> page, Function<E, T> mapper) {
        return new PageResult<>(page.getTotal(), page.getRecords().stream().map(mapper).toList());
    }

    public static <T> PageResult<T> empty() {
        return new PageResult<>(0L, List.of());
    }
}
