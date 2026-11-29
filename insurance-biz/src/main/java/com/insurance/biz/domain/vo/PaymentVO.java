package com.insurance.biz.domain.vo;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.insurance.biz.domain.po.Payment;

import java.math.BigDecimal;

/**
 * 支付单出参。
 * <p>
 * payUrl 是渠道给的收银台地址。mock 渠道返回一个本地占位地址，
 * 前端不真的跳转，而是弹「模拟收银台」确认框。
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record PaymentVO(
        String id,
        String paymentNumber,
        String orderId,
        BigDecimal amount,
        String channel,
        String status,
        String payUrl
) {

    public static PaymentVO from(Payment payment, String payUrl) {
        return new PaymentVO(
                payment.getId(),
                payment.getPaymentNumber(),
                payment.getOrderId(),
                payment.getAmount(),
                payment.getChannel(),
                payment.getStatus(),
                payUrl);
    }
}