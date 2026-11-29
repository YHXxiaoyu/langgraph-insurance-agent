package com.insurance.biz;

import com.insurance.biz.domain.dto.CreateClaimDTO;
import com.insurance.biz.service.impl.ClaimServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 理赔幂等键的单元测试。
 * <p>
 * 同一次提交必须同键；不同提交或内容变了必须不同键。
 */
@DisplayName("理赔幂等键")
class ClaimIdempotencyTest {

    /** 只用来调私有方法，六个依赖都没有实际用途 */
    private static final ClaimServiceImpl SERVICE =
            new ClaimServiceImpl(null, null, null, null, null, null);

    private static String key(String requestId, String policyId, String type,
                              String amount, String description) {
        CreateClaimDTO dto = new CreateClaimDTO(
                policyId,
                requestId,
                type,
                amount == null ? null : new BigDecimal(amount),
                description);
        return ReflectionTestUtils.invokeMethod(SERVICE, "idempotencyKey", 2L, dto);
    }

    @Test
    @DisplayName("同一份提交重复计算，键相同（金额 1000 与 1000.00、描述首尾空格都不影响）")
    void 重复提交键相同() {
        assertThat(key("r1", "p1", "medical", "1000", "住院"))
                .isEqualTo(key("r1", "p1", "medical", "1000.00", " 住院 "));
    }

    @Test
    @DisplayName("requestId 不同就是两次报案，键不同")
    void 不同提交键不同() {
        assertThat(key("r1", "p1", "medical", "1000", "住院"))
                .isNotEqualTo(key("r2", "p1", "medical", "1000", "住院"));
    }

    @Test
    @DisplayName("复用 requestId 但内容变了，键不同（应该生成新理赔）")
    void 内容变化键不同() {
        String base = key("r1", "p1", "medical", "1000", "住院");
        assertThat(key("r1", "p1", "medical", "2000", "住院")).isNotEqualTo(base);
        assertThat(key("r1", "p1", "accident", "1000", "住院")).isNotEqualTo(base);
        assertThat(key("r1", "p2", "medical", "1000", "住院")).isNotEqualTo(base);
    }
}