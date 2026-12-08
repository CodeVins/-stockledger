package com.stockledger.domain.report.dto;

import java.math.BigDecimal;

/** 원장 합계와 잔액 실재고가 어긋난 (품목, 창고). */
public record LedgerMismatch(Long itemId, Long warehouseId, BigDecimal ledgerSum, BigDecimal onHand) {
}
