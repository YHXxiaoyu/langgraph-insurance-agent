package com.insurance.biz.domain.vo;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.insurance.biz.domain.po.Notification;

import java.time.LocalDateTime;

/** 站内信出参。 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record NotificationVO(
        String id,
        String type,
        String title,
        String content,
        String refType,
        String refId,
        boolean read,
        LocalDateTime readAt,
        LocalDateTime createdAt
) {

    public static NotificationVO from(Notification notification) {
        return new NotificationVO(
                notification.getId(),
                notification.getType(),
                notification.getTitle(),
                notification.getContent(),
                notification.getRefType(),
                notification.getRefId(),
                notification.getReadAt() != null,
                notification.getReadAt(),
                notification.getCreatedAt());
    }
}
