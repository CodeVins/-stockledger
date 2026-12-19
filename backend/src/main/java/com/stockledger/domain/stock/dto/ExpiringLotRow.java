package com.stockledger.domain.stock.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 지났거나 곧 지나는 로트(홈 카드). status: EXPIRED·SOON. */
public record ExpiringLotRow(Long lotId, Long itemId, String itemName, String sku, String unit, Long warehouseId,
                             String warehouseName, LocalDate expiresOn, BigDecimal onHand, String status) {
}
