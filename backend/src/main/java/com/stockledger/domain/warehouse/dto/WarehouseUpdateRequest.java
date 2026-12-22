package com.stockledger.domain.warehouse.dto;

import com.stockledger.domain.warehouse.WarehouseType;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** null인 필드는 바꾸지 않는다. */
public record WarehouseUpdateRequest(
        @Size(min = 1, max = 50) @Pattern(regexp = ".*\\S.*", message = "공백만 입력할 수 없습니다") String name,
        WarehouseType type,
        Boolean active,
        /** null = 변경 없음, "" = 지우기 */
        @Size(max = 200) String address) {
}
