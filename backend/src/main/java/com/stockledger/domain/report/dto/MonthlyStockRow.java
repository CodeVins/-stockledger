package com.stockledger.domain.report.dto;

import java.math.BigDecimal;

/**
 * 수불부 한 줄(품목 × 창고). 나가는 열(issue·returnOut·disposal·transferOut)은 양수로 표시한다.
 * closing = opening + receipt + returnIn + transferIn − issue − returnOut − disposal − transferOut + adjustment.
 * inTransit은 월말 시점에 이 창고로 오는 중인 이동 수량(closing에 포함하지 않음).
 */
public record MonthlyStockRow(Long itemId, String sku, String itemName, String unit, Long warehouseId,
                              String warehouseName, BigDecimal opening, BigDecimal receipt, BigDecimal returnIn,
                              BigDecimal transferIn, BigDecimal issue, BigDecimal returnOut, BigDecimal disposal,
                              BigDecimal transferOut, BigDecimal adjustment, BigDecimal closing,
                              BigDecimal inTransit) {
}
