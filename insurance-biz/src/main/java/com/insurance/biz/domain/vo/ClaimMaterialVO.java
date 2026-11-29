package com.insurance.biz.domain.vo;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.insurance.biz.domain.po.ClaimMaterial;

import java.time.LocalDateTime;

/** 理赔材料出参；不暴露 object key。 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ClaimMaterialVO(
        String id,
        String claimId,
        String originalName,
        String contentType,
        long sizeBytes,
        LocalDateTime createdAt
) {

    public static ClaimMaterialVO from(ClaimMaterial material) {
        return new ClaimMaterialVO(
                material.getId(),
                material.getClaimId(),
                material.getOriginalName(),
                material.getContentType(),
                material.getSizeBytes(),
                material.getCreatedAt());
    }
}
