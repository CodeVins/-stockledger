package com.stockledger.domain.stock;

import java.io.Serializable;

/** stock_balance 복합 PK (item_id, warehouse_id). */
public record StockBalanceId(Long itemId, Long warehouseId) implements Serializable {
}
