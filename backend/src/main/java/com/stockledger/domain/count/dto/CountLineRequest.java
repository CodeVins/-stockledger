package com.stockledger.domain.count.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record CountLineRequest(@NotNull @DecimalMin("0") @Digits(integer = 9, fraction = 3) BigDecimal countedQty) {
}
