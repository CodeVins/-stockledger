package com.stockledger.domain.purchase.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/** 발주서 줄. 단가는 선택(0 이상, 소수 2자리). */
public record PurchaseOrderLineRequest(
        @NotNull Long itemId,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 9, fraction = 3) BigDecimal qty,
        @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal unitPrice) {
}
