package com.example.picturebackend.service;

import cn.dev33.satoken.stp.StpUtil;
import org.springframework.stereotype.Service;

/**
 * sa-token 的薄封装，业务代码只通过这三个方法使用登录态，便于替换认证实现。
 * 令牌名为 satoken，可放在 Cookie 或请求头中。
 */
@Service
public class SaTokenAuthService {
    /** 以用户 id 登录并返回令牌值（前端保存后放进请求头）。 */
    public String login(Long userId) {
        if (userId == null) {
            return null;
        }
        StpUtil.login(userId);
        return StpUtil.getTokenValue();
    }

    /** 解析当前请求的登录用户 id；未登录或令牌无效时返回 null，而不是抛异常。 */
    public Long resolve() {
        if (!StpUtil.isLogin()) {
            return null;
        }
        try {
            return StpUtil.getLoginIdAsLong();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** 注销当前登录态（未登录时什么也不做）。 */
    public void logout() {
        if (StpUtil.isLogin()) {
            StpUtil.logout();
        }
    }
}
