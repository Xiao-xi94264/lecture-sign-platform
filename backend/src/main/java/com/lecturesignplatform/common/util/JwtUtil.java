package com.lecturesignplatform.common.util;

import com.lecturesignplatform.common.context.LoginUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Date;

/**
 * JWT 签发与解析。<b>本文件由 zjx 独占维护。</b>
 *
 * <p>算法固定 HS256（对称密钥）。选它不是为了"简单"，而是因为本项目是单体应用，
 * 签发方和验证方是同一个进程，RS256 的公私钥分离带来的部署复杂度没有收益。
 * 若将来拆出独立网关，再换 RS256 并在 {@code .well-known} 暴露公钥。</p>
 *
 * <p><b>token 里放什么：</b>只放 {@code uid / username / role / realName}。
 * 不放密码哈希、不放手机号、不放权限明细 —— JWT 的 payload 是 Base64 编码而非加密，
 * 任何拿到 token 的人都能解出来看。</p>
 *
 * <p><b>无状态带来的限制：</b>token 签发后在过期前一直有效，服务端无法单点吊销。
 * 所以 {@code /auth/logout} 只能做到"前端丢弃 token"，这不是缺陷而是 JWT 的固有取舍；
 * 答辩被问到时要能说清这一点，不要含糊说"登出把 token 删了"。</p>
 */
@Slf4j
@Component
public class JwtUtil {

    /** claim 名，与 {@link LoginUser} 的字段一一对应；改名等于破坏兼容，必须走 PR */
    private static final String CLAIM_UID = "uid";
    private static final String CLAIM_USERNAME = "username";
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_REAL_NAME = "realName";

    /** HS256 密钥最短长度（字节），低于此值 jjwt 会抛 WeakKeyException */
    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey key;
    private final long expireSeconds;

    public JwtUtil(@Value("${jwt.secret:}") String secret,
                   @Value("${jwt.expire-seconds:7200}") long expireSeconds) {
        this.key = Keys.hmacShaKeyFor(resolveSecret(secret));
        this.expireSeconds = expireSeconds;
        log.info("JWT 初始化完成，有效期 {} 秒（{} 小时）", expireSeconds, expireSeconds / 3600.0);
    }

    /**
     * 签发 token。
     *
     * @param user 登录成功后的用户快照
     * @return 紧凑格式的 JWT 字符串（三段，点分隔）
     */
    public String generate(LoginUser user) {
        Date now = new Date();
        Date expiration = new Date(now.getTime() + expireSeconds * 1000L);
        return Jwts.builder()
                .setSubject(String.valueOf(user.id()))
                .claim(CLAIM_UID, user.id())
                .claim(CLAIM_USERNAME, user.username())
                .claim(CLAIM_ROLE, user.roleCode())
                .claim(CLAIM_REAL_NAME, user.realName())
                .setIssuedAt(now)
                .setExpiration(expiration)
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    /**
     * 解析并校验 token（签名、过期时间一并校验）。
     *
     * <p>不抛异常：任何失败（签名不对、已过期、格式错、被篡改）统一返回 {@code null}，
     * 由调用方（拦截器）决定转成哪个错误码。这样做的原因是"token 无效"和"token 过期"
     * 对前端处理方式相同（都是踢回登录页），没必要在业务层区分。</p>
     *
     * @param token 裸 token（不带 Bearer 前缀）
     * @return 解析成功返回用户快照，失败返回 {@code null}
     */
    public LoginUser parse(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        try {
            Claims claims = Jwts.parserBuilder()
                    .setSigningKey(key)
                    .build()
                    .parseClaimsJws(token)
                    .getBody();

            Number uid = claims.get(CLAIM_UID, Number.class);
            Number role = claims.get(CLAIM_ROLE, Number.class);
            if (uid == null || role == null) {
                log.debug("token 缺少必要 claim，视为无效");
                return null;
            }
            return new LoginUser(
                    uid.longValue(),
                    claims.get(CLAIM_USERNAME, String.class),
                    role.intValue(),
                    claims.get(CLAIM_REAL_NAME, String.class));
        } catch (ExpiredJwtException e) {
            log.debug("token 已过期: {}", e.getMessage());
            return null;
        } catch (JwtException | IllegalArgumentException e) {
            // IllegalArgumentException 兜底：token 为空串、只有一段等畸形输入
            log.debug("token 校验失败: {}", e.getMessage());
            return null;
        }
    }

    /** token 有效期（秒），登录接口回给前端时可用来做过期提醒 */
    public long getExpireSeconds() {
        return expireSeconds;
    }

    /**
     * 拿到可用的密钥字节。
     *
     * <p>三种情况分开处理，不做"静默补齐"：</p>
     * <ul>
     *   <li>配置了且够长 → 直接用</li>
     *   <li>没配置 → 生成一次性随机密钥并 WARN。只为了让组员 clone 下来不配任何
     *       环境变量也能启动；重启后旧 token 全失效，这是明确接受的代价</li>
     *   <li>配置了但太短 → 启动失败。若这里静默做 SHA-256 补齐，运维会以为自己配了
     *       一个强密钥，实际安全性来自哈希而非那个短串，属于"看起来安全"的陷阱</li>
     * </ul>
     */
    private static byte[] resolveSecret(String secret) {
        if (secret == null || secret.isBlank()) {
            byte[] random = new byte[48];
            new SecureRandom().nextBytes(random);
            log.warn("""
                    未配置 jwt.secret，已生成一次性随机密钥。
                    影响：本次启动签发的 token 在下次重启后全部失效（前端会被踢回登录页）。
                    修复：在 backend/src/main/resources/application-local.yml 增加
                          jwt:
                            secret: "<32 字节以上的固定随机串>"
                          （该文件已被 .gitignore 忽略，不会进仓库）
                    """);
            return random;
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "jwt.secret 长度不足：当前 " + bytes.length + " 字节，HS256 要求至少 "
                            + MIN_SECRET_BYTES + " 字节。请重新生成，例如：openssl rand -base64 48");
        }
        return bytes;
    }
}
