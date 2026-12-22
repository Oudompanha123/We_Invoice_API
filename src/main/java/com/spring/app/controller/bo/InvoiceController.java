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
            description = "Dates are yyyy-MM-dd (inclusive); erp_system is an ERP system id; page_number is 0-based")
    @GetMapping
    public ResponseEntity<ApiResponse<InvoiceListResponse>> list(
            @RequestParam(name = "start_date", required = false) String startDate,
            @RequestParam(name = "end_date", required = false) String endDate,
            @RequestParam(name = "erp_system", required = false) String erpSystem,
            @RequestParam(name = "page_number", required = false) Integer pageNumber,
            @RequestParam(name = "page_size", required = false) Integer pageSize,
            @RequestParam(name = "search_value", required = false) String searchValue,
            @RequestParam(name = "sort_columns", required = false) String sortColumns) {
        return ok(invoiceService.list(CurrentUser.get(), startDate, endDate, erpSystem,
                pageNumber, pageSize, searchValue, sortColumns));
    }
}
