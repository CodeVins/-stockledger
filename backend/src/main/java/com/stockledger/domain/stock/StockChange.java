package com.stockledger.domain.stock;

import java.math.BigDecimal;

/**
 * 재고 변경 요청 한 건. delta는 부호 포함(+ 증가, − 감소).
 * refType·refId는 이 변경을 만든 문서(입고 RECEIPT, 발주 줄 PURCHASE_ORDER_LINE 등). 문서에서 생긴 원장은 정정 불가.
 */
public record StockChange(Long storeId, Long itemId, Long warehouseId, LedgerType type, LedgerReason reason,
                          BigDecimal delta, Long reversalOf, Long memberId, String memo, String refType, Long refId) {

    /** 문서와 무관한 변경(초기재고·출고·고객반품·폐기·정정). */
    public StockChange(Long storeId, Long itemId, Long warehouseId, LedgerType type, LedgerReason reason,
                       BigDecimal delta, Long reversalOf, Long memberId, String memo) {
        this(storeId, itemId, warehouseId, type, reason, delta, reversalOf, memberId, memo, null, null);
    }
}
