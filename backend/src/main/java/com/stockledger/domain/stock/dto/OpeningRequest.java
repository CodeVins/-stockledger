package com.stockledger.domain.stock.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record OpeningRequest(
        @NotNull Long itemId,
        @NotNull Long warehouseId,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 9, fraction = 3) BigDecimal qty,
        @Size(max = 200) String memo,
        /** 유통기한 관리 품목이면 필수. */
        LocalDate expiresOn) {
}
