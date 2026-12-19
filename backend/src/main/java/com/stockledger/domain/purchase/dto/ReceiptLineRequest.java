package com.stockledger.domain.purchase.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 입고 한 줄. 유통기한 관리 품목은 expiresOn 필수, 날짜가 여럿이면 같은 lineId를 날짜별로 나눠 보낸다. */
public record ReceiptLineRequest(
        @NotNull Long lineId,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 9, fraction = 3) BigDecimal qty,
        LocalDate expiresOn) {
}
