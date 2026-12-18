package com.isslab.se_form_backend.security.filter;

import com.isslab.se_form_backend.persistence.repository.ReviewerRepository;
import com.isslab.se_form_backend.security.JwtUtil;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

public class JwtAuthFilter extends OncePerRequestFilter {
    private final JwtUtil jwtUtil;
    private final ReviewerRepository reviewers;

    public JwtAuthFilter(JwtUtil jwtUtil, ReviewerRepository reviewers) {
        this.jwtUtil = jwtUtil;
        this.reviewers = reviewers;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                authenticate(header.substring(7));
            } catch (JwtException | IllegalArgumentException ex) {
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }

    private void authenticate(String token) {
        var claims = jwtUtil.extractAllClaims(token);
        String username = claims.getSubject();
        if (username == null || username.isBlank() || !(claims.get("roles") instanceof List<?> roles)) return;
        if (roles.contains("ROLE_ADMIN")) {
            setAuthentication(username, null, "ROLE_ADMIN", "ROLE_USER");
            return;
        }
        if (!roles.contains("ROLE_USER")) return;
        String version = claims.get("credentialVersion", String.class);
        if (version == null) return;
        reviewers.findById(username).filter(row -> row.getCredentialVersion().toString().equals(version))
                .ifPresent(row -> setAuthentication(username, row.getCredentialVersion(),
                        row.isMustChangePassword() ? "ROLE_PASSWORD_CHANGE_REQUIRED" : "ROLE_USER"));
    }

    private void setAuthentication(String username, Object credentials, String... roles) {
        var authorities = java.util.Arrays.stream(roles).map(SimpleGrantedAuthority::new).toList();
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(username, credentials, authorities));
    }
}
