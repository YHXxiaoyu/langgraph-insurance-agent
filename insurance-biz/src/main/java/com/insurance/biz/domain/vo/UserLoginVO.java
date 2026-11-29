package com.insurance.biz.domain.vo;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

/**
 * 登录 / 注册成功后返回给前端的东西。
 * <p>
 * role 是给前端做入口控制的（运营才显示审核台），不能代替后端鉴权。
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record UserLoginVO(String token, Long userId, String username, String role) {
}