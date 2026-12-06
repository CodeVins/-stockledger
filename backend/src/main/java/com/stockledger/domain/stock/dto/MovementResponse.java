package com.stockledger.domain.stock.dto;

import com.stockledger.domain.stock.AppliedChange;
import com.stockledger.domain.stock.LedgerType;
import java.math.BigDecimal;

/** 재고 변동 처리 결과. qty는 부호 포함, onHand·available은 처리 직후 값. */
public record MovementResponse(Long ledgerId, Long itemId, Long warehouseId, LedgerType type, BigDecimal qty,
                               BigDecimal onHand, BigDecimal available) {

    public static MovementResponse from(AppliedChange applied) {
        var l = applied.ledger();
        return new MovementResponse(l.getId(), l.getItemId(), l.getWarehouseId(), l.getType(), l.getQty(),
                applied.balance().onHand(), applied.balance().available());
    }
}
