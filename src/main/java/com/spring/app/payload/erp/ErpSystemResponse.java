package com.spring.app.payload.erp;

/** types/erp-system.ts ERPSystems. client_secret is masked; the full secret is only returned when generated. */
public record ErpSystemResponse(
        Long id,
        String systemName,
        String companyName,
        String vatTin,
        String apiKey,
        String apiEndpoint,
        String clientId,
        String clientSecret,
        String status,
        String registerDate,
        String bakongAccountId,
        String khqrMerchantId,
        String khqrAcquiringBank,
        String khqrCity
) {
}
