package com.spring.app.controller.openapi;

import com.spring.app.common.AbstractRestController;
import com.spring.app.common.ApiResponse;
import com.spring.app.common.PaginatedResponse;
import com.spring.app.payload.client.DocumentItem;
import com.spring.app.service.client.ClientDocumentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/openapi/api/client/v1/documents")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Open API for client apps")
public class ClientDocumentController extends AbstractRestController {

    private final ClientDocumentService documentService;

    @Operation(summary = "Invoices of the connected member, newest first",
            description = "X-Member-Id is the member_id from /auth/connect. page is 0-based.")
    @GetMapping
    public ResponseEntity<ApiResponse<PaginatedResponse<DocumentItem>>> list(
            JwtAuthenticationToken authentication,
            @RequestHeader(name = "X-Member-Id", required = false) String memberId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ok(documentService.list(authentication.getToken(), memberId, page, size));
    }

    @Operation(summary = "Invoice as PDF")
    @GetMapping(value = "/download/{documentId}", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> download(JwtAuthenticationToken authentication,
                                           @RequestHeader(name = "X-Member-Id", required = false) String memberId,
                                           @PathVariable String documentId) {
        ClientDocumentService.Pdf pdf = documentService.download(authentication.getToken(), memberId, documentId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(pdf.fileName()).build().toString())
                .body(pdf.content());
    }
}
