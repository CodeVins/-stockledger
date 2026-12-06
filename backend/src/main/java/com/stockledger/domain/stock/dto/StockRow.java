package com.stockledger.domain.stock.dto;

import java.math.BigDecimal;

/** 현재고 한 줄(품목×창고). safetyStock은 정책이 없으면 null. */
public record StockRow(Long itemId, String sku, String itemName, String unit, Long warehouseId,
                       String warehouseName, BigDecimal onHand, BigDecimal allocated, BigDecimal available,
                       BigDecimal inTransit, BigDecimal safetyStock) {
}
