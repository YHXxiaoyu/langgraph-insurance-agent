package com.insurance.biz.controller;

import com.insurance.biz.common.domain.R;
import com.insurance.biz.domain.dto.LoginFormDTO;
import com.insurance.biz.domain.vo.UserLoginVO;
import com.insurance.biz.service.IUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 运营登录入口。
 * <p>
 * 和客户的 /api/v1/auth/login 分开：客户登录拒绝运营账号，
 * 运营登录拒绝普通账号。两套身份互不串门。
 */
@Tag(name = "运营登录", description = "仅供内部运营人员使用")
@RestController
@RequestMapping("/api/v1/admin/auth")
@RequiredArgsConstructor
public class AdminAuthController {

    private final IUserService userService;

    @Operation(summary = "运营登录", description = "只有 role=operator 的账号能通过")
    @PostMapping("/login")
    public R<UserLoginVO> login(@Valid @RequestBody LoginFormDTO dto) {
        return R.ok(userService.loginAdmin(dto));
    }
}
