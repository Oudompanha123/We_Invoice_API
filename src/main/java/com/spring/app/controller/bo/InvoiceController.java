package com.spring.app.controller.bo;

import com.spring.app.common.AbstractRestController;
import com.spring.app.common.ApiResponse;
import com.spring.app.helper.CurrentUser;
import com.spring.app.payload.invoice.InvoiceListResponse;
import com.spring.app.service.invoice.InvoiceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import com.spring.app.service.client.ClientDocumentService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/bo/v1/invoices")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "BO Invoices", description = "Invoices screen")
public class InvoiceController extends AbstractRestController {

    private final InvoiceService invoiceService;

    @Operation(summary = "List invoices (WINV-0100)",
            description = "Dates are yyyy-MM-dd (inclusive); erp_system is an ERP system id; page_number is 0-based; "
                    + "direction is all (default), sent (seller TIN = the ERP system's TIN) or inbox (customer TIN = it). "
                    + "counts holds the totals for the All / Inbox / Sent tabs.")
    @GetMapping
    public ResponseEntity<ApiResponse<InvoiceListResponse>> list(
            @RequestParam(name = "start_date", required = false) String startDate,
            @RequestParam(name = "end_date", required = false) String endDate,
            @RequestParam(name = "erp_system", required = false) String erpSystem,
            @RequestParam(name = "page_number", required = false) Integer pageNumber,
            @RequestParam(name = "page_size", required = false) Integer pageSize,
            @RequestParam(name = "search_value", required = false) String searchValue,
            @RequestParam(name = "sort_columns", required = false) String sortColumns,
            @RequestParam(name = "direction", required = false) String direction) {
        return ok(invoiceService.list(CurrentUser.get(), startDate, endDate, erpSystem,
                pageNumber, pageSize, searchValue, sortColumns, direction));
    }

    @Operation(summary = "Tax invoice PDF (WINV-0200)", description = "Opened by clicking an invoice number")
    @GetMapping(value = "/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
        ClientDocumentService.Pdf pdf = invoiceService.pdf(CurrentUser.get(), id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(pdf.fileName()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(pdf.content());
    }
}
