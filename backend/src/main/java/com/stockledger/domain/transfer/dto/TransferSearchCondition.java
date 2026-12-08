package com.stockledger.domain.transfer.dto;

import com.stockledger.domain.transfer.TransferStatus;

/** null인 조건은 무시한다. */
public record TransferSearchCondition(TransferStatus status, Long fromWarehouseId, Long toWarehouseId) {
}
