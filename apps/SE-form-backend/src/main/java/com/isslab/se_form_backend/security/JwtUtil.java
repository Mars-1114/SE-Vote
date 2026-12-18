package com.isslab.se_form_backend.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.UUID;

public class JwtUtil {
    private final String secretKey;
    private static final long EXPIRATION_MS = 60 * 60 * 1000;

    public JwtUtil(String secretKey) { this.secretKey = secretKey; }

    public String generateToken(String username, UUID credentialVersion) {
        return token(username, List.of("ROLE_USER"))
                .claim("credentialVersion", credentialVersion.toString()).compact();
    }

    public String generateAdminToken(String username) {
        return token(username, List.of("ROLE_ADMIN", "ROLE_USER")).compact();
    }

    private JwtBuilder token(String username, List<String> roles) {
        return Jwts.builder().setSubject(username).claim("roles", roles)
                .setExpiration(new Date(System.currentTimeMillis() + EXPIRATION_MS))
                .signWith(Keys.hmacShaKeyFor(secretKey.getBytes(StandardCharsets.UTF_8)), SignatureAlgorithm.HS256);
    }

    public Claims extractAllClaims(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(Keys.hmacShaKeyFor(secretKey.getBytes(StandardCharsets.UTF_8)))
                .build().parseClaimsJws(token).getBody();
    }
}
