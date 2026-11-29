package com.insurance.biz.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 创建支付单入参。
 * <p>
 * 只传订单 id：金额、渠道由服务端决定，前端不能定价。
 *
 * @param orderId 待支付订单 id
 */
public record CreatePaymentDTO(
        @NotBlank(message = "orderId 不能为空")
        String orderId
) {
}