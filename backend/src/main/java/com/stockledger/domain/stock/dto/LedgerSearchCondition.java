package com.stockledger.domain.stock.dto;

import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;

/** 원장 조회 조건. from/to는 Asia/Seoul 날짜이며 to 당일을 포함한다. memberId는 처리자. */
public record LedgerSearchCondition(
        Long warehouseId,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
        Long memberId) {
}
