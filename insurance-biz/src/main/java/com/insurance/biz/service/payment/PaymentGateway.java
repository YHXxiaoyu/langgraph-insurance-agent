package com.insurance.biz.service.payment;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.math.BigDecimal;

/**
 * 支付渠道抽象。
 * <p>
 * 业务只依赖这个接口：创建收银台、给回调签名、验签、解析回调。
 * 现在只有 mock 实现；将来接微信 / 支付宝，只需要再加一个实现类，
 * Controller 和订单业务一行都不用改。
 */
public interface PaymentGateway {

    /** 渠道标识，落库用 */
    String channel();

    /** 收银台地址；真实渠道是渠道方返回的预支付链接 */
    String prepayUrl(String paymentNumber);

    /** 给回调报文签名；真实渠道里是渠道方签，我们只做验签 */
    String sign(String rawBody);

    /** 验签；签名缺失或不匹配返回 false */
    boolean verify(String rawBody, String signature);

    /** 解析回调报文 */
    CallbackPayload parse(String rawBody);

    /**
     * 渠道回调的报文结构。
     * 字段用 snake_case，和真实渠道的命名习惯保持一致。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record CallbackPayload(
            String paymentNumber,
            String providerTradeNo,
            BigDecimal amount,
            String status
    ) {
    }
}