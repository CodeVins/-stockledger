package com.stockledger.domain.report.dto;

import java.math.BigDecimal;

/**
 * 어긋난 (품목, 창고). kind:
 * BALANCE = 원장 합계 ≠ 잔액 on_hand(ledgerSum·onHand),
 * LOT_SUM = 관리 품목의 로트 합 ≠ 잔액 on_hand(ledgerSum 자리에 로트 합),
 * LOT_LEDGER = 로트별 원장 합 ≠ 로트 on_hand(로트 단위, 같은 (품목, 창고)가 여러 번 나올 수 있다).
 */
public record LedgerMismatch(Long itemId, Long warehouseId, BigDecimal ledgerSum, BigDecimal onHand, String kind) {
}
