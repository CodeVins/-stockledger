package com.stockledger.domain.item.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** packName·packSize(묶음 하나의 낱개 수량)는 함께 보내거나 둘 다 뺀다. */
public record ItemCreateRequest(
        @NotBlank @Size(max = 50) String sku,
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Size(max = 20) String unit,
        @Size(max = 50) String category,
        @Size(max = 50) String barcode,
        Boolean lotTracked,
        @Size(max = 20) String packName,
        @DecimalMin(value = "0", inclusive = false) @Digits(integer = 6, fraction = 3) BigDecimal packSize) {
}
