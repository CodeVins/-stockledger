package com.stockledger.domain.transfer.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 이동 요청. 줄 1~100개, 같은 품목 중복 불가(400). 요청 시 출발 창고 재고를 할당한다. */
public record TransferCreateRequest(
        @NotNull Long fromWarehouseId,
        @NotNull Long toWarehouseId,
        @Size(max = 200) String memo,
        @NotEmpty @Size(max = 100) @Valid List<TransferLineRequest> lines) {
}
