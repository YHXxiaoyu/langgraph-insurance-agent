package com.insurance.biz.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.insurance.biz.common.domain.PageVO;
import com.insurance.biz.domain.po.Notification;
import com.insurance.biz.domain.vo.NotificationVO;
import com.insurance.biz.domain.vo.UnreadCountVO;

/** 站内信相关业务。 */
public interface INotificationService extends IService<Notification> {

    /**
     * 写一条通知。由业务事件调用（理赔状态变化、出单），
     * 和事件本身在同一个事务里。
     */
    void notify(Long userId, String type, String title, String content,
                String refType, String refId);

    /** 当前用户的通知，按创建时间倒序，分页 */
    PageVO<NotificationVO> listMine(int page, int pageSize);

    /** 当前用户的未读数量 */
    UnreadCountVO unreadCount();

    /** 标记一条已读；不属于自己或已读都静默忽略 */
    void markRead(String notificationId);

    /** 全部标记已读 */
    void markAllRead();
}
