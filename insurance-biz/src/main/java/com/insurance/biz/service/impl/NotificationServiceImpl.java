package com.insurance.biz.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.insurance.biz.common.domain.PageVO;
import com.insurance.biz.common.domain.Paging;
import com.insurance.biz.domain.po.Notification;
import com.insurance.biz.domain.vo.NotificationVO;
import com.insurance.biz.domain.vo.UnreadCountVO;
import com.insurance.biz.mapper.NotificationMapper;
import com.insurance.biz.service.INotificationService;
import com.insurance.biz.utils.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationServiceImpl extends ServiceImpl<NotificationMapper, Notification>
        implements INotificationService {

    @Override
    public void notify(Long userId, String type, String title, String content,
                       String refType, String refId) {
        if (userId == null) {
            return;
        }
        Notification notification = new Notification();
        notification.setId(UUID.randomUUID().toString());
        notification.setUserId(userId);
        notification.setType(type);
        notification.setTitle(title);
        notification.setContent(content);
        notification.setRefType(refType);
        notification.setRefId(refId);
        save(notification);
    }

    @Override
    public PageVO<NotificationVO> listMine(int page, int pageSize) {
        Page<Notification> result = lambdaQuery()
                .eq(Notification::getUserId, UserContext.getUserId())
                .orderByDesc(Notification::getCreatedAt)
                .page(new Page<>(Paging.page(page), Paging.size(pageSize)));

        return PageVO.of(result, result.getRecords().stream().map(NotificationVO::from).toList());
    }

    @Override
    public UnreadCountVO unreadCount() {
        long count = lambdaQuery()
                .eq(Notification::getUserId, UserContext.getUserId())
                .isNull(Notification::getReadAt)
                .count();
        return new UnreadCountVO(count);
    }

    @Override
    public void markRead(String notificationId) {
        // 归属写进 WHERE：别人的通知在这里就是 0 行，不会泄露 id 是否存在
        lambdaUpdate()
                .eq(Notification::getId, notificationId)
                .eq(Notification::getUserId, UserContext.getUserId())
                .isNull(Notification::getReadAt)
                .set(Notification::getReadAt, LocalDateTime.now())
                .update();
    }

    @Override
    public void markAllRead() {
        lambdaUpdate()
                .eq(Notification::getUserId, UserContext.getUserId())
                .isNull(Notification::getReadAt)
                .set(Notification::getReadAt, LocalDateTime.now())
                .update();
    }
}
