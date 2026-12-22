package com.spring.app.payload.erp;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Partial update: a null field is left unchanged. */
public record ErpSystemUpdateRequest(
        @Size(min = 2, max = 100, message = "Company name must be 2 to 100 characters")
        @Pattern(regexp = "^[a-zA-Z0-9\\s.,()\\-&]+$", message = "Company name contains invalid characters")
        String companyName,

        @Size(min = 1, max = 50, message = "VAT TIN must be 1 to 50 characters")
        String vatTin,

        @Size(min = 1, max = 100, message = "System name must be 1 to 100 characters")
        String systemName,

        @Size(max = 255, message = "API endpoint must not exceed 255 characters")
        @Pattern(regexp = API_ENDPOINT, message = "API endpoint is invalid")
        String apiEndpoint
) {
    /** Empty, or the URL rule from validators/erp-system.schema.ts */
    static final String API_ENDPOINT = "^$|^(https?://)?([\\da-z.-]+)\\.([a-z.]{2,6})([/\\w .-]*)*/?$";
}
