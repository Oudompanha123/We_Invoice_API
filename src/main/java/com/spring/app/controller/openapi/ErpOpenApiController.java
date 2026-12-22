package com.spring.app.controller.openapi;

import com.spring.app.common.AbstractRestController;
import com.spring.app.common.ApiResponse;
import com.spring.app.payload.openapi.*;
import com.spring.app.service.openapi.ErpOpenApiService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/openapi/api/erp/v1")
@RequiredArgsConstructor
@Tag(name = "Open API for ERP systems", description = "Client-credential token and invoice push")
public class ErpOpenApiController extends AbstractRestController {

    private final ErpOpenApiService erpOpenApiService;

    @Operation(summary = "Get an access token with client_id and client_secret")
    @PostMapping("/auth/token")
    public ResponseEntity<ApiResponse<ErpTokenResponse>> token(@Valid @RequestBody ErpTokenRequest request) {
        return ok(erpOpenApiService.issueToken(request));
    }

    @Operation(summary = "Push invoices", description = "Up to 500 per request. An invoice_no already sent is updated.")
    @SecurityRequirement(name = "bearerAuth")
    @PostMapping("/invoices")
    public ResponseEntity<ApiResponse<InvoiceIngestResponse>> pushInvoices(JwtAuthenticationToken authentication,
                                                                           @Valid @RequestBody InvoiceIngestRequest request) {
        return ok(erpOpenApiService.ingest(authentication.getToken(), request));
    }
}
