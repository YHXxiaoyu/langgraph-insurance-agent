package com.insurance.biz.security;

import com.insurance.biz.domain.po.User;
import com.insurance.biz.enums.UserStatus;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * 把业务实体 User 适配成 Spring Security 认识的 UserDetails。
 * <p>
 * 角色从数据库读取，而不是从 JWT 里读：JWT 过滤器每个请求都会回库查一次用户，
 * 所以运营被降级后，手上的旧 token 会立刻失去审核权限。
 */
public class LoginUser implements UserDetails {

    @Getter
    private final User user;

    public LoginUser(User user) {
        this.user = user;
    }

    public Long getUserId() {
        return user.getId();
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        String role = user.getRole() == null || user.getRole().isBlank()
                ? "customer"
                : user.getRole();
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.toUpperCase(Locale.ROOT)));
    }

    @Override
    public String getPassword() {
        return user.getPasswordHash();
    }

    @Override
    public String getUsername() {
        return user.getUsername();
    }

    /** 返回 false 时 Spring Security 会抛 DisabledException，登录直接失败 */
    @Override
    public boolean isEnabled() {
        return user.getStatus() == UserStatus.ACTIVE;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }
}