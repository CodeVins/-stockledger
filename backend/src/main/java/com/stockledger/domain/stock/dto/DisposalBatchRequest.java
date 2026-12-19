package com.stockledger.domain.stock.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 여러 품목 폐기. 사유·메모는 묶음 전체에 하나. */
public record DisposalBatchRequest(
        @NotNull Long warehouseId,
        @NotNull DisposalReason reason,
        @Size(max = 200) String memo,
        @NotNull @Size(min = 1, max = 100) List<@Valid @NotNull BatchLine> lines) {

    /** 사유가 기타(OTHER)면 메모가 있어야 한다. */
    @AssertTrue(message = "사유가 OTHER면 memo가 필요합니다")
    public boolean isMemoPresentForOther() {
        return reason != DisposalReason.OTHER || (memo != null && !memo.isBlank());
    }
}
