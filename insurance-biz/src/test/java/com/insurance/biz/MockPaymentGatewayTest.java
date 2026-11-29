package com.insurance.biz;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.insurance.biz.service.payment.MockPaymentGateway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 模拟支付渠道的签名与报文解析。
 * <p>
 * 支付回调的安全性全靠验签，这里守住三条：正确签名能过、篡改报文过不了、没签名过不了。
 */
@DisplayName("模拟支付渠道")
class MockPaymentGatewayTest {

    private static final MockPaymentGateway GATEWAY =
            new MockPaymentGateway(new ObjectMapper(), "test-secret");

    private static final String BODY =
            "{\"payment_number\":\"PY1\",\"provider_trade_no\":\"MOCK1\","
                    + "\"amount\":227.59,\"status\":\"SUCCESS\"}";

    @Test
    @DisplayName("正确签名能通过校验")
    void 签名可验证() {
        assertThat(GATEWAY.verify(BODY, GATEWAY.sign(BODY))).isTrue();
    }

    @Test
    @DisplayName("报文被篡改后，原签名失效")
    void 篡改报文验签失败() {
        String signature = GATEWAY.sign(BODY);
        String tampered = BODY.replace("227.59", "0.01");
        assertThat(GATEWAY.verify(tampered, signature)).isFalse();
    }

    @Test
    @DisplayName("没有签名直接拒绝")
    void 缺签名验签失败() {
        assertThat(GATEWAY.verify(BODY, null)).isFalse();
        assertThat(GATEWAY.verify(BODY, "")).isFalse();
    }

    @Test
    @DisplayName("回调报文能解析成 snake_case 字段")
    void 解析回调报文() {
        var payload = GATEWAY.parse(BODY);
        assertThat(payload.paymentNumber()).isEqualTo("PY1");
        assertThat(payload.providerTradeNo()).isEqualTo("MOCK1");
        assertThat(payload.amount()).isEqualByComparingTo("227.59");
        assertThat(payload.status()).isEqualTo("SUCCESS");
    }
}