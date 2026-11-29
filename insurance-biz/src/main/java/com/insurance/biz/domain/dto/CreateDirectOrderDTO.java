package com.insurance.biz.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 直接投保下单入参。
 * <p>
 * 和 {@link CreateOrderDTO} 的区别：不经过 AI 方案，直接从产品 + 试算报价下单。
 * 这里 quoteId 是必填的 —— 没有方案项兜底，价格只能来自试算，
 * 否则金额要么是 0、要么是产品最低保费的猜测。
 *
 * @param productId 产品 id
 * @param quoteId   试算记录 id，必须属于当前用户且未过期
 * @param insured   被保人信息（姓名、证件号、手机号、关系）
 * @param threadId  来源会话，可为空
 */
public record CreateDirectOrderDTO(
        @NotNull(message = "productId 不能为空")
        Long productId,

        @NotBlank(message = "quoteId 不能为空，直接投保必须基于试算报价")
        String quoteId,

        @NotNull(message = "被保人信息不能为空")
        @Valid
        InsuredInfoDTO insured,

        String threadId
) {
}