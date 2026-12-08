package com.stockledger.domain.purchase.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 발주서 작성. 줄 1~100개, 같은 품목 중복 불가(400). */
public record PurchaseOrderCreateRequest(
        @NotNull Long supplierId,
        @NotNull Long warehouseId,
        @Size(max = 200) String memo,
        @NotEmpty @Size(max = 100) @Valid List<PurchaseOrderLineRequest> lines) {
}
