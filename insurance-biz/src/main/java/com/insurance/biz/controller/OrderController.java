package com.insurance.biz.controller;

import com.insurance.biz.common.domain.PageVO;
import com.insurance.biz.common.domain.R;
import com.insurance.biz.config.OpenApiConfig;
import com.insurance.biz.domain.dto.CreateDirectOrderDTO;
import com.insurance.biz.domain.dto.CreateOrderDTO;
import com.insurance.biz.domain.vo.OrderVO;
import com.insurance.biz.service.IOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "投保订单", description = "下单 → 支付；支付由支付域完成，只能操作自己名下的订单")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class OrderController {

    private final IOrderService orderService;

    @Operation(summary = "下单", description = "从方案明细创建待支付订单；同一方案同一批明细重复下单返回同一张")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public R<OrderVO> create(@Valid @RequestBody CreateOrderDTO dto) {
        return R.ok(orderService.create(dto));
    }

    @Operation(summary = "直接投保下单",
            description = "不经过方案，按产品 + 试算报价下单；同一产品同一份报价重复下单返回同一张")
    @PostMapping("/direct")
    @ResponseStatus(HttpStatus.CREATED)
    public R<OrderVO> createDirect(@Valid @RequestBody CreateDirectOrderDTO dto) {
        return R.ok(orderService.createDirect(dto));
    }

    @Operation(summary = "取消订单", description = "只有待支付的订单能取消；取消后释放幂等键并关闭待支付单")
    @PostMapping("/{id}/cancel")
    public R<OrderVO> cancel(@Parameter(description = "订单 ID") @PathVariable String id) {
        return R.ok(orderService.cancel(id));
    }

    @Operation(summary = "我的订单", description = "按下单时间倒序，分页；默认每页 10 条，最大 50")
    @GetMapping
    public R<PageVO<OrderVO>> list(
            @Parameter(description = "页码，从 1 开始")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页条数")
            @RequestParam(defaultValue = "10") int pageSize) {
        return R.ok(orderService.listMine(page, pageSize));
    }

    @Operation(summary = "订单详情", description = "别人的订单返回 404，与「不存在」表现一致")
    @GetMapping("/{id}")
    public R<OrderVO> detail(@Parameter(description = "订单 ID") @PathVariable String id) {
        return R.ok(orderService.getMine(id));
    }
}