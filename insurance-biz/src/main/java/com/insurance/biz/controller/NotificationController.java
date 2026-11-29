package com.insurance.biz.controller;

import com.insurance.biz.common.domain.PageVO;
import com.insurance.biz.common.domain.R;
import com.insurance.biz.config.OpenApiConfig;
import com.insurance.biz.domain.vo.NotificationVO;
import com.insurance.biz.domain.vo.UnreadCountVO;
import com.insurance.biz.service.INotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "站内信", description = "理赔状态变化、出单等事件的通知；只能查看自己的")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final INotificationService notificationService;

    @Operation(summary = "我的通知", description = "按创建时间倒序，分页")
    @GetMapping
    public R<PageVO<NotificationVO>> list(
            @Parameter(description = "页码，从 1 开始")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页条数")
            @RequestParam(defaultValue = "10") int pageSize) {
        return R.ok(notificationService.listMine(page, pageSize));
    }

    @Operation(summary = "未读数量", description = "头部铃铛的徽标用")
    @GetMapping("/unread-count")
    public R<UnreadCountVO> unreadCount() {
        return R.ok(notificationService.unreadCount());
    }

    @Operation(summary = "标记已读", description = "别人的通知或已读的都静默忽略")
    @PostMapping("/{id}/read")
    public R<Void> markRead(@Parameter(description = "通知 ID") @PathVariable String id) {
        notificationService.markRead(id);
        return R.ok();
    }

    @Operation(summary = "全部已读")
    @PostMapping("/read-all")
    public R<Void> markAllRead() {
        notificationService.markAllRead();
        return R.ok();
    }
}
