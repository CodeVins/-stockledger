package com.stockledger.domain.count.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record StockCountCreateRequest(@NotNull Long warehouseId, @Size(max = 200) String memo) {
}
