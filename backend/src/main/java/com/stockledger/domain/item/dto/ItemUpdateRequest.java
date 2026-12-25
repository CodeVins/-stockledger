package com.stockledger.domain.item.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** null인 필드는 바꾸지 않는다. SKU는 수정 불가. 분류·바코드는 ""면 지운다. 묶음은 이름·크기를 함께 보내고, packName만 ""면 지운다. */
public record ItemUpdateRequest(
        @Size(min = 1, max = 100) @Pattern(regexp = ".*\\S.*", message = "공백만 입력할 수 없습니다") String name,
        @Size(min = 1, max = 20) @Pattern(regexp = ".*\\S.*", message = "공백만 입력할 수 없습니다") String unit,
        @Size(max = 50) String category,
        @Size(max = 50) String barcode,
        Boolean active,
        Boolean lotTracked,
        @Size(max = 20) String packName,
        @DecimalMin(value = "0", inclusive = false) @Digits(integer = 6, fraction = 3) BigDecimal packSize) {
}
