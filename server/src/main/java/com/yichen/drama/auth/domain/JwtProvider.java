package com.yichen.drama.auth.domain;

import com.yichen.drama.auth.config.AuthProperties;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/**
 * JWT 签发与校验。access 与 refresh 用同一密钥但不同 {@code typ} 声明，
 * 防止拿 refresh 直接当 access 用（refresh 有效期 30 天，能当 access 就等于没鉴权）。
 */
@Component
public class JwtProvider {

    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_REFRESH = "refresh";
    public static final String TYPE_ADMIN = "admin";
    private static final String CLAIM_TYPE = "typ";
    private static final String CLAIM_UID = "uid";
    private static final String CLAIM_ADMIN_ID = "adm";
    private static final String CLAIM_ADMIN_NAME = "name";
    private static final String CLAIM_ADMIN_ROLE = "role";

    private final AuthProperties props;
    private final SecretKey key;

    public JwtProvider(AuthProperties props) {
        this.props = props;
        this.key = Keys.hmacShaKeyFor(props.getJwtSecret().getBytes(StandardCharsets.UTF_8));
    }

    public IssuedToken issueAccess(long uid) {
        return issue(uid, TYPE_ACCESS, props.getAccessTtl().toSeconds());
    }

    /** 后台令牌：与观众令牌同密钥但 typ 不同，互相不能混用。 */
    public IssuedToken issueAdmin(long adminId, String displayName, String role, long ttlSeconds) {
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(ttlSeconds);
        String jti = UUID.randomUUID().toString();
        String token = Jwts.builder()
                .subject(String.valueOf(adminId))
                .id(jti)
                .claim(CLAIM_TYPE, TYPE_ADMIN)
                .claim(CLAIM_ADMIN_ID, adminId)
                .claim(CLAIM_ADMIN_NAME, displayName)
                .claim(CLAIM_ADMIN_ROLE, role)
                .claim(CLAIM_UID, adminId)
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(key)
                .compact();
        return new IssuedToken(token, jti, exp, ttlSeconds);
    }

    public Claims parseAdmin(String token) {
        return parse(token, TYPE_ADMIN);
    }

    public long adminIdOf(Claims claims) {
        Object id = claims.get(CLAIM_ADMIN_ID);
        if (id == null) {
            throw new BizException(ErrorCode.TOKEN_EXPIRED);
        }
        return Long.parseLong(id.toString());
    }

    public IssuedToken issueRefresh(long uid) {
        return issue(uid, TYPE_REFRESH, props.getRefreshTtl().toSeconds());
    }

    /** 任何解析问题都收敛成 20002，对客户端只表达「需要重新登录」。 */
    public Claims parseAccess(String token) {
        return parse(token, TYPE_ACCESS);
    }

    public Claims parseRefresh(String token) {
        return parse(token, TYPE_REFRESH);
    }

    public long uidOf(Claims claims) {
        Object uid = claims.get(CLAIM_UID);
        if (uid == null) {
            throw new BizException(ErrorCode.TOKEN_EXPIRED);
        }
        return Long.parseLong(uid.toString());
    }

    private IssuedToken issue(long uid, String type, long ttlSeconds) {
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(ttlSeconds);
        String jti = UUID.randomUUID().toString();
        String token = Jwts.builder()
                .subject(String.valueOf(uid))
                .id(jti)
                .claim(CLAIM_TYPE, type)
                .claim(CLAIM_UID, uid)
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(key)
                .compact();
        return new IssuedToken(token, jti, exp, ttlSeconds);
    }

    private Claims parse(String token, String expectedType) {
        if (token == null || token.isBlank()) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        try {
            Claims claims = Jwts.parser().verifyWith(key).build()
                    .parseSignedClaims(token).getPayload();
            if (!expectedType.equals(claims.get(CLAIM_TYPE))) {
                throw new BizException(ErrorCode.TOKEN_EXPIRED);
            }
            return claims;
        } catch (JwtException | IllegalArgumentException e) {
            throw new BizException(ErrorCode.TOKEN_EXPIRED);
        }
    }

    public record IssuedToken(String value, String jti, Instant expiresAt, long ttlSeconds) {
    }
}