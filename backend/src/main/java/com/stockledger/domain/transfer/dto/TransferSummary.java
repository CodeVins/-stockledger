package com.stockledger.domain.transfer.dto;

import com.stockledger.domain.transfer.TransferStatus;
import java.time.Instant;

public record TransferSummary(Long id, TransferStatus status, String fromWarehouseName, String toWarehouseName,
                              Long lineCount, Boolean hasLoss, Instant requestedAt) {
}
