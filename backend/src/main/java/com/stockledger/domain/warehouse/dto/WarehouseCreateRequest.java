package com.stockledger.domain.warehouse.dto;

import com.stockledger.domain.warehouse.WarehouseType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record WarehouseCreateRequest(@NotBlank @Size(max = 50) String name, @NotNull WarehouseType type,
                                     @Size(max = 200) String address) {
}
