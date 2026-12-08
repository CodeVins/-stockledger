package com.stockledger.domain.stock;

import java.math.BigDecimal;

/**
 * 재고 변경 요청 한 건: 잔액 한 행(품목·창고)에 delta를 더하고, type이 있으면 원장 한 행을 남긴다.
 * 원장은 실재고가 바뀔 때만 남긴다 — type이 없으면 실재고 증감은 0, type이 있으면 0이 아니어야 한다
 * (그래야 "원장 합계 = 실재고"가 유지된다). 할당·이동중만 바뀌는 변경(이동 요청·취소, 도착 예정)은 원장 없음.
 * refType·refId는 이 변경을 만든 문서(입고 RECEIPT, 발주 줄, 이동 TRANSFER). 문서에서 생긴 원장은 정정 불가.
 */
public record StockChange(Long storeId, Long itemId, Long warehouseId, LedgerType type, LedgerReason reason,
                          BalanceDelta delta, Long reversalOf, Long memberId, String memo, String refType,
                          Long refId) {

    public StockChange {
        boolean onHandChanges = delta.onHand().signum() != 0;
        if (type == null && onHandChanges) {
            throw new IllegalArgumentException("실재고를 바꾸는 변경은 원장 유형이 필요합니다");
        }
        if (type != null && !onHandChanges) {
            throw new IllegalArgumentException("원장 행은 실재고 증감이 0이 아니어야 합니다");
        }
    }

    /** 실재고만 바꾸는 문서 기반 변경(입고·공급처 반품). */
    public StockChange(Long storeId, Long itemId, Long warehouseId, LedgerType type, LedgerReason reason,
                       BigDecimal delta, Long reversalOf, Long memberId, String memo, String refType, Long refId) {
        this(storeId, itemId, warehouseId, type, reason, BalanceDelta.onHand(delta), reversalOf, memberId, memo,
                refType, refId);
    }

    /** 문서와 무관한 실재고 변경(초기재고·출고·고객반품·폐기·정정). */
    public StockChange(Long storeId, Long itemId, Long warehouseId, LedgerType type, LedgerReason reason,
                       BigDecimal delta, Long reversalOf, Long memberId, String memo) {
        this(storeId, itemId, warehouseId, type, reason, BalanceDelta.onHand(delta), reversalOf, memberId, memo,
                null, null);
    }

    boolean writesLedger() {
        return type != null;
    }
}
