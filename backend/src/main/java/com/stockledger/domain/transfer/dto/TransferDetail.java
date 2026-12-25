package com.stockledger.domain.transfer.dto;

import com.stockledger.domain.transfer.TransferStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** 이동 상세. 줄의 receivedQty·lostQty는 도착 전 null. lots는 유통기한 관리 품목이 출발한 뒤에만 있다(빠른 순). */
public record TransferDetail(Long id, TransferStatus status, Long fromWarehouseId, String fromWarehouseName,
                             Long toWarehouseId, String toWarehouseName, String memo,
                             Instant requestedAt, String requestedByName, Instant shippedAt, String shippedByName,
                             Instant receivedAt, String receivedByName, Instant canceledAt, String canceledByName,
                             long version, List<Line> lines) {

    public record Line(Long lineId, Long itemId, String sku, String itemName, BigDecimal qty,
                       BigDecimal receivedQty, BigDecimal lostQty, String unit, boolean lotTracked, List<Lot> lots) {
    }

    public record Lot(LocalDate expiresOn, BigDecimal qty, BigDecimal receivedQty, BigDecimal lostQty) {
    }
}
