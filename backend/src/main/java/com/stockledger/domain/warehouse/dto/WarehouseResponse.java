package com.stockledger.domain.warehouse.dto;

import com.stockledger.domain.warehouse.Warehouse;
import com.stockledger.domain.warehouse.WarehouseType;

public record WarehouseResponse(Long id, String name, WarehouseType type, boolean active) {

    public static WarehouseResponse from(Warehouse w) {
        return new WarehouseResponse(w.getId(), w.getName(), w.getType(), w.isActive());
    }
}
