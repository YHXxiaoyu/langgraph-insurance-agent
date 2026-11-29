package com.insurance.biz.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.insurance.biz.common.domain.PageVO;
import com.insurance.biz.domain.dto.ClaimTransitionDTO;
import com.insurance.biz.domain.dto.CreateClaimDTO;
import com.insurance.biz.domain.po.Claim;
import com.insurance.biz.domain.vo.AdminClaimVO;
import com.insurance.biz.domain.vo.ClaimMaterialsVO;
import com.insurance.biz.domain.vo.ClaimVO;

import java.util.List;

/** 理赔相关业务。 */
public interface IClaimService extends IService<Claim> {

    /** 报案：保单必须是自己的、保障中的，否则拒绝 */
    ClaimVO create(CreateClaimDTO dto);

    /** 当前用户的理赔记录，按提交时间倒序，分页返回 */
    PageVO<ClaimVO> listMine(int page, int pageSize);

    /** 按用户查理赔（内部接口用，没有登录态，只取最近 20 条） */
    List<ClaimVO> listByUser(Long userId);

    /** 当前用户的理赔详情，不存在或不属于自己都抛 404 */
    ClaimVO getMine(String claimId);

    /** 按保单生成理赔材料清单；Agent 不可用时回落成按险种的通用清单 */
    ClaimMaterialsVO claimMaterials(String policyId);

    /** 审核端：按状态筛选所有用户的理赔，分页返回 */
    PageVO<AdminClaimVO> listForAdmin(String status, int page, int pageSize);

    /** 审核端：理赔详情，带完整状态流水 */
    AdminClaimVO getForAdmin(String claimId);

    /** 审核端：状态流转；非法迁移 409，并发修改也返回 409 */
    AdminClaimVO transition(String claimId, ClaimTransitionDTO dto);
}