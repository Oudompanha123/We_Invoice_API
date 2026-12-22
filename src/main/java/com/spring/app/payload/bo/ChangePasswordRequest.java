package com.spring.app.payload.bo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ChangePasswordRequest(
        @NotBlank(message = "Current password is required") String oldPassword,

        @NotBlank(message = "New password is required")
        @Pattern(regexp = PasswordRules.STRONG,
                message = "Password must be at least 8 characters with upper and lower case letters, a number and a symbol")
        String newPassword,

        @NotBlank(message = "Confirm password is required") String confirmPassword
) {
}
