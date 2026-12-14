package com.stockledger.domain.count.dto;

import com.stockledger.domain.count.StockCountStatus;
import java.time.Instant;

/** 실사 목록 한 줄. diffCount = 센 수량 ≠ 장부인 줄 수. */
public record StockCountSummary(Long id, StockCountStatus status, Long warehouseId, String warehouseName,
                                Instant createdAt, long lineCount, long diffCount) {
}
