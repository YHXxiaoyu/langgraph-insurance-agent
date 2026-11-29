package com.insurance.biz.domain.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 站内信。对应 notifications 表。
 * <p>
 * 只服务用户端：理赔状态变化、出单等事件写一条，头部的铃铛显示未读数。
 * 通知和业务事件在同一个事务里写，状态变了通知一定在。
 */
@Data
@TableName("notifications")
public class Notification {

    @TableId(type = IdType.INPUT)
    private String id;

    /** 收件人 */
    private Long userId;

    /** claim_status / policy */
    private String type;

    private String title;

    private String content;

    /** 关联对象类型：claim / order / policy */
    private String refType;

    /** 关联对象 id，前端可以据此跳转 */
    private String refId;

    /** 已读时间；NULL 表示未读 */
    private LocalDateTime readAt;

    private LocalDateTime createdAt;
}
