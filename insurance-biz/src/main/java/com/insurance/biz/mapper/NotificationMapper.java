package com.insurance.biz.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.insurance.biz.domain.po.Notification;
import org.apache.ibatis.annotations.Mapper;

/** 站内信 Mapper。 */
@Mapper
public interface NotificationMapper extends BaseMapper<Notification> {
}
