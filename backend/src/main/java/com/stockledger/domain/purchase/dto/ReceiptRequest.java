package com.stockledger.domain.purchase.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 입고 확정. 줄별 수량은 남은 주문 수량까지(초과 400). */
public record ReceiptRequest(@NotEmpty @Size(max = 100) @Valid List<ReceiptLineRequest> lines,
                             @Size(max = 200) String memo) {
}
