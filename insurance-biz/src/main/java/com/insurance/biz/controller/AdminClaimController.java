package com.insurance.biz.controller;

import com.insurance.biz.common.domain.PageVO;
import com.insurance.biz.common.domain.R;
import com.insurance.biz.common.web.FileResponses;
import com.insurance.biz.config.OpenApiConfig;
import com.insurance.biz.domain.dto.ClaimTransitionDTO;
import com.insurance.biz.domain.vo.AdminClaimVO;
import com.insurance.biz.domain.vo.ClaimMaterialVO;
import com.insurance.biz.service.IClaimMaterialService;
import com.insurance.biz.service.IClaimService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 理赔审核端。
 * <p>
 * 只有 role=operator 的用户能进（SecurityConfig 里 /api/v1/admin/** 的规则）。
 * 这是项目里唯一按角色跨用户查询的地方，所以放在独立路径下，和用户端彻底分开。
 */
@Tag(name = "理赔审核", description = "运营角色专用：查看所有理赔、推进状态、记录审核流水")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RestController
@RequestMapping("/api/v1/admin/claims")
@RequiredArgsConstructor
public class AdminClaimController {

    private final IClaimService claimService;
    private final IClaimMaterialService materialService;

    @Operation(summary = "理赔队列", description = "可按状态筛选；按提交时间倒序，分页")
    @GetMapping
    public R<PageVO<AdminClaimVO>> list(
            @Parameter(description = "状态：submitted / reviewing / approved / rejected / paid，不传为全部")
            @RequestParam(required = false) String status,
            @Parameter(description = "页码，从 1 开始")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页条数")
            @RequestParam(defaultValue = "10") int pageSize) {
        return R.ok(claimService.listForAdmin(status, page, pageSize));
    }

    @Operation(summary = "理赔详情", description = "带完整状态流水；不存在返回 404")
    @GetMapping("/{id}")
    public R<AdminClaimVO> detail(@Parameter(description = "理赔 ID") @PathVariable String id) {
        return R.ok(claimService.getForAdmin(id));
    }

    @Operation(summary = "理赔材料列表", description = "审核员查看该理赔下的所有材料")
    @GetMapping("/{id}/materials")
    public R<List<ClaimMaterialVO>> materials(
            @Parameter(description = "理赔 ID") @PathVariable String id) {
        return R.ok(materialService.listForAdmin(id));
    }

    @Operation(summary = "下载理赔材料", description = "审核员下载；权限由 /api/v1/admin/** 的角色规则保证")
    @GetMapping("/{id}/materials/{materialId}/download")
    public ResponseEntity<InputStreamResource> downloadMaterial(
            @Parameter(description = "理赔 ID") @PathVariable String id,
            @Parameter(description = "材料 ID") @PathVariable String materialId) {
        return FileResponses.attachment(materialService.downloadForAdmin(id, materialId));
    }

    @Operation(summary = "状态流转",
            description = "合法迁移：submitted→reviewing/rejected，reviewing→approved/rejected，"
                    + "approved→paid；非法迁移或并发冲突返回 409")
    @PatchMapping("/{id}/status")
    public R<AdminClaimVO> transition(
            @Parameter(description = "理赔 ID") @PathVariable String id,
            @Valid @RequestBody ClaimTransitionDTO dto) {
        return R.ok(claimService.transition(id, dto));
    }
}