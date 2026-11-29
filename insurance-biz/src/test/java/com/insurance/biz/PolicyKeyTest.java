package com.insurance.biz;

import com.insurance.biz.service.impl.PolicyServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 保单主键派生的单元测试。
 * <p>
 * 它守的是一条规则：主键必须由来源键算出来，不能是随机 UUID —— 幂等全靠这一点。
 * 哪天有人把 nameUUIDFromBytes 换成 randomUUID，这里会立刻红。
 */
@DisplayName("保单主键派生")
class PolicyKeyTest {

    /** 只调私有方法，productMapper 传 null 即可 */
    private static final PolicyServiceImpl SERVICE = new PolicyServiceImpl(null);

    private static String policyId(String sourceKey) {
        return ReflectionTestUtils.invokeMethod(SERVICE, "policyIdOf", sourceKey);
    }

    @Test
    @DisplayName("同一个来源永远得到同一个主键（重复支付不会多发保单）")
    void 同一来源主键稳定() {
        assertThat(policyId("item-1")).isEqualTo(policyId("item-1"));
    }

    @Test
    @DisplayName("不同订单、同一订单的不同产品，主键都不会撞")
    void 不同来源主键不同() {
        assertThat(policyId("order:o1:10")).isNotEqualTo(policyId("order:o2:10"));
        assertThat(policyId("order:o1:10")).isNotEqualTo(policyId("order:o1:11"));
        // 方案项来源（裸 itemId）和直接投保来源（order: 前缀）也不会撞
        assertThat(policyId("item-1")).isNotEqualTo(policyId("order:item-1:10"));
    }
}