package com.stockledger.domain.stock.dto;

/**
 * 현재고 정렬. 모두 마지막에 창고 이름·item id·warehouse id로 동점을 정리해 페이지 경계가 안정적이다.
 * SHORTAGE = 안전재고(>0) 있는 행 먼저 가용÷안전재고 오름차순, EXPIRY = 가장 빠른 유통기한(지난 것 포함) 먼저.
 */
public enum StockSort {
    NAME, SHORTAGE, AVAILABLE, EXPIRY, SKU
}
