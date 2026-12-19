package com.stockledger.domain.stock.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record DisposalRequest(
        @NotNull Long itemId,
        @NotNull Long warehouseId,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 9, fraction = 3) BigDecimal qty,
        @NotNull DisposalReason reason,
        @Size(max = 200) String memo,
        /** 유통기한 관리 품목에서 버릴 로트(없으면 유통기한 빠른 순). */
        Long lotId) {

    /** 사유가 기타(OTHER)면 메모가 있어야 한다. */
    @AssertTrue(message = "사유가 OTHER면 memo가 필요합니다")
    public boolean isMemoPresentForOther() {
        return reason != DisposalReason.OTHER || (memo != null && !memo.isBlank());
    }
}
