package com.stockledger.domain.item.dto;

import com.stockledger.domain.item.Item;

public record ItemResponse(Long id, String sku, String name, String unit, String category, String barcode,
                           boolean active, boolean lotTracked) {

    public static ItemResponse from(Item i) {
        return new ItemResponse(i.getId(), i.getSku(), i.getName(), i.getUnit(), i.getCategory(), i.getBarcode(),
                i.isActive(), i.isLotTracked());
    }
}
