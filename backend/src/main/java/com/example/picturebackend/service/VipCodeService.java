package com.example.picturebackend.service;

import com.example.picturebackend.exception.BusinessException;
import com.example.picturebackend.exception.ErrorCode;
import com.example.picturebackend.mapper.UserMapper;
import com.example.picturebackend.mapper.VipCodeMapper;
import com.example.picturebackend.model.entity.User;
import com.example.picturebackend.model.entity.VipCode;
import com.example.picturebackend.model.vo.LoginUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

/**
 * 会员兑换码：管理员签发、用户兑换。
 *
 * <p>明文码形如 VIP-{32 位十六进制}，只在签发时返回一次；数据库只保存其 SHA-256，
 * 所以即使数据泄露也无法还原可用兑换码。兑换使用「用户行锁 + 条件更新认领」保证
 * 同一个码只能成功一次，并发兑换不会重复加天数。</p>
 */
@Service
@RequiredArgsConstructor
public class VipCodeService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private final VipCodeMapper codes;
    private final UserMapper users;
    private final UserService userService;

    /**
     * 签发兑换码，返回明文。天数限制 1-365。
     */
    public String issue(int durationDays, Long adminId) {
        if (durationDays < 1 || durationDays > 365) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "会员天数须在 1 到 365 之间");
        }
        byte[] random = new byte[16];
        RANDOM.nextBytes(random);
        String code = "VIP-" + hex(random);
        VipCode record = new VipCode();
        record.setCodeHash(hash(code));
        record.setDurationDays(durationDays);
        record.setCreatedBy(adminId);
        if (codes.insert(record) != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "生成兑换码失败");
        }
        return code;
    }

    /**
     * 兑换码换会员天数：在剩余有效期内累加，已过期则从当前时间起算。
     *
     * @return 更新后的登录用户信息（含新的会员到期时间）
     */
    @Transactional(rollbackFor = Exception.class)
    public LoginUserVO redeem(String rawCode, Long userId) {
        String code = rawCode == null ? "" : rawCode.trim().toUpperCase(java.util.Locale.ROOT);
        if (!code.matches("VIP-[0-9A-F]{32}")) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "兑换码格式不正确");
        }

        // 先锁用户行：两个不同兑换码并发使用时，也基于同一个到期时间累加，不会互相覆盖
        User user = users.lockById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        String codeHash = hash(code);
        // claim 是带条件的 UPDATE（仅当未兑换时成功），作为并发下的唯一认领点
        VipCode record = codes.selectById(codeHash);
        if (record == null || codes.claim(codeHash, userId) != 1) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "兑换码无效或已使用");
        }

        // 会员仍有效则在原到期时间上顺延，否则从此刻重新计算
        Instant now = Instant.now();
        Instant base = user.getVipExpireTime() != null && user.getVipExpireTime().toInstant().isAfter(now)
                ? user.getVipExpireTime().toInstant() : now;
        user.setVipExpireTime(Date.from(base.plus(record.getDurationDays(), ChronoUnit.DAYS)));
        if (users.updateById(user) != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "更新会员信息失败");
        }
        return userService.getLoginUserVO(user);
    }

    /** 兑换码的 SHA-256（与 vip_code.codeHash 对应）。 */
    private static String hash(String code) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    /** 字节数组转大写十六进制字符串。 */
    private static String hex(byte[] bytes) {
        char[] result = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            result[i * 2] = HEX[(bytes[i] >> 4) & 0xF];
            result[i * 2 + 1] = HEX[bytes[i] & 0xF];
        }
        return new String(result);
    }
}
