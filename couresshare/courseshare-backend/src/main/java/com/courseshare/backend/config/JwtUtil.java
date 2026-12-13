package com.courseshare.backend.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;

/**
 * JWT 工具：生成 / 解析。用户与管理员共用一套令牌，靠 claim 中的 role 区分。
 * role = ROLE_USER | ROLE_ADMIN | ROLE_SUPER
 */
@Component
public class JwtUtil {

    private static final String LEGACY_DEFAULT_HASH = "6747609a877dc05c54e41bc2cd17e33bccefc1690e061007327fee92f48f221e";

    private final SecretKey key;
    private final long expirationMs;

    public JwtUtil(@Value("${courseshare.jwt.secret}") String secret,
                   @Value("${courseshare.jwt.expiration-ms}") long expirationMs) {
        secret = secret.strip();
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secret.isBlank() || bytes.length < 32 || LEGACY_DEFAULT_HASH.equals(sha256(bytes))) {
            throw new IllegalStateException("Set COURSESHARE_JWT_SECRET to a random secret of at least 32 bytes");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.expirationMs = expirationMs;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public String generateToken(String subject, String role) {
        Date now = new Date();
        Date exp = new Date(now.getTime() + expirationMs);
        return Jwts.builder()
                .subject(subject)
                .claim("role", role)
                .issuedAt(now)
                .expiration(exp)
                .signWith(key)
                .compact();
    }

    public Claims parse(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public List<GrantedAuthority> authorities(String role) {
        return List.of(new SimpleGrantedAuthority(role));
    }
}
