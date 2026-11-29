package com.insurance.biz.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.insurance.biz.domain.po.ClaimMaterial;
import com.insurance.biz.domain.vo.ClaimMaterialVO;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** 理赔材料相关业务。 */
public interface IClaimMaterialService extends IService<ClaimMaterial> {

    /** 上传材料：理赔必须是本人的，且还在可补充材料阶段 */
    ClaimMaterialVO upload(String claimId, MultipartFile file);

    /** 当前用户某条理赔的材料列表 */
    List<ClaimMaterialVO> listMine(String claimId);

    /** 下载；只能下载自己理赔下的材料 */
    DownloadResource download(String claimId, String materialId);

    /** 删除；理赔结案后不能再删 */
    void delete(String claimId, String materialId);

    /** 审核端：查看任意理赔的材料 */
    List<ClaimMaterialVO> listForAdmin(String claimId);

    /** 审核端：下载材料；权限由 /api/v1/admin/** 的角色规则保证 */
    DownloadResource downloadForAdmin(String claimId, String materialId);
}
