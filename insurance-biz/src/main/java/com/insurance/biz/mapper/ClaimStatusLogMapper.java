package com.insurance.biz.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.insurance.biz.domain.po.ClaimStatusLog;
import org.apache.ibatis.annotations.Mapper;

/** 理赔状态流水 Mapper。 */
@Mapper
public interface ClaimStatusLogMapper extends BaseMapper<ClaimStatusLog> {
}