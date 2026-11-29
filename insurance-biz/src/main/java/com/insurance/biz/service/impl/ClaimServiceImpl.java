package com.insurance.biz.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.insurance.biz.client.AgentClient;
import com.insurance.biz.common.domain.PageVO;
import com.insurance.biz.common.domain.Paging;
import com.insurance.biz.common.exception.BadRequestException;
import com.insurance.biz.common.exception.ConflictException;
import com.insurance.biz.common.exception.NotFoundException;
import com.insurance.biz.domain.dto.ClaimTransitionDTO;
import com.insurance.biz.domain.dto.CreateClaimDTO;
import com.insurance.biz.domain.po.Claim;
import com.insurance.biz.domain.po.ClaimStatusLog;
import com.insurance.biz.domain.po.Policy;
import com.insurance.biz.domain.po.Product;
import com.insurance.biz.domain.po.User;
import com.insurance.biz.domain.vo.AdminClaimVO;
import com.insurance.biz.domain.vo.ClaimMaterialsVO;
import com.insurance.biz.domain.vo.ClaimStatusLogVO;
import com.insurance.biz.domain.vo.ClaimVO;
import com.insurance.biz.mapper.ClaimMapper;
import com.insurance.biz.mapper.ClaimStatusLogMapper;
import com.insurance.biz.mapper.PolicyMapper;
import com.insurance.biz.mapper.ProductMapper;
import com.insurance.biz.mapper.UserMapper;
import com.insurance.biz.service.IClaimService;
import com.insurance.biz.service.INotificationService;
import com.insurance.biz.utils.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.DigestUtils;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ClaimServiceImpl extends ServiceImpl<ClaimMapper, Claim> implements IClaimService {

    /** claims.status 的取值 */
    private static final String STATUS_SUBMITTED = "submitted";
    private static final String STATUS_REVIEWING = "reviewing";
    private static final String STATUS_APPROVED = "approved";
    private static final String STATUS_REJECTED = "rejected";
    private static final String STATUS_PAID = "paid";

    /** 状态流水的起点：用户提交 */
    private static final String STATUS_NONE = "none";

    /** 合法迁移表：不在表里的组合一律 409 */
    private static final Map<String, Set<String>> ALLOWED_TRANSITIONS = Map.of(
            STATUS_SUBMITTED, Set.of(STATUS_REVIEWING, STATUS_REJECTED),
            STATUS_REVIEWING, Set.of(STATUS_APPROVED, STATUS_REJECTED),
            STATUS_APPROVED, Set.of(STATUS_PAID),
            STATUS_PAID, Set.of(),
            STATUS_REJECTED, Set.of());

    /** 保单"保障中"的状态，和保单域保持一致 */
    private static final String POLICY_ACTIVE = "active";

    private static final int LIST_LIMIT = 20;

    private static final DateTimeFormatter NUMBER_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    /** Agent 不可用时的兜底清单，按险种给 */
    private static final Map<String, List<String>> FALLBACK_MATERIALS = Map.of(
            "medical", List.of("住院病历、出院小结", "医疗费用发票原件", "费用明细清单", "身份证件、本人银行卡"),
            "critical_illness", List.of("二级以上医院诊断证明", "病理报告或影像检查报告", "住院病历", "身份证件、本人银行卡"),
            "accident", List.of("事故证明（如交通事故认定书）", "门急诊病历与检查报告", "医疗费用票据", "身份证件、本人银行卡"),
            "life", List.of("死亡证明或户籍注销证明", "受益人与被保险人关系证明", "身份证件、本人银行卡"));

    private final PolicyMapper policyMapper;
    private final ProductMapper productMapper;
    private final AgentClient agentClient;
    private final UserMapper userMapper;
    private final ClaimStatusLogMapper claimStatusLogMapper;
    private final INotificationService notificationService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ClaimVO create(CreateClaimDTO dto) {
        Long userId = UserContext.getUserId();

        // 1.保单必须是自己的：查询条件带 userId，别人的保单在这里就是"查不到"
        Policy policy = policyMapper.selectOne(
                Wrappers.<Policy>lambdaQuery()
                        .eq(Policy::getId, dto.policyId())
                        .eq(Policy::getUserId, userId));
        if (policy == null) {
            throw new NotFoundException("保单不存在");
        }

        // 2.没生效或已过期的保单不能报
        if (!POLICY_ACTIVE.equals(policy.getStatus())) {
            throw new BadRequestException("保单当前状态为 " + policy.getStatus() + "，暂不能申请理赔");
        }
        if (policy.getExpiresAt() != null && policy.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new BadRequestException("保单已过保障期，不能申请理赔");
        }

        // 3.幂等：同一次提交（requestId 相同、内容相同）重复到达时返回已有理赔
        String key = idempotencyKey(userId, dto);
        Claim existing = lambdaQuery().eq(Claim::getIdempotencyKey, key).one();
        if (existing != null) {
            return toVO(existing, policy);
        }

        // 4.落库，状态固定为已提交，后续由审核端推进
        String claimId = UUID.randomUUID().toString();
        Claim claim = new Claim();
        claim.setId(claimId);
        claim.setUserId(userId);
        claim.setPolicyId(policy.getId());
        claim.setProductId(policy.getProductId());
        claim.setClaimNumber(claimNumber(claimId));
        claim.setClaimType(dto.claimType());
        claim.setAmount(dto.amount());
        claim.setDescription(dto.description());
        claim.setStatus(STATUS_SUBMITTED);
        claim.setIdempotencyKey(key);

        try {
            save(claim);
        } catch (DuplicateKeyException e) {
            return toVO(lambdaQuery().eq(Claim::getIdempotencyKey, key).one(), policy);
        }

        // 5.记一条状态流水：none → submitted，并给用户发一条站内信
        writeLog(claimId, STATUS_NONE, STATUS_SUBMITTED, userId, "用户提交报案");
        notificationService.notify(userId, "claim_status", "报案已受理",
                "理赔单 " + claim.getClaimNumber() + " 已提交，等待审核。",
                "claim", claimId);

        // 6.submitted_at 是数据库默认值，回查一次才拿得到
        return toVO(getById(claimId), policy);
    }

    @Override
    public PageVO<ClaimVO> listMine(int page, int pageSize) {
        Page<Claim> result = lambdaQuery()
                .eq(Claim::getUserId, UserContext.getUserId())
                .orderByDesc(Claim::getSubmittedAt)
                .page(new Page<>(Paging.page(page), Paging.size(pageSize)));

        return PageVO.of(result, toVOs(result.getRecords()));
    }

    @Override
    public List<ClaimVO> listByUser(Long userId) {
        return toVOs(lambdaQuery()
                .eq(Claim::getUserId, userId)
                .orderByDesc(Claim::getSubmittedAt)
                .last("LIMIT " + LIST_LIMIT)
                .list());
    }

    @Override
    public ClaimVO getMine(String claimId) {
        Claim claim = lambdaQuery()
                .eq(Claim::getId, claimId)
                .eq(Claim::getUserId, UserContext.getUserId())
                .one();
        if (claim == null) {
            throw new NotFoundException("理赔记录不存在");
        }
        Policy policy = claim.getPolicyId() == null
                ? null
                : policyMapper.selectById(claim.getPolicyId());
        Product product = claim.getProductId() == null
                ? null
                : productMapper.selectById(claim.getProductId());
        return ClaimVO.from(claim, policy, product);
    }

    @Override
    public ClaimMaterialsVO claimMaterials(String policyId) {
        Policy policy = policyMapper.selectOne(
                Wrappers.<Policy>lambdaQuery()
                        .eq(Policy::getId, policyId)
                        .eq(Policy::getUserId, UserContext.getUserId()));
        if (policy == null) {
            throw new NotFoundException("保单不存在");
        }

        ClaimMaterialsVO generated = agentClient.claimMaterials(policy.getProductId());
        if (generated != null && generated.items() != null && !generated.items().isEmpty()) {
            return generated;
        }

        Product product = productMapper.selectById(policy.getProductId());
        String category = product == null ? null : product.getCategory();
        List<String> fallback = FALLBACK_MATERIALS.getOrDefault(category, List.of());
        return new ClaimMaterialsVO(
                policy.getProductId(),
                fallback,
                "按险种整理的通用清单（条款生成暂不可用）",
                false);
    }

    // ==================== 审核端 ====================

    @Override
    public PageVO<AdminClaimVO> listForAdmin(String status, int page, int pageSize) {
        Page<Claim> result = lambdaQuery()
                // status 为空表示全部；这里不能用 eq 的无条件重载
                .eq(StringUtils.hasText(status), Claim::getStatus, status)
                .orderByDesc(Claim::getSubmittedAt)
                .page(new Page<>(Paging.page(page), Paging.size(pageSize)));

        return PageVO.of(result, toAdminVOs(result.getRecords()));
    }

    @Override
    public AdminClaimVO getForAdmin(String claimId) {
        Claim claim = getById(claimId);
        if (claim == null) {
            throw new NotFoundException("理赔记录不存在");
        }
        return toAdminVO(claim, true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminClaimVO transition(String claimId, ClaimTransitionDTO dto) {
        Claim claim = getById(claimId);
        if (claim == null) {
            throw new NotFoundException("理赔记录不存在");
        }

        String from = claim.getStatus();
        String target = dto.status();
        Set<String> allowed = ALLOWED_TRANSITIONS.getOrDefault(from, Set.of());
        if (!allowed.contains(target)) {
            throw new ConflictException("不能从 " + from + " 转到 " + target);
        }

        // 跨字段规则：通过必须有核定金额，拒赔必须有理由
        if (STATUS_APPROVED.equals(target)) {
            if (dto.settledAmount() == null || dto.settledAmount().signum() <= 0) {
                throw new BadRequestException("审核通过必须填写大于 0 的核定金额");
            }
        }
        if (STATUS_REJECTED.equals(target) && !StringUtils.hasText(dto.note())) {
            throw new BadRequestException("拒赔必须填写理由");
        }

        // 条件更新：带上原状态，防两个审核员同时操作。
        // 改不动说明状态已经被别人改过，返回 409 让前端刷新
        boolean updated = lambdaUpdate()
                .eq(Claim::getId, claimId)
                .eq(Claim::getStatus, from)
                .set(Claim::getStatus, target)
                .set(STATUS_APPROVED.equals(target), Claim::getSettledAmount, dto.settledAmount())
                .update();
        if (!updated) {
            throw new ConflictException("理赔状态已被其他人修改，请刷新后重试");
        }

        writeLog(claimId, from, target, UserContext.getUserId(), dto.note());
        notifyStatusChanged(claim, target, dto);
        return toAdminVO(getById(claimId), true);
    }

    // ==================== 转换与工具 ====================

    private List<AdminClaimVO> toAdminVOs(List<Claim> claims) {
        if (claims.isEmpty()) {
            return List.of();
        }
        Map<String, Policy> policyMap = policyMapOf(claims);
        Map<Long, Product> productMap = productMapOf(claims);
        Map<Long, User> userMap = userMapper.selectBatchIds(
                        claims.stream().map(Claim::getUserId).filter(Objects::nonNull).distinct().toList())
                .stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        return claims.stream()
                .map(claim -> AdminClaimVO.from(
                        claim,
                        policyMap.get(claim.getPolicyId()),
                        productMap.get(claim.getProductId()),
                        userMap.get(claim.getUserId()),
                        List.of()))
                .toList();
    }

    private AdminClaimVO toAdminVO(Claim claim, boolean withLogs) {
        Policy policy = claim.getPolicyId() == null
                ? null
                : policyMapper.selectById(claim.getPolicyId());
        Product product = claim.getProductId() == null
                ? null
                : productMapper.selectById(claim.getProductId());
        User user = claim.getUserId() == null
                ? null
                : userMapper.selectById(claim.getUserId());
        List<ClaimStatusLogVO> logs = withLogs ? loadLogs(claim.getId()) : List.of();
        return AdminClaimVO.from(claim, policy, product, user, logs);
    }

    private List<ClaimStatusLogVO> loadLogs(String claimId) {
        List<ClaimStatusLog> logs = claimStatusLogMapper.selectList(
                Wrappers.<ClaimStatusLog>lambdaQuery()
                        .eq(ClaimStatusLog::getClaimId, claimId)
                        .orderByAsc(ClaimStatusLog::getCreatedAt));
        if (logs.isEmpty()) {
            return List.of();
        }
        Map<Long, User> operators = userMapper.selectBatchIds(
                        logs.stream().map(ClaimStatusLog::getOperatorId).filter(Objects::nonNull).distinct().toList())
                .stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return logs.stream()
                .map(log -> ClaimStatusLogVO.from(log, operators.get(log.getOperatorId())))
                .toList();
    }

    /**
     * 状态变化给用户发站内信。
     * 和状态更新、流水在同一个事务里：通知写失败，状态也回滚。
     */
    private void notifyStatusChanged(Claim claim, String target, ClaimTransitionDTO dto) {
        String title;
        String content;
        if (STATUS_REVIEWING.equals(target)) {
            title = "理赔已开始审核";
            content = "理赔单 " + claim.getClaimNumber() + " 已进入审核。";
        } else if (STATUS_APPROVED.equals(target)) {
            title = "理赔已通过";
            content = "理赔单 " + claim.getClaimNumber() + " 核定赔付 ¥" + dto.settledAmount() + "。";
        } else if (STATUS_REJECTED.equals(target)) {
            title = "理赔未通过";
            content = "理赔单 " + claim.getClaimNumber() + " 被拒：" + dto.note();
        } else if (STATUS_PAID.equals(target)) {
            title = "理赔已赔付";
            content = "理赔单 " + claim.getClaimNumber() + " 的赔款已支付。";
        } else {
            return;
        }
        notificationService.notify(claim.getUserId(), "claim_status",
                title, content, "claim", claim.getId());
    }

    private void writeLog(String claimId, String from, String to, Long operatorId, String note) {
        ClaimStatusLog log = new ClaimStatusLog();
        log.setId(UUID.randomUUID().toString());
        log.setClaimId(claimId);
        log.setFromStatus(from);
        log.setToStatus(to);
        log.setOperatorId(operatorId);
        log.setNote(note);
        claimStatusLogMapper.insert(log);
    }

    /** 批量转用户 VO：一次查完全部保单和产品 */
    private List<ClaimVO> toVOs(List<Claim> claims) {
        if (claims.isEmpty()) {
            return List.of();
        }
        Map<String, Policy> policyMap = policyMapOf(claims);
        Map<Long, Product> productMap = productMapOf(claims);

        return claims.stream()
                .map(claim -> ClaimVO.from(
                        claim,
                        policyMap.get(claim.getPolicyId()),
                        productMap.get(claim.getProductId())))
                .toList();
    }

    private Map<String, Policy> policyMapOf(List<Claim> claims) {
        List<String> ids = claims.stream()
                .map(Claim::getPolicyId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return policyMapper.selectList(
                        Wrappers.<Policy>lambdaQuery().in(Policy::getId, ids))
                .stream()
                .collect(Collectors.toMap(Policy::getId, Function.identity()));
    }

    private Map<Long, Product> productMapOf(List<Claim> claims) {
        List<Long> ids = claims.stream()
                .map(Claim::getProductId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return productMapper.selectList(
                        Wrappers.<Product>lambdaQuery().in(Product::getId, ids))
                .stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
    }

    /** 单条转 VO：保单已经在手上，只补查一个产品 */
    private ClaimVO toVO(Claim claim, Policy policy) {
        Product product = claim.getProductId() == null
                ? null
                : productMapper.selectById(claim.getProductId());
        return ClaimVO.from(claim, policy, product);
    }

    /**
     * 理赔幂等键 = MD5(用户 id | claim | requestId | 保单 id | 类型 | 金额 | 描述)。
     */
    private String idempotencyKey(Long userId, CreateClaimDTO dto) {
        String amount = dto.amount() == null
                ? ""
                : dto.amount().stripTrailingZeros().toPlainString();
        String description = dto.description() == null ? "" : dto.description().trim();
        String raw = userId + "|claim|" + dto.requestId()
                + "|" + dto.policyId()
                + "|" + dto.claimType()
                + "|" + amount
                + "|" + description;
        return DigestUtils.md5DigestAsHex(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** 理赔单号：CL + 提交日期 + 主键前 6 位 */
    private String claimNumber(String claimId) {
        String tail = claimId.replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
        return "CL" + NUMBER_DATE.format(LocalDateTime.now()) + tail;
    }
}