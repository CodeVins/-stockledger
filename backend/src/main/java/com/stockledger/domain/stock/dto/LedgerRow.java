package com.stockledger.domain.stock.dto;

import com.stockledger.domain.stock.LedgerReason;
import com.stockledger.domain.stock.LedgerType;
import java.math.BigDecimal;
import java.time.Instant;

/** 원장 한 줄. reversed = 이 행을 되돌린 정정 행이 있는지. */
public record LedgerRow(Long id, Instant occurredAt, Long warehouseId, String warehouseName, LedgerType type,
                        LedgerReason reason, BigDecimal qty, String memo, Long createdById, String createdByName,
                        Long reversalOf, boolean reversed) {
}
