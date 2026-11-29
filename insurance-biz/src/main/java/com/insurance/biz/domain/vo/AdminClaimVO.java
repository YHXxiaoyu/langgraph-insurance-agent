package com.insurance.biz.domain.vo;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.insurance.biz.domain.po.Claim;
import com.insurance.biz.domain.po.Policy;
import com.insurance.biz.domain.po.Product;
import com.insurance.biz.domain.po.User;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 审核端看到的理赔。
 * <p>
 * 和用户视角的 ClaimVO 相比多了：用户信息、核定金额、状态流水。
 * 审核员需要判断"这是谁的、什么时候报的、之前谁改过"。
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record AdminClaimVO(
        String id,
        String claimNumber,
        Long userId,
        String username,
        String policyId,
        String policyNumber,
        Long productId,
        String productName,
        String claimType,
        BigDecimal amount,
        BigDecimal settledAmount,
        String description,
        String status,
        LocalDateTime submittedAt,
        LocalDateTime updatedAt,
        /** 列表接口返回空数组，详情接口返回完整流水 */
        List<ClaimStatusLogVO> logs
) {

    public static AdminClaimVO from(Claim claim, Policy policy, Product product,
                                    User user, List<ClaimStatusLogVO> logs) {
        String username = null;
        if (user != null) {
            username = user.getDisplayName() == null || user.getDisplayName().isBlank()
                    ? user.getUsername()
                    : user.getDisplayName();
        }
        return new AdminClaimVO(
                claim.getId(),
                claim.getClaimNumber(),
                claim.getUserId(),
                username,
                claim.getPolicyId(),
                policy == null ? null : policy.getPolicyNumber(),
                claim.getProductId(),
                product == null ? null : product.getName(),
                claim.getClaimType(),
                claim.getAmount(),
                claim.getSettledAmount(),
                claim.getDescription(),
                claim.getStatus(),
                claim.getSubmittedAt(),
                claim.getUpdatedAt(),
                logs == null ? List.of() : logs);
    }
}