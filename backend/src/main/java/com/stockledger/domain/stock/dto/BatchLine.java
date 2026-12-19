package com.stockledger.domain.stock.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 일괄 처리 한 줄. qty는 양수(방향은 업무가 정한다). */
public record BatchLine(
        @NotNull Long itemId,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 9, fraction = 3) BigDecimal qty,
        /** 들어오는 업무(반품)의 유통기한. */
        LocalDate expiresOn,
        /** 폐기할 로트. */
        Long lotId) {
}
