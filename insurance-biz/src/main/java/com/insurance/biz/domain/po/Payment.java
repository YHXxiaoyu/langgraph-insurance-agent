package com.insurance.biz.domain.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 支付单。对应 payments 表。
 * <p>
 * 一张订单可以有多张支付单（先创建、超时关闭、再重新创建），
 * 但同一时刻最多只有一张 pending。支付成功以渠道回调为准，
 * 订单状态由回调推进，而不是前端点一下就算付了。
 */
@Data
@TableName("payments")
public class Payment {

    /** UUID 字符串 */
    @TableId(type = IdType.INPUT)
    private String id;

    /** 给渠道和用户看的支付单号，数据库唯一 */
    private String paymentNumber;

    /** 关联订单 */
    private String orderId;

    /** 归属用户：前端查询自己的支付单时必须带上 */
    private Long userId;

    /** 支付金额，创建时从订单快照里取 */
    private BigDecimal amount;

    /** 支付渠道：mock / wechat / alipay */
    private String channel;

    /** pending 待支付 / paid 已支付 / closed 已关闭 */
    private String status;

    /** 渠道流水号；回调里带回来，用来对账 */
    private String providerTradeNo;

    private LocalDateTime paidAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
