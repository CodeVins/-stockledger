package com.stockledger.domain.item.policy.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record StockPolicyRequest(
        @NotNull Long supplierId,
        @NotNull @DecimalMin("0") @Digits(integer = 9, fraction = 3) BigDecimal safetyStock,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 9, fraction = 3) BigDecimal reorderQty) {
}
