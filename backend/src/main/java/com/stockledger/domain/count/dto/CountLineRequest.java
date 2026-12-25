package com.stockledger.domain.count.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 유통기한 관리 품목은 날짜마다 한 줄(expiresOn 필수), 그 밖은 품목마다 한 줄(expiresOn 금지). */
public record CountLineRequest(@NotNull @DecimalMin("0") @Digits(integer = 9, fraction = 3) BigDecimal countedQty,
                               LocalDate expiresOn) {
}
