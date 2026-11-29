package com.insurance.biz.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.insurance.biz.common.exception.BadRequestException;
import com.insurance.biz.common.exception.NotFoundException;
import com.insurance.biz.domain.po.Claim;
import com.insurance.biz.domain.po.ClaimMaterial;
import com.insurance.biz.domain.vo.ClaimMaterialVO;
import com.insurance.biz.mapper.ClaimMapper;
import com.insurance.biz.mapper.ClaimMaterialMapper;
import com.insurance.biz.service.DownloadResource;
import com.insurance.biz.service.IClaimMaterialService;
import com.insurance.biz.service.storage.ObjectStorage;
import com.insurance.biz.utils.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ClaimMaterialServiceImpl extends ServiceImpl<ClaimMaterialMapper, ClaimMaterial>
        implements IClaimMaterialService {

    /** 单文件上限：和 application.yml 的 multipart 配置保持一致 */
    private static final long MAX_SIZE_BYTES = 10L * 1024 * 1024;

    /** 单次理赔最多几个文件 */
    private static final int MAX_FILES = 10;

    /** 只收这三类；更严格的话还要校验文件头，演示阶段先按 MIME 判断 */
    private static final Set<String> ALLOWED_TYPES = Set.of(
            "application/pdf", "image/jpeg", "image/png");

    /** 还在补充材料阶段的状态 */
    private static final Set<String> WRITABLE_STATUS = Set.of("submitted", "reviewing");

    private final ClaimMapper claimMapper;
    private final ObjectStorage objectStorage;

    @Override
    public ClaimMaterialVO upload(String claimId, MultipartFile file) {
        Claim claim = requireOwnedClaim(claimId);
        requireWritable(claim);

        if (file == null || file.isEmpty()) {
            throw new BadRequestException("请选择要上传的文件");
        }
        if (file.getSize() > MAX_SIZE_BYTES) {
            throw new BadRequestException("单个文件不能超过 10MB");
        }
        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_TYPES.contains(contentType)) {
            throw new BadRequestException("只支持 PDF、JPG、PNG 格式");
        }
        long count = lambdaQuery().eq(ClaimMaterial::getClaimId, claimId).count();
        if (count >= MAX_FILES) {
            throw new BadRequestException("单次理赔最多上传 " + MAX_FILES + " 个文件");
        }

        // key 用 UUID，不用原文件名：避免路径穿越、重名覆盖，也不泄露用户信息
        String objectKey = "claims/" + claimId + "/" + UUID.randomUUID();
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("文件读取失败，请重试");
        }

        objectStorage.put(objectKey, content, contentType);

        try {
            ClaimMaterial material = new ClaimMaterial();
            material.setId(UUID.randomUUID().toString());
            material.setClaimId(claimId);
            material.setUserId(claim.getUserId());
            material.setObjectKey(objectKey);
            material.setOriginalName(safeName(file.getOriginalFilename()));
            material.setContentType(contentType);
            material.setSizeBytes(file.getSize());
            save(material);
            return ClaimMaterialVO.from(getById(material.getId()));
        } catch (RuntimeException e) {
            // 元数据没写成功，把已经上传的对象删掉，避免产生孤儿文件
            objectStorage.delete(objectKey);
            throw e;
        }
    }

    @Override
    public List<ClaimMaterialVO> listMine(String claimId) {
        requireOwnedClaim(claimId);
        return listByClaim(claimId);
    }

    @Override
    public DownloadResource download(String claimId, String materialId) {
        requireOwnedClaim(claimId);
        ClaimMaterial material = requireMaterial(claimId, materialId);
        return new DownloadResource(
                objectStorage.get(material.getObjectKey()),
                material.getOriginalName(),
                material.getContentType());
    }

    @Override
    public void delete(String claimId, String materialId) {
        Claim claim = requireOwnedClaim(claimId);
        requireWritable(claim);
        ClaimMaterial material = requireMaterial(claimId, materialId);

        removeById(material.getId());
        try {
            objectStorage.delete(material.getObjectKey());
        } catch (RuntimeException e) {
            // 元数据已经删了，对象删失败只留下孤儿文件，不影响业务，记日志即可
            log.warn("删除 OSS 对象失败: {}", material.getObjectKey(), e);
        }
    }

    @Override
    public List<ClaimMaterialVO> listForAdmin(String claimId) {
        requireClaim(claimId);
        return listByClaim(claimId);
    }

    @Override
    public DownloadResource downloadForAdmin(String claimId, String materialId) {
        requireClaim(claimId);
        ClaimMaterial material = requireMaterial(claimId, materialId);
        return new DownloadResource(
                objectStorage.get(material.getObjectKey()),
                material.getOriginalName(),
                material.getContentType());
    }

    private List<ClaimMaterialVO> listByClaim(String claimId) {
        return lambdaQuery()
                .eq(ClaimMaterial::getClaimId, claimId)
                .orderByAsc(ClaimMaterial::getCreatedAt)
                .list()
                .stream()
                .map(ClaimMaterialVO::from)
                .toList();
    }

    /** 理赔必须属于当前用户；别人的理赔就是 404 */
    private Claim requireOwnedClaim(String claimId) {
        Claim claim = claimMapper.selectOne(
                com.baomidou.mybatisplus.core.toolkit.Wrappers.<Claim>lambdaQuery()
                        .eq(Claim::getId, claimId)
                        .eq(Claim::getUserId, UserContext.getUserId()));
        if (claim == null) {
            throw new NotFoundException("理赔记录不存在");
        }
        return claim;
    }

    /** 审核端不按用户过滤，但仍要确认理赔存在 */
    private Claim requireClaim(String claimId) {
        Claim claim = claimMapper.selectById(claimId);
        if (claim == null) {
            throw new NotFoundException("理赔记录不存在");
        }
        return claim;
    }

    private void requireWritable(Claim claim) {
        if (!WRITABLE_STATUS.contains(claim.getStatus())) {
            throw new BadRequestException("理赔当前状态为 " + claim.getStatus() + "，不能再修改材料");
        }
    }

    private ClaimMaterial requireMaterial(String claimId, String materialId) {
        ClaimMaterial material = lambdaQuery()
                .eq(ClaimMaterial::getId, materialId)
                .eq(ClaimMaterial::getClaimId, claimId)
                .one();
        if (material == null) {
            throw new NotFoundException("材料不存在");
        }
        return material;
    }

    /** 只保留文件名本身，去掉路径分隔符，并限制长度 */
    private String safeName(String original) {
        String name = original == null ? "" : original.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.trim();
        if (name.isEmpty()) {
            name = "material";
        }
        return name.length() > 200 ? name.substring(name.length() - 200) : name;
    }
}
