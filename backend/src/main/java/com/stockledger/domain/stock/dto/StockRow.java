package com.stockledger.domain.stock.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 현재고 한 줄(품목×창고). safetyStock은 정책이 없으면 null.
 * 유통기한 관리 품목이면 nextExpiresOn = 남은 로트 중 가장 빠른 유통기한, expiredQty = 오늘(KST) 이전 로트 합(아니면 null·0).
 * packName·packSize는 품목의 현재 묶음(실사 입력용). 수량은 모두 낱개.
 */
public record StockRow(Long itemId, String sku, String itemName, String unit, Long warehouseId,
                       String warehouseName, BigDecimal onHand, BigDecimal allocated, BigDecimal available,
                       BigDecimal inTransit, BigDecimal safetyStock, boolean lotTracked, LocalDate nextExpiresOn,
                       BigDecimal expiredQty, String packName, BigDecimal packSize) {
}
