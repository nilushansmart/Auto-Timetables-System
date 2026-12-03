package me.nilushan.timetables_be.dto.auth;

public record LoginResponse(
        String token,
        String refreshToken,
        String tokenType,
        long expiresIn,
        UserResponse user
) {
    public LoginResponse(String token, String tokenType, long expiresIn, UserResponse user) {
        this(token, null, tokenType, expiresIn, user);
    }
}
