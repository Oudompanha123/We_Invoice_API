package com.spring.app.payload.erp;

import com.spring.app.payload.bo.PasswordRules;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Register an ERP system. user_id / password create the company's web login.
 * Same rules as validators/erp-system.schema.ts createErpSystemSchema.
 */
public record ErpSystemCreateRequest(
        @NotBlank(message = "Company name is required")
        @Size(min = 2, max = 100, message = "Company name must be 2 to 100 characters")
        @Pattern(regexp = "^[a-zA-Z0-9\\s.,()\\-&]+$", message = "Company name contains invalid characters")
        String companyName,

        @NotBlank(message = "VAT TIN is required")
        @Size(max = 50, message = "VAT TIN must not exceed 50 characters")
        String vatTin,

        @NotBlank(message = "System name is required")
        @Size(max = 100, message = "System name must not exceed 100 characters")
        String systemName,

        @Size(max = 255, message = "API endpoint must not exceed 255 characters")
        @Pattern(regexp = ErpSystemUpdateRequest.API_ENDPOINT, message = "API endpoint is invalid")
        String apiEndpoint,

        @NotBlank(message = "User ID is required")
        @Size(max = 50, message = "User ID must not exceed 50 characters")
        String userId,

        @NotBlank(message = "Password is required")
        @Pattern(regexp = PasswordRules.STRONG,
                message = "Password must be at least 8 characters with upper and lower case letters, a number and a symbol")
        String password
) {
}
