package com.example.picturebackend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 轻量级登录令牌存储，供无法保存会话 Cookie 的客户端使用。
 *
 * <p>令牌只保存在当前进程内存中（重启后失效），默认有效期 168 小时（app.auth.token-timeout-hours，至少 1 小时）。
 * 令牌不写入用户表，日后迁移到 Redis 不需要改动接口约定。</p>
 */
@Service
public class LoginTokenService {
    /** 令牌对应的用户与过期时间（毫秒时间戳）。 */
    private static final class TokenRecord {
        private final Long userId;
        private final long expiresAt;

        private TokenRecord(Long userId, long expiresAt) {
            this.userId = userId;
            this.expiresAt = expiresAt;
        }
    }

    private final Map<String, TokenRecord> tokens = new ConcurrentHashMap<>();

    @Value("${app.auth.token-timeout-hours:168}")
    private long timeoutHours;

    /** 为用户签发新令牌（两个随机 UUID 拼接后做 URL 安全的 Base64），顺带清理过期令牌。 */
    public String issue(Long userId) {
        if (userId == null) {
            return null;
        }
        cleanupExpired();
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(
                (UUID.randomUUID().toString() + ":" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8));
        long timeout = Duration.ofHours(Math.max(1, timeoutHours)).toMillis();
        tokens.put(token, new TokenRecord(userId, System.currentTimeMillis() + timeout));
        return token;
    }

    /** 令牌换用户 id；不存在或已过期返回 null（过期的顺手删除）。 */
    public Long resolve(String token) {
        if (token == null || token.trim().isEmpty()) {
            return null;
        }
        TokenRecord record = tokens.get(token.trim());
        if (record == null) {
            return null;
        }
        if (record.expiresAt <= System.currentTimeMillis()) {
            tokens.remove(token.trim(), record);
            return null;
        }
        return record.userId;
    }

    /** 作废令牌（登出时调用）。 */
    public void revoke(String token) {
        if (token != null) {
            tokens.remove(token.trim());
        }
    }

    /** 删除所有已过期的令牌，防止内存无限增长。 */
    private void cleanupExpired() {
        long now = System.currentTimeMillis();
        tokens.entrySet().removeIf(entry -> entry.getValue().expiresAt <= now);
    }
}
