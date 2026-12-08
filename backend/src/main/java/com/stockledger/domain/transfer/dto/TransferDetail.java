package com.stockledger.domain.transfer.dto;

import com.stockledger.domain.transfer.TransferStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** 이동 상세. 줄의 receivedQty·lostQty는 도착 전 null. */
public record TransferDetail(Long id, TransferStatus status, Long fromWarehouseId, String fromWarehouseName,
                             Long toWarehouseId, String toWarehouseName, String memo,
                             Instant requestedAt, String requestedByName, Instant shippedAt, String shippedByName,
                             Instant receivedAt, String receivedByName, Instant canceledAt, String canceledByName,
                             long version, List<Line> lines) {

    public record Line(Long lineId, Long itemId, String sku, String itemName, BigDecimal qty,
                       BigDecimal receivedQty, BigDecimal lostQty) {
    }
}
