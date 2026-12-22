package com.spring.app.payload.client;

import java.time.Instant;
import java.util.List;

/** What a client app learns about a connected company. member_id is what it sends back as X-Member-Id. */
public record ConnectResponse(BusinessInfo businessInfo, String status, Instant connectedAt) {

    public record BusinessInfo(String memberId, String companyName, String email, List<ErpSystemInfo> erpSystems) {
    }

    public record ErpSystemInfo(String systemName, String companyName, String vatTin) {
    }
}
