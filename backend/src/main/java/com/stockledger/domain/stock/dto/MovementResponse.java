package com.stockledger.domain.stock.dto;

import com.stockledger.domain.stock.AppliedChange;
import com.stockledger.domain.stock.LedgerType;
import com.stockledger.domain.stock.StockLedger;
import java.math.BigDecimal;
import java.util.List;

/**
 * 재고 변동 처리 결과. qty는 부호 포함 합계, onHand·available은 처리 직후 값.
 * 유통기한 관리 품목은 lots에 로트별 몫(빠른 순)이 있고 ledgerId는 첫 원장 행이다. 관리 안 하는 품목은 lots가 비어 있다.
 */
public record MovementResponse(Long ledgerId, Long itemId, Long warehouseId, LedgerType type, BigDecimal qty,
                               BigDecimal onHand, BigDecimal available, List<LotPart> lots) {

    public static MovementResponse from(AppliedChange applied) {
        var l = applied.ledger();
        BigDecimal total = applied.ledgers().stream().map(StockLedger::getQty).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new MovementResponse(l.getId(), l.getItemId(), l.getWarehouseId(), l.getType(), total,
                applied.balance().onHand(), applied.balance().available(), applied.lots());
    }
}
