package com.insurance.biz.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.insurance.biz.common.domain.PageVO;
import com.insurance.biz.domain.dto.CreateDirectOrderDTO;
import com.insurance.biz.domain.dto.CreateOrderDTO;
import com.insurance.biz.domain.po.Order;
import com.insurance.biz.domain.vo.OrderVO;

/** 投保订单相关业务。 */
public interface IOrderService extends IService<Order> {

    /** 从方案明细下单，状态为待支付；重复下单返回同一张订单 */
    OrderVO create(CreateOrderDTO dto);

    /** 直接投保下单：产品 + 试算报价，不经过方案；重复下单返回同一张订单 */
    OrderVO createDirect(CreateDirectOrderDTO dto);

    /**
     * 支付前校验：订单归属、状态、报价有效期。
     * 通过后返回订单实体，供支付域创建支付单使用。
     */
    Order preparePayment(String orderId);

    /**
     * 支付回调确认成功后推进订单：发保单并标记已支付。
     * 由支付域在回调事务里调用，重复调用幂等。
     *
     * @param orderId       订单 id
     * @param paymentNumber 支付单号，写入 orders.confirmation_id
     */
    OrderVO markPaid(String orderId, String paymentNumber);

    /** 取消：只有待支付订单能取消；取消后释放幂等键并关闭待支付单 */
    OrderVO cancel(String orderId);

    /** 当前用户的订单列表，按下单时间倒序，分页返回 */
    PageVO<OrderVO> listMine(int page, int pageSize);

    /** 当前用户的订单详情，不存在或不属于自己都抛 404 */
    OrderVO getMine(String orderId);
}