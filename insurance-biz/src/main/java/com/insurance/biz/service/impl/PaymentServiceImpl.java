package com.insurance.biz.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.insurance.biz.common.exception.BadRequestException;
import com.insurance.biz.common.exception.NotFoundException;
import com.insurance.biz.common.exception.UnauthorizedException;
import com.insurance.biz.domain.po.Order;
import com.insurance.biz.domain.po.Payment;
import com.insurance.biz.domain.vo.PaymentVO;
import com.insurance.biz.mapper.PaymentMapper;
import com.insurance.biz.service.IOrderService;
import com.insurance.biz.service.IPaymentService;
import com.insurance.biz.service.payment.PaymentGateway;
import com.insurance.biz.utils.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentServiceImpl extends ServiceImpl<PaymentMapper, Payment>
        implements IPaymentService {

    /** payments.status 的取值 */
    private static final String STATUS_PENDING = "pending";
    private static final String STATUS_PAID = "paid";
    private static final String STATUS_CLOSED = "closed";

    /** 支付单号里的时间段 */
    private static final DateTimeFormatter NUMBER_TIME =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final IOrderService orderService;
    private final PaymentGateway paymentGateway;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PaymentVO create(String orderId) {
        // 1.订单归属、状态、报价有效期都在订单域校验
        Order order = orderService.preparePayment(orderId);

        // 2.同一订单已经有待支付单就复用，避免用户来回点创建出一堆
        Payment existing = lambdaQuery()
                .eq(Payment::getOrderId, orderId)
                .eq(Payment::getStatus, STATUS_PENDING)
                .one();
        if (existing != null) {
            return toVO(existing);
        }

        // 3.新建支付单。金额从订单快照取，前端不能传
        String paymentId = UUID.randomUUID().toString();
        Payment payment = new Payment();
        payment.setId(paymentId);
        payment.setPaymentNumber(paymentNumber(paymentId));
        payment.setOrderId(order.getId());
        payment.setUserId(order.getUserId());
        payment.setAmount(order.getTotalPremium());
        payment.setChannel(paymentGateway.channel());
        payment.setStatus(STATUS_PENDING);
        save(payment);

        return toVO(getById(paymentId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PaymentVO mockPay(String paymentNumber) {
        // 1.只能支付自己的支付单；别人的单在这一步就是 404
        Payment payment = lambdaQuery()
                .eq(Payment::getPaymentNumber, paymentNumber)
                .eq(Payment::getUserId, UserContext.getUserId())
                .one();
        if (payment == null) {
            throw new NotFoundException("支付单不存在");
        }
        if (STATUS_PAID.equals(payment.getStatus())) {
            return toVO(payment);
        }
        if (STATUS_CLOSED.equals(payment.getStatus())) {
            throw new BadRequestException("支付单已关闭，请重新下单");
        }

        // 2.模拟渠道侧支付成功：构造回调和签名，
        //   然后走与真实渠道回调完全相同的处理逻辑
        String providerTradeNo = "MOCK" + payment.getPaymentNumber();
        String rawBody = callbackBody(payment, providerTradeNo);
        String signature = paymentGateway.sign(rawBody);
        handleCallback(rawBody, signature);

        return toVO(getById(payment.getId()));
    }

    /**
     * 渠道回调处理。
     * <p>
     * 这个方法是支付域的核心：验签、金额核对、幂等、条件更新、推进订单。
     * 真实渠道会重试回调，所以"重复到达不产生副作用"是必须的。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handleCallback(String rawBody, String signature) {
        // 1.先验签。没有签名或签名不对，一律不处理
        if (!paymentGateway.verify(rawBody, signature)) {
            throw new UnauthorizedException("支付回调签名校验失败");
        }

        PaymentGateway.CallbackPayload payload = paymentGateway.parse(rawBody);
        if (!"SUCCESS".equals(payload.status())) {
            log.info("支付回调非成功状态，忽略: {}", payload.status());
            return;
        }

        // 2.回调没有登录态，只能按支付单号定位
        Payment payment = lambdaQuery()
                .eq(Payment::getPaymentNumber, payload.paymentNumber())
                .one();
        if (payment == null) {
            throw new NotFoundException("支付单不存在");
        }
        if (payment.getAmount().compareTo(payload.amount()) != 0) {
            throw new BadRequestException("回调金额与支付单不一致");
        }

        // 3.幂等：已经处理过就直接返回
        if (STATUS_PAID.equals(payment.getStatus())) {
            return;
        }
        if (STATUS_CLOSED.equals(payment.getStatus())) {
            log.warn("支付单已关闭，忽略回调: {}", payload.paymentNumber());
            return;
        }

        // 4.条件更新：只有 pending → paid 才算抢到处理权；
        //   两个回调同时到达时，只有一个能改成功
        boolean updated = lambdaUpdate()
                .eq(Payment::getId, payment.getId())
                .eq(Payment::getStatus, STATUS_PENDING)
                .set(Payment::getStatus, STATUS_PAID)
                .set(Payment::getProviderTradeNo, payload.providerTradeNo())
                .set(Payment::getPaidAt, LocalDateTime.now())
                .update();
        if (!updated) {
            Payment latest = getById(payment.getId());
            if (latest != null && STATUS_PAID.equals(latest.getStatus())) {
                return;
            }
            log.warn("支付单状态已被其它请求修改，忽略回调: {}", payload.paymentNumber());
            return;
        }

        // 5.推进订单：发保单、改订单状态。和支付单更新在同一个事务里，
        //   任何一步失败都整体回滚，渠道重试时可以重新处理
        orderService.markPaid(payment.getOrderId(), payment.getPaymentNumber());
    }

    private PaymentVO toVO(Payment payment) {
        return PaymentVO.from(payment, paymentGateway.prepayUrl(payment.getPaymentNumber()));
    }

    /** 支付单号：PY + 创建时间 + 主键前 6 位 */
    private String paymentNumber(String paymentId) {
        String tail = paymentId.replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
        return "PY" + NUMBER_TIME.format(LocalDateTime.now()) + tail;
    }

    /** 构造 mock 渠道的回调报文；真实渠道里这段由渠道方生成 */
    private String callbackBody(Payment payment, String providerTradeNo) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("payment_number", payment.getPaymentNumber());
        body.put("provider_trade_no", providerTradeNo);
        body.put("amount", payment.getAmount().toPlainString());
        body.put("status", "SUCCESS");
        body.put("paid_at", LocalDateTime.now().toString());
        try {
            return objectMapper.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("构造支付回调失败", e);
        }
    }
}