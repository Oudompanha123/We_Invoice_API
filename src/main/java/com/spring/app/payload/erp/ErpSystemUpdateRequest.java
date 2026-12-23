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
        String apiEndpoint,

        /** KHQR generated on invoices when the ERP sends none; "" clears it */
        @Size(max = 32, message = "Bakong account ID must not exceed 32 characters")
        @Pattern(regexp = "^$|[A-Za-z0-9._-]{1,30}@[A-Za-z0-9._-]{1,30}$", message = "Bakong account ID must look like name@bank")
        String bakongAccountId,

        @Size(max = 32, message = "Merchant ID must not exceed 32 characters")
        @Pattern(regexp = "^[\\x20-\\x7E]*$", message = "Merchant ID must use English letters and digits")
        String khqrMerchantId,

        @Size(max = 32, message = "Acquiring bank must not exceed 32 characters")
        @Pattern(regexp = "^[\\x20-\\x7E]*$", message = "Acquiring bank must use English letters")
        String khqrAcquiringBank,

        @Size(max = 15, message = "City must not exceed 15 characters")
        @Pattern(regexp = "^[\\x20-\\x7E]*$", message = "City must use English letters")
        String khqrCity
) {
    /** Empty, or the URL rule from validators/erp-system.schema.ts */
    static final String API_ENDPOINT = "^$|^(https?://)?[^\\s/?#]+(/\\S*)?$"; // checked further by WebhookUrlPolicy
}
