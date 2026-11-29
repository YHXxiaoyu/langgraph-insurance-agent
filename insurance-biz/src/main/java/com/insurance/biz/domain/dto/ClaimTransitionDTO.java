package com.insurance.biz.domain.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 审核状态流转入参。
 * <p>
 * 目标状态只允许这四个；能不能转由 service 的迁移表判断。
 * 通过时必须带核定金额，拒赔时必须带理由 —— 这两条也在 service 里校验，
 * 因为它们是跨字段规则，注解表达不了。
 *
 * @param status        目标状态：reviewing / approved / rejected / paid
 * @param settledAmount 核定赔付金额，审核通过时必填
 * @param note          备注；拒赔时作为拒赔理由
 */
public record ClaimTransitionDTO(
        @NotBlank(message = "目标状态不能为空")
        @Pattern(regexp = "reviewing|approved|rejected|paid",
                message = "目标状态只能是 reviewing / approved / rejected / paid")
        String status,

        @DecimalMin(value = "0", inclusive = false, message = "核定金额必须大于 0")
        BigDecimal settledAmount,

        @Size(max = 500, message = "备注最多 500 字")
        String note
) {
}