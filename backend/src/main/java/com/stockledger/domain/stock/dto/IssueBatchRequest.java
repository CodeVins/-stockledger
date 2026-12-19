package com.stockledger.domain.stock.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 여러 품목 출고. 목적·메모는 묶음 전체에 하나. */
public record IssueBatchRequest(
        @NotNull Long warehouseId,
        @NotNull IssuePurpose purpose,
        @Size(max = 200) String memo,
        @NotNull @Size(min = 1, max = 100) List<@Valid @NotNull BatchLine> lines) {
}
