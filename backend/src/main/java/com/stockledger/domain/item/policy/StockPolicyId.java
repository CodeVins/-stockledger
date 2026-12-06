package com.stockledger.domain.item.policy;

import java.io.Serializable;

/** stock_policy 복합 PK (item_id, warehouse_id). */
public record StockPolicyId(Long itemId, Long warehouseId) implements Serializable {
}
