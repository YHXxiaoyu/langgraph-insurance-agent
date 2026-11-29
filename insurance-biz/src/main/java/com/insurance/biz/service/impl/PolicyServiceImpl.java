package com.insurance.biz.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.insurance.biz.common.domain.PageVO;
import com.insurance.biz.common.domain.Paging;
import com.insurance.biz.common.exception.NotFoundException;
import com.insurance.biz.domain.po.InsurancePlanItem;
import com.insurance.biz.domain.po.Policy;
import com.insurance.biz.domain.po.Product;
import com.insurance.biz.domain.vo.PolicyVO;
import com.insurance.biz.mapper.PolicyMapper;
import com.insurance.biz.mapper.ProductMapper;
import com.insurance.biz.service.IPolicyService;
import com.insurance.biz.utils.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PolicyServiceImpl extends ServiceImpl<PolicyMapper, Policy>
        implements IPolicyService {

    /** policies.status 的取值 */
    private static final String STATUS_ACTIVE = "active";
    private static final String STATUS_EXPIRED = "expired";

    /** 保单号里的日期段 */
    private static final DateTimeFormatter NUMBER_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final ProductMapper productMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PolicyVO issueForPlanItem(Long userId, InsurancePlanItem item,
                                     Map<String, Object> insuredProfile) {
        // 方案项 id 直接作为来源键。历史保单的主键就是这样算出来的，
        // 所以这里不能加前缀，否则老保单会"查不到"，变成重复发单
        return issue(userId, item.getProductId(), item.getId(), insuredProfile);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PolicyVO issueForOrder(Long userId, String orderId, Long productId,
                                  Map<String, Object> insuredProfile) {
        // 直接投保没有方案项，用"订单 id + 产品 id"作为来源键：
        // 同一订单重复支付、并发支付都只会得到同一张保单
        return issue(userId, productId, "order:" + orderId + ":" + productId, insuredProfile);
    }

    /**
     * 发保单的唯一入口。
     * <p>
     * sourceKey 决定主键：同一个 sourceKey 永远算出同一个 policyId。
     * 所以"先查再插"只是快路径，真正兜底的是主键唯一索引 ——
     * 两个请求同时通过检查时，只有一个能插进去。
     */
    private PolicyVO issue(Long userId, Long productId, String sourceKey,
                           Map<String, Object> insuredProfile) {
        String policyId = policyIdOf(sourceKey);
        Policy existing = getById(policyId);
        if (existing != null) {
            // 已经发过：重复支付、网络重试、用户连点都会走这里
            return toVO(existing);
        }

        LocalDateTime effectiveAt = LocalDateTime.now().withNano(0);
        Policy policy = new Policy();
        policy.setId(policyId);
        policy.setUserId(userId);
        policy.setProductId(productId);
        // 被保人信息在出单时定格：之后订单或账号资料再改，也不影响这张保单
        policy.setInsuredProfile(insuredProfile);
        policy.setPolicyNumber(policyNumber(policyId, effectiveAt));
        policy.setStatus(STATUS_ACTIVE);
        policy.setEffectiveAt(effectiveAt);
        // TODO(费率/条款): products 表还没有保障期限字段，先统一按 1 年期。
        //  接入费率表/条款解析后，改成按产品配置计算
        policy.setExpiresAt(effectiveAt.plusYears(1));

        try {
            save(policy);
        } catch (DuplicateKeyException e) {
            // 并发：另一个请求先插进去了，把已有记录读出来返回即可
            return toVO(getById(policyId));
        }

        // created_at / updated_at 是数据库默认值，回查一次才拿得到
        return toVO(getById(policyId));
    }

    @Override
    public PageVO<PolicyVO> listMine(int page, int pageSize) {
        Long userId = UserContext.getUserId();

        // 1.懒更新到期状态：已经过了失效时间但还标着 active 的，顺手改成 expired。
        //   项目里没有定时任务，放在查询前做，用户一打开「我的保单」看到的就是准确状态。
        //   只更新本人数据，不会扫全表
        lambdaUpdate()
                .eq(Policy::getUserId, userId)
                .eq(Policy::getStatus, STATUS_ACTIVE)
                .lt(Policy::getExpiresAt, LocalDateTime.now())
                .set(Policy::getStatus, STATUS_EXPIRED)
                .update();

        // 2.按生效时间倒序分页：最近买的排在最前面
        Page<Policy> result = lambdaQuery()
                .eq(Policy::getUserId, userId)
                .orderByDesc(Policy::getEffectiveAt)
                .page(new Page<>(Paging.page(page), Paging.size(pageSize)));

        return PageVO.of(result, toVOs(result.getRecords()));
    }

    @Override
    public PolicyVO getMine(String policyId) {
        // 查询条件同时带 id 和 userId：别人的保单在这里就是"查不到"，
        // 不会泄露"这个 id 存在"这件事
        Policy policy = lambdaQuery()
                .eq(Policy::getId, policyId)
                .eq(Policy::getUserId, UserContext.getUserId())
                .one();
        if (policy == null) {
            throw new NotFoundException("保单不存在");
        }
        return toVO(policy);
    }

    /**
     * 由来源键派生保单主键。
     * <p>
     * 用的是 name-based UUID（同一个输入永远得到同一个 UUID），而不是 randomUUID ——
     * 幂等就靠这一点。加 "policy:" 前缀是为了和直接用业务 id 生成的主键区分开，
     * 避免将来撞上。
     */
    private String policyIdOf(String sourceKey) {
        return UUID.nameUUIDFromBytes(("policy:" + sourceKey).getBytes(StandardCharsets.UTF_8))
                .toString();
    }

    /**
     * 生成给用户看的保单号，格式：AH + 生效日期 + 主键前 10 位。
     * 例：AH20261126A1B2C3D4E5。主键本身唯一，所以这个号也唯一。
     */
    private String policyNumber(String policyId, LocalDateTime effectiveAt) {
        String compact = policyId.replace("-", "").substring(0, 10).toUpperCase(Locale.ROOT);
        return "AH" + NUMBER_DATE.format(effectiveAt) + compact;
    }

    /** 单条转 VO：查一次产品表 */
    private PolicyVO toVO(Policy policy) {
        Product product = policy.getProductId() == null
                ? null
                : productMapper.selectById(policy.getProductId());
        return PolicyVO.from(policy, product);
    }

    /** 列表转 VO：一次查完全部产品，避免每条保单查一次库 */
    private List<PolicyVO> toVOs(List<Policy> policies) {
        if (policies.isEmpty()) {
            return List.of();
        }
        Map<Long, Product> productMap = productMapper.selectList(
                        Wrappers.<Product>lambdaQuery().in(
                                Product::getId,
                                policies.stream().map(Policy::getProductId).distinct().toList()))
                .stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));

        return policies.stream()
                .map(policy -> PolicyVO.from(policy, productMap.get(policy.getProductId())))
                .toList();
    }
}