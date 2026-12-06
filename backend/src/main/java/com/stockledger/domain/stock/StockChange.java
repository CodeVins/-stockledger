package com.stockledger.domain.stock;

import java.math.BigDecimal;

/** 재고 변경 요청 한 건. delta는 부호 포함(+ 증가, − 감소). */
public record StockChange(Long storeId, Long itemId, Long warehouseId, LedgerType type, LedgerReason reason,
                          BigDecimal delta, Long reversalOf, Long memberId, String memo) {
}
