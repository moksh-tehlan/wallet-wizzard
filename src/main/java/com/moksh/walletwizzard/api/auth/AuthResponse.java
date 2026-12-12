package com.moksh.walletwizzard.api.auth;

import java.util.UUID;

public record AuthResponse(
        String token,
        String refreshToken,
        String tokenType,
        long expiresIn,
        UUID userId,
        String email,
        String name
) {
    public static AuthResponse of(String token, String refreshToken, long expiresIn, UUID userId, String email, String name) {
        return new AuthResponse(token, refreshToken, "Bearer", expiresIn, userId, email, name);
    }
}
