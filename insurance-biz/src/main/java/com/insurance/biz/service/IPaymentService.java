package com.insurance.biz.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.insurance.biz.domain.po.Payment;
import com.insurance.biz.domain.vo.PaymentVO;

/** 支付相关业务。 */
public interface IPaymentService extends IService<Payment> {

    /** 为订单创建支付单；同一订单已有待支付单时直接复用 */
    PaymentVO create(String orderId);

    /** 模拟用户在渠道侧完成支付，内部构造签名回调并走真实回调逻辑 */
    PaymentVO mockPay(String paymentNumber);

    /** 渠道回调：验签 → 幂等 → 更新支付单 → 推进订单 */
    void handleCallback(String rawBody, String signature);
}