package com.insurance.biz.domain.vo;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.insurance.biz.domain.po.ClaimStatusLog;
import com.insurance.biz.domain.po.User;

import java.time.LocalDateTime;

/** 理赔状态流水出参。 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ClaimStatusLogVO(
        String fromStatus,
        String toStatus,
        Long operatorId,
        String operatorName,
        String note,
        LocalDateTime createdAt
) {

    public static ClaimStatusLogVO from(ClaimStatusLog log, User operator) {
        String name = null;
        if (operator != null) {
            name = operator.getDisplayName() == null || operator.getDisplayName().isBlank()
                    ? operator.getUsername()
                    : operator.getDisplayName();
        }
        return new ClaimStatusLogVO(
                log.getFromStatus(),
                log.getToStatus(),
                log.getOperatorId(),
                name,
                log.getNote(),
                log.getCreatedAt());
    }
}