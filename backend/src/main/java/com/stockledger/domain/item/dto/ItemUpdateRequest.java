package com.stockledger.domain.item.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** null인 필드는 바꾸지 않는다. SKU는 수정 불가. */
public record ItemUpdateRequest(
        @Size(min = 1, max = 100) @Pattern(regexp = ".*\\S.*", message = "공백만 입력할 수 없습니다") String name,
        @Size(min = 1, max = 20) @Pattern(regexp = ".*\\S.*", message = "공백만 입력할 수 없습니다") String unit,
        @Size(max = 50) String category,
        @Size(max = 50) String barcode,
        Boolean active,
        Boolean lotTracked) {
}
