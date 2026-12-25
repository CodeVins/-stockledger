package com.stockledger.domain.count.dto;

import com.stockledger.domain.count.StockCountStatus;
import java.time.Instant;

/** 실사 목록 한 줄. lineCount = 센 품목 수, diffCount = 센 수량 ≠ 장부인 줄이 있는 품목 수(날짜 여러 줄도 한 품목). */
public record StockCountSummary(Long id, StockCountStatus status, Long warehouseId, String warehouseName,
                                Instant createdAt, long lineCount, long diffCount) {
}
