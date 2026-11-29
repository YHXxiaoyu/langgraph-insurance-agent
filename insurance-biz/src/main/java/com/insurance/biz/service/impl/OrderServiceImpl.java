package com.insurance.biz.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.insurance.biz.common.domain.PageVO;
import com.insurance.biz.common.domain.Paging;
import com.insurance.biz.common.exception.BadRequestException;
import com.insurance.biz.common.exception.NotFoundException;
import com.insurance.biz.domain.dto.CreateDirectOrderDTO;
import com.insurance.biz.domain.dto.CreateOrderDTO;
import com.insurance.biz.domain.po.Order;
import com.insurance.biz.domain.po.OrderItem;
import com.insurance.biz.domain.po.Payment;
import com.insurance.biz.domain.vo.MarkInsuredVO;
import com.insurance.biz.domain.vo.OrderVO;
import com.insurance.biz.domain.vo.PlanItemVO;
import com.insurance.biz.domain.vo.PlanVO;
import com.insurance.biz.domain.vo.PolicyVO;
import com.insurance.biz.domain.vo.PremiumQuoteVO;
import com.insurance.biz.mapper.OrderMapper;
import com.insurance.biz.mapper.PaymentMapper;
import com.insurance.biz.service.IInsurancePlanService;
import com.insurance.biz.service.INotificationService;
import com.insurance.biz.service.IOrderService;
import com.insurance.biz.service.IPolicyService;
import com.insurance.biz.service.IPremiumQuoteService;
import com.insurance.biz.utils.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.DigestUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrderServiceImpl extends ServiceImpl<OrderMapper, Order> implements IOrderService {

    /** orders.status 的取值 */
    private static final String STATUS_PENDING_PAYMENT = "pending_payment";
    private static final String STATUS_PAID = "paid";
    private static final String STATUS_COMPLETED = "completed";
    private static final String STATUS_CANCELLED = "cancelled";

    /** payments.status 里"待支付 / 已关闭"的值，关单时要用 */
    private static final String PAYMENT_PENDING = "pending";
    private static final String PAYMENT_CLOSED = "closed";

    /** insurance_plan_items.status 里"已投保"的值，和方案域保持一致 */
    private static final String ITEM_INSURED = "insured";

    /** 订单号里的时间段，精确到秒 */
    private static final DateTimeFormatter NUMBER_TIME =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final IInsurancePlanService planService;
    private final IPremiumQuoteService quoteService;
    private final IPolicyService policyService;
    private final PaymentMapper paymentMapper;
    private final INotificationService notificationService;

    /** 待支付订单超过多少分钟自动关单 */
    @Value("${payment.timeout-minutes:30}")
    private long timeoutMinutes;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderVO create(CreateOrderDTO dto) {
        Long userId = UserContext.getUserId();

        // 1.方案必须是自己的。getMine 内部带 userId 条件，别人的方案在这一步就是 404
        PlanVO plan = planService.getMine(dto.planId());

        // 2.把方案明细做成"按 id 一查即得"，下面校验和取价都靠它
        Map<String, PlanItemVO> itemById = plan.items().stream()
                .collect(Collectors.toMap(PlanItemVO::id, Function.identity()));

        List<String> itemIds = dto.itemIds().stream().distinct().toList();

        // 3.有试算就先把试算记录取出来：校验归属（getMine 自带 404）、有效期、产品对得上
        PremiumQuoteVO quote = resolveQuote(dto.quoteId(), itemIds);

        List<OrderItem> items = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (String itemId : itemIds) {
            PlanItemVO item = itemById.get(itemId);
            if (item == null) {
                throw new BadRequestException("方案项不属于该方案：" + itemId);
            }
            if (ITEM_INSURED.equals(item.status())) {
                throw new BadRequestException("该产品已投保，无需重复下单");
            }

            BigDecimal premium;
            if (quote != null) {
                // 试算价优先：这是用户刚才看到、并同意支付的那个数
                if (!quote.productId().equals(item.productId())) {
                    throw new BadRequestException("试算报价与所选产品不一致");
                }
                premium = quote.totalPremium();
            } else {
                // 没走试算时退回方案项里的预算估计，属于"旧路径"，以后会收掉
                premium = item.annualPremiumBudget() == null
                        ? BigDecimal.ZERO
                        : item.annualPremiumBudget();
            }

            items.add(new OrderItem(
                    plan.id(),
                    item.id(),
                    item.productId(),
                    item.productName(),
                    premium,
                    item.priority()));
            total = total.add(premium);
        }

        // 4.幂等：同一用户 + 同一方案 + 同一批明细 + 同一份试算，算出来的键是一样的。
        //   把试算 id 也算进去，是因为换了参数重新试算后价格变了，应该允许生成新订单
        String key = idempotencyKey(userId, plan.id(), itemIds,
                quote == null ? null : quote.id());
        Order existing = lambdaQuery().eq(Order::getIdempotencyKey, key).one();
        if (existing != null) {
            return toVO(existing);
        }

        // 5.组装订单
        String orderId = UUID.randomUUID().toString();
        Order order = new Order();
        order.setId(orderId);
        order.setUserId(userId);
        order.setThreadId(dto.threadId());
        order.setOrderNumber(orderNumber(orderId));
        // 被保人信息随订单落一份快照，出单时再复制到保单
        order.setInsuredProfile(dto.insured().toMap());
        order.setItems(items);
        order.setTotalPremium(total);
        order.setStatus(STATUS_PENDING_PAYMENT);
        order.setRecommendationSnapshot(Map.of(
                "plan_id", plan.id(),
                "plan_name", String.valueOf(plan.planName()),
                "summary", String.valueOf(plan.summary())));
        order.setQuoteIds(quote == null ? List.of() : List.of(quote.id()));
        order.setIdempotencyKey(key);
        order.setIdempotencyFingerprint(key);

        try {
            save(order);
        } catch (DuplicateKeyException e) {
            // 并发：两个人同时点了下单，另一个先插进去了，返回它的那单
            return toVO(lambdaQuery().eq(Order::getIdempotencyKey, key).one());
        }

        // 6.created_at / updated_at 是数据库默认值，回查一次才拿得到
        return toVO(getById(orderId));
    }

    /**
     * 直接投保：产品 + 试算报价，不经过 AI 方案。
     * <p>
     * 和方案下单共用同一张 orders 表：订单项里 planId / planItemId 为空，
     * 支付时靠这一点区分"要不要回写方案项"。这样两条入口只需要一套支付、取消、列表逻辑。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderVO createDirect(CreateDirectOrderDTO dto) {
        Long userId = UserContext.getUserId();

        // 1.试算记录必须是自己的（getMine 自带 404），并且还没过期
        PremiumQuoteVO quote = quoteService.getMine(dto.quoteId());
        if (quote.expiresAt() == null || quote.expiresAt().isBefore(LocalDateTime.now())) {
            throw new BadRequestException("试算报价已过期，请重新试算");
        }

        // 2.报价和产品必须对得上：防止拿 A 产品的低价报价去买 B 产品
        if (!dto.productId().equals(quote.productId())) {
            throw new BadRequestException("试算报价与所选产品不一致");
        }

        // 3.幂等：同一用户 + 同一产品 + 同一份试算 = 同一张订单
        String key = directIdempotencyKey(userId, dto.productId(), quote.id());
        Order existing = lambdaQuery().eq(Order::getIdempotencyKey, key).one();
        if (existing != null) {
            return toVO(existing);
        }

        // 4.合成一条订单项。没有方案，planId / planItemId 留空；
        //   priority 给 0，订单卡片按数组顺序展示，这一项本来就只有一个
        OrderItem item = new OrderItem(
                null,
                null,
                quote.productId(),
                quote.productName(),
                quote.totalPremium(),
                0);

        // 5.组装订单：没有方案快照，改成记录"这单来自直接投保"，
        //   订单详情能看到来源，排查时也不用猜
        String orderId = UUID.randomUUID().toString();
        Order order = new Order();
        order.setId(orderId);
        order.setUserId(userId);
        order.setThreadId(dto.threadId());
        order.setOrderNumber(orderNumber(orderId));
        // 被保人信息随订单落一份快照，出单时再复制到保单
        order.setInsuredProfile(dto.insured().toMap());
        order.setItems(List.of(item));
        order.setTotalPremium(quote.totalPremium());
        order.setStatus(STATUS_PENDING_PAYMENT);
        order.setRecommendationSnapshot(Map.of(
                "source", "direct",
                "product_id", quote.productId(),
                "product_name", String.valueOf(quote.productName())));
        order.setQuoteIds(List.of(quote.id()));
        order.setIdempotencyKey(key);
        order.setIdempotencyFingerprint(key);

        try {
            save(order);
        } catch (DuplicateKeyException e) {
            return toVO(lambdaQuery().eq(Order::getIdempotencyKey, key).one());
        }

        return toVO(getById(orderId));
    }

    @Override
    public Order preparePayment(String orderId) {
        // 1.订单必须是自己的
        Order order = requireOwned(orderId);

        // 2.只有待支付订单能发起支付
        if (!STATUS_PENDING_PAYMENT.equals(order.getStatus())) {
            throw new BadRequestException("订单当前状态为 " + order.getStatus() + "，不能支付");
        }

        // 3.报价过期就不能付：价格可能已经变了。
        //   待支付订单可能放几天，试算的 24 小时有效期早就过了
        if (order.getQuoteIds() != null && !order.getQuoteIds().isEmpty()) {
            PremiumQuoteVO quote = quoteService.getMine(order.getQuoteIds().get(0));
            if (quote.expiresAt() == null || quote.expiresAt().isBefore(LocalDateTime.now())) {
                throw new BadRequestException("试算报价已过期，请重新下单");
            }
        }
        return order;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderVO markPaid(String orderId, String paymentNumber) {
        // 1.这里是回调调用，没有 SecurityContext，所以不按 userId 过滤；
        //   调用方已经通过支付单确定了归属
        Order order = getById(orderId);
        if (order == null) {
            throw new NotFoundException("订单不存在");
        }

        // 2.幂等：已经付过就直接返回，不会重复发保单
        if (STATUS_PAID.equals(order.getStatus())
                || STATUS_COMPLETED.equals(order.getStatus())) {
            return toVO(order);
        }
        if (!STATUS_PENDING_PAYMENT.equals(order.getStatus())) {
            throw new BadRequestException("订单当前状态为 " + order.getStatus() + "，不能完成支付");
        }

        // 3.发保单。两条入口在这里合流：
        //   - 方案订单：标记方案项已投保（内部同时发保单）
        //   - 直接投保：planItemId 为空，直接按订单发保单
        List<String> policyNumbers = new ArrayList<>();
        for (OrderItem item : order.getItems()) {
            if (item.getPlanItemId() == null) {
                PolicyVO policy = policyService.issueForOrder(
                        order.getUserId(), order.getId(), item.getProductId(),
                        order.getInsuredProfile());
                if (policy.policyNumber() != null) {
                    policyNumbers.add(policy.policyNumber());
                }
            } else {
                MarkInsuredVO result = planService.markItemInsured(
                        item.getPlanId(), item.getPlanItemId(), order.getInsuredProfile());
                if (result.policy() != null && result.policy().policyNumber() != null) {
                    policyNumbers.add(result.policy().policyNumber());
                }
            }
        }

        // 4.把订单推进到已支付，同时记下支付确认号。
        //   只带 id + 状态 + 确认号，让数据库的 ON UPDATE 生效
        Order update = new Order();
        update.setId(orderId);
        update.setStatus(STATUS_PAID);
        update.setConfirmationId(paymentNumber);
        updateById(update);

        // 5.给用户发一条出单通知，和订单、保单在同一个事务里
        if (!policyNumbers.isEmpty()) {
            notificationService.notify(order.getUserId(), "policy", "保单已生效",
                    "保单 " + String.join("、", policyNumbers) + " 已生效，可在「我的保单」查看。",
                    "order", orderId);
        }

        return toVO(getById(orderId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderVO cancel(String orderId) {
        Order order = requireOwned(orderId);
        String status = order.getStatus();

        // 已经取消过就直接返回：和支付一样，重复操作不产生副作用
        if (STATUS_CANCELLED.equals(status)) {
            return toVO(order);
        }
        if (!STATUS_PENDING_PAYMENT.equals(status)) {
            throw new BadRequestException("订单当前状态为 " + status + "，不能取消");
        }

        // 幂等键显式置空：MySQL 唯一索引允许多个 NULL，这样一来
        // 用户取消后重新下单（同一方案 + 同一份试算）不会被这张废单挡住。
        // 注意不能用 updateById：MyBatis-Plus 默认忽略 null 字段，写不进去
        lambdaUpdate()
                .eq(Order::getId, orderId)
                .eq(Order::getStatus, STATUS_PENDING_PAYMENT)
                .set(Order::getStatus, STATUS_CANCELLED)
                .set(Order::getIdempotencyKey, null)
                .update();

        // 关掉还挂着的支付单：否则用户取消之后，渠道回调又把订单拉回已支付
        closePendingPayments(orderId);

        return toVO(getById(orderId));
    }

    /**
     * 待支付订单超时关单。
     * <p>
     * 没有它，用户下完单不付钱，订单和幂等键会一直占着；
     * "下单 30 分钟不付自动取消"本来就是交易系统的基本规则。
     * 这里用定时扫描而不是延迟队列：当前规模不需要额外中间件。
     */
    @Scheduled(fixedDelayString = "${payment.close-interval-ms:60000}")
    @Transactional(rollbackFor = Exception.class)
    public void closeExpiredOrders() {
        LocalDateTime deadline = LocalDateTime.now().minusMinutes(timeoutMinutes);
        List<Order> expired = lambdaQuery()
                .eq(Order::getStatus, STATUS_PENDING_PAYMENT)
                .lt(Order::getCreatedAt, deadline)
                .last("LIMIT 50")
                .list();

        for (Order order : expired) {
            // 条件更新：如果用户刚好在这期间付了款，这里会改不动，跳过即可
            boolean closed = lambdaUpdate()
                    .eq(Order::getId, order.getId())
                    .eq(Order::getStatus, STATUS_PENDING_PAYMENT)
                    .set(Order::getStatus, STATUS_CANCELLED)
                    .set(Order::getIdempotencyKey, null)
                    .update();
            if (closed) {
                closePendingPayments(order.getId());
            }
        }
    }

    @Override
    public PageVO<OrderVO> listMine(int page, int pageSize) {
        // page(...) 会先 COUNT 总数、再按 LIMIT 取当前页；
        // 参数在 Paging 里收敛，避免前端传负数或超大 size
        Page<Order> result = lambdaQuery()
                .eq(Order::getUserId, UserContext.getUserId())
                .orderByDesc(Order::getCreatedAt)
                .page(new Page<>(Paging.page(page), Paging.size(pageSize)));

        return PageVO.of(result, result.getRecords().stream().map(this::toVO).toList());
    }

    @Override
    public OrderVO getMine(String orderId) {
        return toVO(requireOwned(orderId));
    }

    /** 把订单下还挂着的支付单一起关掉 */
    private void closePendingPayments(String orderId) {
        paymentMapper.update(null, Wrappers.<Payment>lambdaUpdate()
                .eq(Payment::getOrderId, orderId)
                .eq(Payment::getStatus, PAYMENT_PENDING)
                .set(Payment::getStatus, PAYMENT_CLOSED));
    }

    /**
     * 取试算记录并校验能否用于下单；没传 quoteId 时返回 null。
     * <p>
     * 一次试算只对应一个产品，所以引用试算时只能买一项 —— 这条限制让"价格来源"
     * 始终只有一个，不会出现"一单里有的按试算、有的按预算"这种说不清的情况。
     */
    private PremiumQuoteVO resolveQuote(String quoteId, List<String> itemIds) {
        if (quoteId == null || quoteId.isBlank()) {
            return null;
        }
        if (itemIds.size() != 1) {
            throw new BadRequestException("引用试算报价时，一次只能投保一个产品");
        }
        PremiumQuoteVO quote = quoteService.getMine(quoteId);
        if (quote.expiresAt() == null || quote.expiresAt().isBefore(LocalDateTime.now())) {
            throw new BadRequestException("试算报价已过期，请重新试算");
        }
        return quote;
    }

    /** 取订单并校验归属：别人的订单在 SQL 层就查不到 */
    private Order requireOwned(String orderId) {
        Order order = lambdaQuery()
                .eq(Order::getId, orderId)
                .eq(Order::getUserId, UserContext.getUserId())
                .one();
        if (order == null) {
            throw new NotFoundException("订单不存在");
        }
        return order;
    }

    /**
     * 幂等键 = MD5(用户 id | 方案 id | 排序后的明细 id | 试算 id)。
     * <p>
     * 明细先排序再拼，是为了让"先选 A 再选 B"和"先选 B 再选 A"得到同一个键 ——
     * 否则用户换个顺序点，就会多出一张订单。试算 id 进键，是为了让"重新试算后价格变了"
     * 能生成新订单，而不是被旧订单挡住。
     */
    private String idempotencyKey(Long userId, String planId, List<String> itemIds, String quoteId) {
        String raw = userId + "|" + planId + "|"
                + itemIds.stream().sorted().collect(Collectors.joining(","))
                + "|" + (quoteId == null ? "" : quoteId);
        return DigestUtils.md5DigestAsHex(raw.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 直接投保的幂等键 = MD5(用户 id | direct | 产品 id | 试算 id)。
     * <p>
     * 单独一个方法而不是复用方案那个：加 "direct" 段后两种来源的键永远不会撞，
     * 排查线上"为什么被判成重复"时也能一眼看出是哪种入口。
     */
    private String directIdempotencyKey(Long userId, Long productId, String quoteId) {
        String raw = userId + "|direct|" + productId + "|" + quoteId;
        return DigestUtils.md5DigestAsHex(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** 订单号：OD + 下单时间 + 主键前 6 位。主键唯一，所以订单号也唯一 */
    private String orderNumber(String orderId) {
        String tail = orderId.replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
        return "OD" + NUMBER_TIME.format(LocalDateTime.now()) + tail;
    }

    /** 下单时的商品名快照已经存在 items 里，这里只做形状转换 */
    private OrderVO toVO(Order order) {
        return new OrderVO(
                order.getId(),
                order.getOrderNumber(),
                order.getStatus(),
                order.getTotalPremium(),
                order.getItems(),
                order.getCreatedAt(),
                order.getUpdatedAt());
    }
}