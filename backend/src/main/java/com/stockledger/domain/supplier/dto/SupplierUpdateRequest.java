package com.stockledger.domain.supplier.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** null인 필드는 바꾸지 않는다. */
public record SupplierUpdateRequest(
        @Size(min = 1, max = 50) @Pattern(regexp = ".*\\S.*", message = "공백만 입력할 수 없습니다") String name,
        @Min(0) @Max(365) Integer leadTimeDays,
        @Size(max = 100) String contact,
        Boolean active) {
}
