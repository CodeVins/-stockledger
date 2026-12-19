package com.stockledger.domain.stock.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record IssueRequest(
        @NotNull Long itemId,
        @NotNull Long warehouseId,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 9, fraction = 3) BigDecimal qty,
        @NotNull IssuePurpose purpose,
        @Size(max = 200) String memo,
        /** 출고는 자동이라 지정하면 400(유통기한 관리 품목). */
        Long lotId) {
}
