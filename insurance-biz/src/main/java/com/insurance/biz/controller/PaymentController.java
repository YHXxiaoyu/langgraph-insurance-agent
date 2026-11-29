package com.insurance.biz.controller;

import com.insurance.biz.common.domain.R;
import com.insurance.biz.config.OpenApiConfig;
import com.insurance.biz.domain.dto.CreatePaymentDTO;
import com.insurance.biz.domain.vo.PaymentVO;
import com.insurance.biz.service.IPaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "支付", description = "创建支付单、模拟收银台、接收渠道回调")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final IPaymentService paymentService;

    @Operation(summary = "创建支付单", description = "金额取自订单；同一订单已有待支付单时直接复用")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public R<PaymentVO> create(@Valid @RequestBody CreatePaymentDTO dto) {
        return R.ok(paymentService.create(dto.orderId()));
    }

    @Operation(summary = "模拟收银台支付", description = "模拟渠道侧支付成功，内部会构造签名回调并走真实回调逻辑")
    @PostMapping("/{paymentNumber}/mock-pay")
    public R<PaymentVO> mockPay(
            @Parameter(description = "支付单号") @PathVariable String paymentNumber) {
        return R.ok(paymentService.mockPay(paymentNumber));
    }

    /**
     * 渠道回调入口。
     * <p>
     * 这个接口没有用户 JWT，靠 X-Pay-Signature 验签；在 SecurityConfig 里单独放行。
     */
    @Operation(summary = "支付渠道回调", description = "验签 → 幂等 → 更新支付单 → 推进订单")
    @PostMapping(value = "/callback", consumes = MediaType.APPLICATION_JSON_VALUE)
    public R<Void> callback(
            @RequestBody String rawBody,
            @RequestHeader("X-Pay-Signature") String signature) {
        paymentService.handleCallback(rawBody, signature);
        return R.ok();
    }
}