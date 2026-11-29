package com.insurance.biz.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.insurance.biz.domain.po.Payment;
import org.apache.ibatis.annotations.Mapper;

/** 支付单 Mapper。 */
@Mapper
public interface PaymentMapper extends BaseMapper<Payment> {
}