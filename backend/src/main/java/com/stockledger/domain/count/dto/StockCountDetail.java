package com.stockledger.domain.count.dto;

import com.stockledger.domain.count.StockCountStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record StockCountDetail(Long id, StockCountStatus status, Long warehouseId, String warehouseName, String memo,
                               Instant createdAt, String createdByName, Instant completedAt, String completedByName,
                               long version, List<Line> lines) {

    public record Line(Long itemId, String sku, String itemName, String unit, BigDecimal countedQty,
                       BigDecimal bookQty, BigDecimal diff, String countedByName, Instant countedAt,
                       String packName, BigDecimal packSize, boolean lotTracked, LocalDate expiresOn) {
    }
}
