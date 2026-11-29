package com.insurance.biz.common.domain;

/**
 * 分页参数的兜底与上限。
 * <p>
 * 前端传什么都不能直接拼进 SQL：page &lt; 1 会让 OFFSET 变成负数，
 * size 不设上限等于把整张表拉回页面。这里统一收敛，所有列表接口共用。
 */
public final class Paging {

    /** 不传 size 时的默认每页条数 */
    public static final int DEFAULT_SIZE = 10;

    /** 单页上限：再多就应该做导出，而不是一次拉回页面 */
    public static final int MAX_SIZE = 50;

    private Paging() {
    }

    /** 页码最小是 1 */
    public static long page(long page) {
        return page < 1 ? 1 : page;
    }

    /** 条数落在 [1, 50]，不传或非法时用默认值 */
    public static long size(long size) {
        return size < 1 ? DEFAULT_SIZE : Math.min(size, MAX_SIZE);
    }
}
