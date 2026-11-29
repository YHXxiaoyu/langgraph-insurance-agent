package com.insurance.biz.domain.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 理赔状态流水。对应 claim_status_logs 表。
 * <p>
 * 每次状态变化都留一条：谁、从什么状态、到什么状态、理由。
 * 用户质疑"为什么拒赔"时，审核端的每一次操作都能查回来。
 */
@Data
@TableName("claim_status_logs")
public class ClaimStatusLog {

    @TableId(type = IdType.INPUT)
    private String id;

    private String claimId;

    /** 初始提交记 none */
    private String fromStatus;

    private String toStatus;

    /** 操作人；用户提交时就是用户本人 */
    private Long operatorId;

    private String note;

    private LocalDateTime createdAt;
}