package com.stockledger.domain.item.policy.dto;

import java.math.BigDecimal;

public record StockPolicyResponse(Long warehouseId, String warehouseName, Long supplierId, String supplierName,
                                  BigDecimal safetyStock, BigDecimal reorderQty) {
}
