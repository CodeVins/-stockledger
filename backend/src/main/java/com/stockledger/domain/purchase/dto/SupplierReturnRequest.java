package com.stockledger.domain.purchase.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** 공급처 반품. 발주서 줄에 연결, 누적 반품은 입고 수량까지, 사유 메모 필수. */
public record SupplierReturnRequest(
        @NotNull Long lineId,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 9, fraction = 3) BigDecimal qty,
        @NotBlank @Size(max = 200) String memo) {
}
