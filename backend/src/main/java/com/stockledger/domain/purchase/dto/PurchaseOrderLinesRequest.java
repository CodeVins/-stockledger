package com.stockledger.domain.purchase.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 줄 전체 교체(DRAFT만). */
public record PurchaseOrderLinesRequest(@NotEmpty @Size(max = 100) @Valid List<PurchaseOrderLineRequest> lines) {
}
