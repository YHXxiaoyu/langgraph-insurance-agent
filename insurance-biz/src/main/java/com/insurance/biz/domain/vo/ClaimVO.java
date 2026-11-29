package com.insurance.biz.domain.vo;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.insurance.biz.domain.po.Claim;
import com.insurance.biz.domain.po.Policy;
import com.insurance.biz.domain.po.Product;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 理赔出参（用户视角）。
 * <p>
 * amount 是申请金额，settledAmount 是审核通过后的核定金额；
 * 后者只在 approved / paid 状态下有值。
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ClaimVO(
        String id,
        String claimNumber,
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
        LocalDateTime updatedAt
) {

    public static ClaimVO from(Claim claim, Policy policy, Product product) {
        return new ClaimVO(
                claim.getId(),
                claim.getClaimNumber(),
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
                claim.getUpdatedAt());
    }
}