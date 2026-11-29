package com.insurance.biz.controller;

import com.insurance.biz.common.domain.R;
import com.insurance.biz.common.web.FileResponses;
import com.insurance.biz.config.OpenApiConfig;
import com.insurance.biz.domain.vo.ClaimMaterialVO;
import com.insurance.biz.service.IClaimMaterialService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Tag(name = "理赔材料", description = "病历、发票、诊断证明等；文件存 OSS，下载统一走鉴权接口")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RestController
@RequestMapping("/api/v1/claims/{claimId}/materials")
@RequiredArgsConstructor
public class ClaimMaterialController {

    private final IClaimMaterialService materialService;

    @Operation(summary = "上传材料", description = "只支持 PDF/JPG/PNG，单文件 10MB，单次理赔最多 10 个")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public R<ClaimMaterialVO> upload(
            @Parameter(description = "理赔 ID") @PathVariable String claimId,
            @RequestPart("file") MultipartFile file) {
        return R.ok(materialService.upload(claimId, file));
    }

    @Operation(summary = "材料列表")
    @GetMapping
    public R<List<ClaimMaterialVO>> list(
            @Parameter(description = "理赔 ID") @PathVariable String claimId) {
        return R.ok(materialService.listMine(claimId));
    }

    @Operation(summary = "下载材料", description = "别人的理赔材料返回 404")
    @GetMapping("/{materialId}/download")
    public ResponseEntity<InputStreamResource> download(
            @Parameter(description = "理赔 ID") @PathVariable String claimId,
            @Parameter(description = "材料 ID") @PathVariable String materialId) {
        return FileResponses.attachment(materialService.download(claimId, materialId));
    }

    @Operation(summary = "删除材料", description = "理赔结案后不能再删除")
    @DeleteMapping("/{materialId}")
    public R<Void> delete(
            @Parameter(description = "理赔 ID") @PathVariable String claimId,
            @Parameter(description = "材料 ID") @PathVariable String materialId) {
        materialService.delete(claimId, materialId);
        return R.ok();
    }
}
