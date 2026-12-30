package com.taskflow.job.security;

public record AuthResponse(String accessToken, String tokenType, long expiresInSeconds, UserResponse user) {
}
