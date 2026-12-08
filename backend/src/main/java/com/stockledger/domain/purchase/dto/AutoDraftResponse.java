package com.stockledger.domain.purchase.dto;

import java.util.List;

public record AutoDraftResponse(List<Long> purchaseOrderIds) {
}
