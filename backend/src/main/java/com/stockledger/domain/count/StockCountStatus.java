package com.stockledger.domain.count;

/** 실사 상태: OPEN(세는 중) → COMPLETED(확정) 또는 CANCELED. */
public enum StockCountStatus {
    OPEN, COMPLETED, CANCELED
}
