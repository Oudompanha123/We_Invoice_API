package com.spring.app.controller.bo;

import com.spring.app.common.AbstractRestController;
import com.spring.app.common.ApiResponse;
import com.spring.app.helper.CurrentUser;
import com.spring.app.payload.EmptyJson;
import com.spring.app.payload.erp.*;
import com.spring.app.service.erp.ErpSystemService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/bo/v1/erp-system")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "BO ERP Integration", description = "Settings > ERP Integration")
public class ErpSystemController extends AbstractRestController {

    private final ErpSystemService erpSystemService;

    @Operation(summary = "List ERP systems (ERPS-0400)",
            description = "erp_system filters by system name; sort_columns is 'columnId:asc|desc'")
    @GetMapping
    public ResponseEntity<ApiResponse<ErpSystemListResponse>> list(
            @RequestParam(name = "erp_system", required = false) String erpSystem,
            @RequestParam(name = "search_value", required = false) String searchValue,
            @RequestParam(name = "page_number", required = false) Integer pageNumber,
            @RequestParam(name = "page_size", required = false) Integer pageSize,
            @RequestParam(name = "sort_columns", required = false) String sortColumns) {
        return ok(erpSystemService.list(CurrentUser.get(), erpSystem, searchValue, pageNumber, pageSize, sortColumns));
    }

    @Operation(summary = "ERP system names for filters (ERPS-0600)")
    @GetMapping("/erp-system-names")
    public ResponseEntity<ApiResponse<List<SystemNameResponse>>> systemNames() {
        return ok(erpSystemService.systemNames(CurrentUser.get()));
    }

    @Operation(summary = "Register an ERP system and create the company login (ERPS-0100)", description = "SYS_ADMIN only")
    @PostMapping
    public ResponseEntity<ApiResponse<ErpSystemResponse>> create(@Valid @RequestBody ErpSystemCreateRequest request) {
        return created(erpSystemService.create(CurrentUser.get(), request), "ERP system registered");
    }

    @Operation(summary = "Generate a new client secret (ERPS-0200)",
            description = "Returns the plain client_secret once; the previous secret stops working")
    @GetMapping("/api-key/generate")
    public ResponseEntity<ApiResponse<ApiKeyResponse>> generateApiKey(@RequestParam("erp_sys_id") Long erpSystemId) {
        return ok(erpSystemService.generateApiKey(CurrentUser.get(), erpSystemId));
    }

    @Operation(summary = "Update an ERP system (ERPS-0300)",
            description = "Company logins may change only api_endpoint")
    @PatchMapping("/{id}")
    public ResponseEntity<ApiResponse<ErpSystemResponse>> update(@PathVariable Long id,
                                                                 @Valid @RequestBody ErpSystemUpdateRequest request) {
        return ok(erpSystemService.update(CurrentUser.get(), id, request), "ERP system updated");
    }

    @Operation(summary = "Delete an ERP system (ERPS-0500)", description = "SYS_ADMIN only")
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<EmptyJson>> delete(@PathVariable Long id) {
        erpSystemService.delete(CurrentUser.get(), id);
        return ok("ERP system deleted");
    }
}
