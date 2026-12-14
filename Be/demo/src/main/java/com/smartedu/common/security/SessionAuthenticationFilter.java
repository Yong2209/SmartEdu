package com.smartedu.common.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.Base64;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.smartedu.modules.authentication.entity.UserSession;
import com.smartedu.modules.authentication.repository.UserSessionRepository;

@Component
public class SessionAuthenticationFilter extends OncePerRequestFilter {

    private final UserSessionRepository userSessionRepository;

    public SessionAuthenticationFilter(UserSessionRepository userSessionRepository) {
        this.userSessionRepository = userSessionRepository;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, java.io.IOException {
        String token = extractToken(request);
        if (token != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            userSessionRepository.findByTokenHash(hashToken(token))
                    .filter(this::isValid)
                    .ifPresent(session -> authenticate(session, request));
        }
        filterChain.doFilter(request, response);
    }

    private void authenticate(UserSession session, HttpServletRequest request) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiry = session.getExpiresAt();
        if ("/api/auth/keep-alive".equals(request.getServletPath())
                && "POST".equals(request.getMethod()) && session.getLastActivityAt() != null) {
            // Preserve the idle interval issued at login. Only explicit activity renews it.
            var interval = java.time.Duration.between(session.getLastActivityAt(), expiry);
            var limit = "ADMIN".equalsIgnoreCase(session.getUser().getRole().getCode())
                    ? java.time.Duration.ofHours(2) : java.time.Duration.ofDays(30);
            var next = now.plus(interval.compareTo(limit) > 0 ? limit : interval);
            if (userSessionRepository.extend(session.getId(), now, next) > 0) {
                expiry = next;
            }
        }
        request.setAttribute("sessionExpiry", expiry.atZone(java.time.ZoneId.systemDefault()).toInstant());
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(
                        session.getUser().getUsername(), null, java.util.List.of());
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private boolean isValid(UserSession session) {
        return session.getRevokedAt() == null
                && session.getExpiresAt() != null
                && session.getExpiresAt().isAfter(LocalDateTime.now());
    }

    private String extractToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            return null;
        }
        String token = header.substring(7).trim();
        return token.isEmpty() ? null : token;
    }

    private String hashToken(String token) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
