package com.insurance.biz.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.insurance.biz.common.exception.ForbiddenException;
import com.insurance.biz.domain.dto.LoginFormDTO;
import com.insurance.biz.domain.dto.RegisterFormDTO;
import com.insurance.biz.domain.po.User;
import com.insurance.biz.domain.vo.UserLoginVO;
import com.insurance.biz.enums.UserStatus;
import com.insurance.biz.mapper.UserMapper;
import com.insurance.biz.security.JwtTool;
import com.insurance.biz.security.LoginUser;
import com.insurance.biz.service.IUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {

    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtTool jwtTool;

    @Override
    @Transactional
    public UserLoginVO register(RegisterFormDTO dto) {
        User user = new User();
        user.setUsername(dto.username());
        user.setEmail(dto.email());
        // 只存 BCrypt 摘要，永远不存明文
        user.setPasswordHash(passwordEncoder.encode(dto.password()));
        user.setDisplayName(StringUtils.hasText(dto.displayName())
                ? dto.displayName() : dto.username());
        user.setStatus(UserStatus.ACTIVE);
        // 注册一律是普通用户；运营账号只能由运维在库里/后台提升
        user.setRole("customer");
        save(user);

        log.info("新用户注册: id={}, username={}", user.getId(), user.getUsername());
        return toLoginVO(user);
    }

    @Override
    public UserLoginVO login(LoginFormDTO dto) {
        // 交给 Spring Security：查库 → 比对 BCrypt → 校验 isEnabled()
        // 用户名或密码错会抛 BadCredentialsException，由 CommonExceptionAdvice 转成 401
        User user = authenticate(dto);
        // 运营账号不走客户入口：两套身份分开，避免运营以个人身份进入客户体系
        if (isOperator(user)) {
            throw new ForbiddenException("运营账号请使用运营登录入口");
        }
        return toLoginVO(user);
    }

    @Override
    public UserLoginVO loginAdmin(LoginFormDTO dto) {
        User user = authenticate(dto);
        if (!isOperator(user)) {
            throw new ForbiddenException("该账号不是运营账号");
        }
        log.info("运营登录: id={}, username={}", user.getId(), user.getUsername());
        return toLoginVO(user);
    }

    /** 账号密码校验统一走 Spring Security 的 AuthenticationManager */
    private User authenticate(LoginFormDTO dto) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(dto.username(), dto.password()));
        LoginUser loginUser = (LoginUser) authentication.getPrincipal();
        return loginUser.getUser();
    }

    private boolean isOperator(User user) {
        return "operator".equals(user.getRole());
    }

    private UserLoginVO toLoginVO(User user) {
        return new UserLoginVO(
                jwtTool.createToken(user.getId(), user.getUsername()),
                user.getId(),
                user.getUsername(),
                user.getRole());
    }
}