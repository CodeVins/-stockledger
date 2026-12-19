package com.stockledger.domain.stock.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 여러 품목 고객 반품. 사유 메모 필수. */
public record ReturnBatchRequest(
        @NotNull Long warehouseId,
        @NotBlank @Size(max = 200) String memo,
        @NotNull @Size(min = 1, max = 100) List<@Valid @NotNull BatchLine> lines) {
}
