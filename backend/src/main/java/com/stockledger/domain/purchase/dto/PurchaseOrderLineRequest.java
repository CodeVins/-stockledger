package com.stockledger.domain.purchase.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * 발주서 줄. qty는 항상 낱개 수량. 단가는 선택(0 이상, 소수 2자리).
 * packSize는 묶음으로 주문할 때 화면이 보고 있던 묶음 크기(null = 낱개 주문). 있으면 단가는 묶음 하나의 가격.
 */
public record PurchaseOrderLineRequest(
        @NotNull Long itemId,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 9, fraction = 3) BigDecimal qty,
        @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal unitPrice,
        @DecimalMin(value = "0", inclusive = false) @Digits(integer = 6, fraction = 3) BigDecimal packSize) {
}
