package com.stockledger.domain.item.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ItemCreateRequest(
        @NotBlank @Size(max = 50) String sku,
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Size(max = 20) String unit,
        @Size(max = 50) String category,
        @Size(max = 50) String barcode,
        Boolean lotTracked) {
}
