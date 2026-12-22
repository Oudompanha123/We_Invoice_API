package com.spring.app.payload.bo;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Sent by My Profile as the "payload" part of a multipart request.
 * Same rules as validators/profile.schema.ts. user_id is read-only and ignored.
 */
public record ProfileUpdateRequest(
        @NotBlank(message = "Full name is required")
        @Size(min = 2, max = 100, message = "Full name must be 2 to 100 characters")
        String fullName,

        @NotBlank(message = "Company name is required")
        @Size(min = 2, max = 100, message = "Company name must be 2 to 100 characters")
        String companyName,

        @NotBlank(message = "Email is required")
        @Email(message = "Email is invalid")
        @Size(max = 100, message = "Email must not exceed 100 characters")
        String userEmail,

        @NotBlank(message = "Mobile number is required")
        @Pattern(regexp = "^0\\d{8,9}$", message = "Mobile number is invalid")
        String mobileNumber,

        String userId
) {
}
