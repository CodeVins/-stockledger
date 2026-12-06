package com.stockledger.domain.stock.dto;

/** 현재고 검색 조건. null이면 무시. belowSafety=true면 정책이 있고 가용 < 안전재고인 것만. */
public record StockSearchCondition(Long warehouseId, Boolean belowSafety, String keyword) {
}
