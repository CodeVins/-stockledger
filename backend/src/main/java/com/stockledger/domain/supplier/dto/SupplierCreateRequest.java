package com.stockledger.domain.supplier.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SupplierCreateRequest(
        @NotBlank @Size(max = 50) String name,
        @NotNull @Min(0) @Max(365) Integer leadTimeDays,
        @Size(max = 100) String contact) {
}
