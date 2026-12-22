package com.spring.app.payload.erp;

import com.spring.app.common.Pagination;

import java.util.List;

public record ErpSystemListResponse(Pagination pagination, List<ErpSystemResponse> erpSystems) {
}
