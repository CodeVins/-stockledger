package com.stockledger.domain.stock.dto;

/**
 * 현재고 검색 조건. null이면 무시. belowSafety=true면 정책이 있고 가용 < 안전재고인 것만.
 * category는 앞뒤 공백을 무시하고 같은 분류, uncategorized=true는 분류 없는 품목(둘을 같이 주면 400). sort 기본 NAME.
 */
public record StockSearchCondition(Long warehouseId, Boolean belowSafety, String keyword,
                                   String category, Boolean uncategorized, StockSort sort) {
}
