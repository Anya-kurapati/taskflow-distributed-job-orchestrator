package com.taskflow.job.security;

import com.taskflow.job.user.UserEntity;

public record UserResponse(String id, String name, String email, String role) {

    public static UserResponse from(UserEntity user) {
        return new UserResponse(user.getId().toString(), user.getDisplayName(), user.getEmail(), user.getRole().name());
    }
}
