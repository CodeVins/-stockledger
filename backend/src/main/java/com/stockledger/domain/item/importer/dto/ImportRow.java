package com.stockledger.domain.item.importer.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** opening·expiresOn은 비었거나 형식이 틀리면 null. expiresOn이 있으면 유통기한 관리 품목으로 만든다. */
public record ImportRow(int line, String sku, String name, String unit, String category, String barcode,
                        BigDecimal opening, LocalDate expiresOn, ImportStatus status, List<String> errors) {
}
