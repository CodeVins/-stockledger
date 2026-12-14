package com.stockledger.domain.item.importer.dto;

import java.util.List;

public record ImportPreview(int newCount, int existsCount, int errorCount, List<ImportRow> rows) {
}
