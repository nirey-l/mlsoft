package com.mlsoft.tgate.domain.admin.dto;

public record TokenResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        String role
) {
}
