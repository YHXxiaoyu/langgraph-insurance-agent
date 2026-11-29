package com.insurance.biz.common.domain;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.util.List;

/**
 * 通用分页返回体。产品、订单、保单、理赔四个列表接口共用一套形状，
 * 前端只需要写一个分页组件。
 *
 * <pre>
 * {
 *   "items": [...],
 *   "page": 1,
 *   "page_size": 10,
 *   "total": 42,
 *   "pages": 5
 * }
 * </pre>
 *
 * @param items    当前页数据
 * @param page     当前页码，从 1 开始
 * @param pageSize 每页条数
 * @param total    总条数（COUNT 出来的）
 * @param pages    总页数；分页组件可以直接用，不用自己算
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record PageVO<T>(
        List<T> items,
        long page,
        long pageSize,
        long total,
        long pages
) {

    /**
     * 从 MyBatis-Plus 的 Page 转成对外的 PageVO。
     * 泛型两个参数：E 是数据库实体，T 是对外的 VO。
     */
    public static <E, T> PageVO<T> of(IPage<E> page, List<T> items) {
        return new PageVO<>(
                items,
                page.getCurrent(),
                page.getSize(),
                page.getTotal(),
                page.getPages());
    }
}
