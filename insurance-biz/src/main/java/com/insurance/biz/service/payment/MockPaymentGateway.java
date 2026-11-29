package com.insurance.biz.service.payment;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.insurance.biz.common.exception.BadRequestException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * 模拟支付渠道。
 * <p>
 * 它不接真实资金，但把真实渠道最关键的三件事都实现了：
 * 预支付地址、HMAC 回调签名、签名校验。业务侧走的代码路径
 * 和接真实渠道完全一样，换实现类即可。
 */
@Component
public class MockPaymentGateway implements PaymentGateway {

    private static final String CHANNEL = "mock";
    private static final String ALGORITHM = "HmacSHA256";

    private final ObjectMapper objectMapper;
    private final String secret;

    public MockPaymentGateway(
            ObjectMapper objectMapper,
            @Value("${payment.mock-secret:dev-only-mock-secret}") String secret) {
        this.objectMapper = objectMapper;
        this.secret = secret;
    }

    @Override
    public String channel() {
        return CHANNEL;
    }

    @Override
    public String prepayUrl(String paymentNumber) {
        // 前端不会真的跳转，只把它当"有收银台"的占位
        return "/mock-pay?payment_number=" + paymentNumber;
    }

    @Override
    public String sign(String rawBody) {
        return hmacHex(rawBody);
    }

    @Override
    public boolean verify(String rawBody, String signature) {
        if (signature == null || signature.isBlank()) {
            return false;
        }
        // 常量时间比较，避免通过响应时间猜签名
        byte[] expected = sign(rawBody).getBytes(StandardCharsets.UTF_8);
        byte[] actual = signature.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }

    @Override
    public CallbackPayload parse(String rawBody) {
        try {
            return objectMapper.readValue(rawBody, CallbackPayload.class);
        } catch (JsonProcessingException e) {
            throw new BadRequestException("支付回调报文格式错误");
        }
    }

    private String hmacHex(String raw) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("支付签名计算失败", e);
        }
    }
}