package com.stockledger.domain.item.importer.dto;

import java.math.BigDecimal;
import java.util.List;

/** opening은 비었거나 숫자가 아니면 null. */
public record ImportRow(int line, String sku, String name, String unit, String category, String barcode,
                        BigDecimal opening, ImportStatus status, List<String> errors) {
}
