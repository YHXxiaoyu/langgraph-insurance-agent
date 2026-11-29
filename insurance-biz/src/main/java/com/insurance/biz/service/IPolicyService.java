package com.insurance.biz.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.insurance.biz.common.domain.PageVO;
import com.insurance.biz.domain.po.InsurancePlanItem;
import com.insurance.biz.domain.po.Policy;
import com.insurance.biz.domain.vo.PolicyVO;

import java.util.Map;

/** 保单相关业务。 */
public interface IPolicyService extends IService<Policy> {

    /**
     * 为方案项发一张保单。
     * <p>
     * 幂等：同一个方案项重复调用只会返回同一张保单，不会产生第二条记录。
     * 由方案域在「标记已投保」时调用，不在 Controller 里直接暴露。
     *
     * @param userId         投保人，来自方案归属（内部调用时没有 SecurityContext）
     * @param item           已确认的方案明细
     * @param insuredProfile 被保人信息快照
     */
    PolicyVO issueForPlanItem(Long userId, InsurancePlanItem item, Map<String, Object> insuredProfile);

    /**
     * 为"直接投保"的订单项发保单。
     * <p>
     * 幂等：同一订单同一产品重复调用只会返回同一张保单。
     *
     * @param userId         投保人，来自订单归属
     * @param orderId        订单 id
     * @param productId      产品 id
     * @param insuredProfile 被保人信息快照
     */
    PolicyVO issueForOrder(Long userId, String orderId, Long productId,
                           Map<String, Object> insuredProfile);

    /** 当前用户的保单列表，按生效时间倒序，分页返回 */
    PageVO<PolicyVO> listMine(int page, int pageSize);

    /** 当前用户的保单详情，不存在或不属于自己都抛 404 */
    PolicyVO getMine(String policyId);
}