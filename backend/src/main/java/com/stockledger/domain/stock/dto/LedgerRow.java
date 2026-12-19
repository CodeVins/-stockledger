package com.stockledger.domain.stock.dto;

import com.stockledger.domain.stock.LedgerReason;
import com.stockledger.domain.stock.LedgerType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** 원장 한 줄. reversed = 이 행을 되돌린 정정 행이 있는지. 품목 정보는 매장 전체 원장에서 쓴다. expiresOn은 로트 행만. */
public record LedgerRow(Long id, Instant occurredAt, Long itemId, String sku, String itemName, String unit,
                        Long warehouseId, String warehouseName, LedgerType type,
                        LedgerReason reason, BigDecimal qty, String memo, Long createdById, String createdByName,
                        Long reversalOf, boolean reversed, LocalDate expiresOn) {
}
