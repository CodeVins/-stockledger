package com.stockledger.domain.stock.dto;

/** 현재고 분류 칩: 분류(앞뒤 공백 정리, null = 분류 없음)별 현재고 행 수. */
public record CategoryCount(String category, long count) {
}
